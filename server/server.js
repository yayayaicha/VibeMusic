/**
 * VibeMusic — сервер аутентификации v2.
 *
 * Стек: Node.js >= 22.13 (встроенный node:sqlite), Express, bcryptjs, jsonwebtoken.
 * Отправка писем: опционально nodemailer (npm install nodemailer).
 *
 * Новый флоу регистрации:
 *   1. POST /api/auth/send-code    → { email } → код на почту (6 цифр, 5 мин)
 *   2. POST /api/auth/verify-code   → { email, code } → подтверждение
 *   3. POST /api/auth/complete-reg  → { email, code, password } → создание аккаунта
 *
 * Вход:
 *   4. POST /api/auth/login         → { login, password } — login = email ИЛИ phone
 *   5. POST /api/auth/send-code-login → { login } → код для входа
 *   6. POST /api/auth/login-with-code → { login, code } → вход по коду
 *
 * Профиль (auth required):
 *   7. PUT /api/auth/profile/phone   → { phone }
 *   8. PUT /api/auth/profile/username → { username }
 *
 * Переменные окружения:
 *   PORT           — порт (по умолч. 8787)
 *   JWT_SECRET     — секрет подписи токенов
 *   SMTP_HOST      — SMTP-сервер (опционально)
 *   SMTP_PORT      — порт SMTP (587)
 *   SMTP_USER      — пользователь SMTP
 *   SMTP_PASS      — пароль SMTP
 *   EMAIL_FROM     — от кого письмо (vibemusic@example.com)
 */
'use strict';

const path = require('path');
const fs = require('fs');
const crypto = require('crypto');
const express = require('express');
const bcrypt = require('bcryptjs');
const jwt = require('jsonwebtoken');
const { DatabaseSync } = require('node:sqlite');

const PORT = Number(process.env.PORT) || 8787;
const DATA_DIR = path.join(__dirname, 'data');
const DB_PATH = process.env.DB_PATH || path.join(DATA_DIR, 'vibemusic.db');

// ---опциональный nodemailer---
let nodemailer = null;
try { nodemailer = require('nodemailer'); } catch { /* not installed — логируем в консоль */ }

// ---каталог данных и секрет---
fs.mkdirSync(DATA_DIR, { recursive: true });

function loadJwtSecret() {
  if (process.env.JWT_SECRET && process.env.JWT_SECRET.length >= 16) return process.env.JWT_SECRET;
  const secretPath = path.join(DATA_DIR, 'secret.key');
  if (fs.existsSync(secretPath)) return fs.readFileSync(secretPath, 'utf8').trim();
  const generated = crypto.randomBytes(48).toString('hex');
  fs.writeFileSync(secretPath, generated, { mode: 0o600 });
  console.log('[auth] JWT_SECRET не задан — сгенерирован новый');
  return generated;
}

const JWT_SECRET = loadJwtSecret();
const TOKEN_TTL = '30d';
const BCRYPT_ROUNDS = 12;
const CODE_TTL_MS = 5 * 60 * 1000; // 5 минут

// ---транспорт почты (опционально)---
function createMailTransport() {
  if (!nodemailer) return null;
  const host = process.env.SMTP_HOST;
  if (!host) return null;
  return nodemailer.createTransport({
    host,
    port: Number(process.env.SMTP_PORT) || 587,
    secure: Number(process.env.SMTP_PORT) === 465,
    auth: { user: process.env.SMTP_USER, pass: process.env.SMTP_PASS },
  });
}
const mailTransport = createMailTransport();
const EMAIL_FROM = process.env.EMAIL_FROM || 'noreply@vibemusic.app';

/** Отправка кода на почту (или лог в консоль) */
async function sendEmailCode(email, code) {
  const text = `Ваш код подтверждения VibeMusic: ${code}\nДействителен 5 минут.`;
  if (mailTransport) {
    try {
      await mailTransport.sendMail({
        from: EMAIL_FROM,
        to: email,
        subject: 'Код подтверждения VibeMusic',
        text,
      });
      console.log(`[email] код отправлен на ${email}`);
    } catch (e) {
      console.error(`[email] ошибка отправки на ${email}:`, e.message);
      // fallback: лог
      console.log(`[email] код для ${email}: ${code}`);
    }
  } else {
    const reason = nodemailer ? 'SMTP не настроен (нет SMTP_HOST)' : 'nodemailer не установлен';
    console.log(`[email] ${reason}. Код для ${email}: ${code}`);
  }
}

// ---база данных---
const db = new DatabaseSync(DB_PATH);
db.exec('PRAGMA journal_mode = WAL;');
db.exec(`
  CREATE TABLE IF NOT EXISTS users (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    email         TEXT    NOT NULL UNIQUE,
    username      TEXT    NOT NULL,
    password_hash TEXT    NOT NULL DEFAULT '',
    phone         TEXT    NOT NULL DEFAULT '',
    email_verified INTEGER NOT NULL DEFAULT 0,
    created_at    TEXT    NOT NULL DEFAULT (datetime('now'))
  );
  CREATE INDEX IF NOT EXISTS idx_users_email ON users(email);
`);
// Проверяем, есть ли колонка email_verified (миграция)
try { db.exec('ALTER TABLE users ADD COLUMN email_verified INTEGER NOT NULL DEFAULT 0'); } catch {}
// Проверяем, есть ли колонка phone (миграция со старой схемы)
try { db.exec("ALTER TABLE users ADD COLUMN phone TEXT NOT NULL DEFAULT ''"); } catch {}

// Таблица кодов подтверждения
db.exec(`
  CREATE TABLE IF NOT EXISTS verification_codes (
    id        INTEGER PRIMARY KEY AUTOINCREMENT,
    email     TEXT NOT NULL,
    code      TEXT NOT NULL,
    action    TEXT NOT NULL DEFAULT 'register',
    expires_at INTEGER NOT NULL,
    used      INTEGER NOT NULL DEFAULT 0,
    created_at INTEGER NOT NULL
  );
  CREATE INDEX IF NOT EXISTS idx_vc_email ON verification_codes(email, action);
`);

const stmtFindUser = db.prepare('SELECT * FROM users WHERE email = ?');
const stmtFindUserByPhone = db.prepare('SELECT * FROM users WHERE phone = ? AND phone != ?');
const stmtFindUserLogin = db.prepare('SELECT * FROM users WHERE (email = ? OR phone = ?) AND phone != ?');
const stmtInsertUser = db.prepare('INSERT INTO users (email, username, password_hash, email_verified) VALUES (?, ?, ?, 1)');
const stmtUserById = db.prepare('SELECT id, email, username, phone, email_verified, created_at FROM users WHERE id = ?');
const stmtUpdatePhone = db.prepare('UPDATE users SET phone = ? WHERE id = ?');
const stmtUpdateUsername = db.prepare('UPDATE users SET username = ? WHERE id = ?');

// ---утилиты---
const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;
const PHONE_RE = /^\+?[1-9]\d{6,14}$/;

function publicUser(row) {
  return { id: row.id, email: row.email, username: row.username, phone: row.phone || '', emailVerified: !!row.email_verified, createdAt: row.created_at };
}

function signToken(user) {
  return jwt.sign({ sub: String(user.id), email: user.email }, JWT_SECRET, { expiresIn: TOKEN_TTL });
}

function sendError(res, status, message) { res.status(status).json({ error: message }); }

function genCode() { return String(Math.floor(100000 + Math.random() * 900000)); }

// ---middleware---
const app = express();
app.disable('x-powered-by');
app.use(express.json({ limit: '16kb' }));

const corsOrigin = process.env.CORS_ORIGIN || '*';
app.use((req, res, next) => {
  res.setHeader('Access-Control-Allow-Origin', corsOrigin);
  res.setHeader('Access-Control-Allow-Methods', 'GET, POST, PUT, OPTIONS');
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Authorization');
  if (req.method === 'OPTIONS') return res.sendStatus(204);
  next();
});

// rate-limit по IP
const rateBuckets = new Map();
const RATE_WINDOW_MS = 60_000;
const RATE_MAX = 20;
function rateLimit(req, res, next) {
  const ip = req.ip || req.socket.remoteAddress || 'unknown';
  const now = Date.now();
  let bucket = rateBuckets.get(ip);
  if (!bucket || bucket.resetAt < now) { bucket = { count: 0, resetAt: now + RATE_WINDOW_MS }; rateBuckets.set(ip, bucket); }
  bucket.count += 1;
  if (bucket.count > RATE_MAX) return sendError(res, 429, 'Слишком много запросов. Подождите минуту.');
  next();
}

// rate-limit для кодов (макс 3 попытки отправки/мин)
const codeRateBuckets = new Map();
function codeRateLimit(req, res, next) {
  const ip = req.ip || req.socket.remoteAddress || 'unknown';
  const now = Date.now();
  let bucket = codeRateBuckets.get(ip);
  if (!bucket || bucket.resetAt < now) { bucket = { count: 0, resetAt: now + RATE_WINDOW_MS }; codeRateBuckets.set(ip, bucket); }
  bucket.count += 1;
  if (bucket.count > 3) return sendError(res, 429, 'Слишком много попыток. Подождите минуту.');
  next();
}

function authMiddleware(req, res, next) {
  const header = req.headers.authorization || '';
  const token = header.startsWith('Bearer ') ? header.slice(7) : null;
  if (!token) return sendError(res, 401, 'Необходима авторизация.');
  try {
    const payload = jwt.verify(token, JWT_SECRET);
    const row = stmtUserById.get(Number(payload.sub));
    if (!row) return sendError(res, 401, 'Аккаунт не найден.');
    req.user = row;
    next();
  } catch { sendError(res, 401, 'Сессия истекла или токен недействителен.'); }
}

// ---эндпоинты---
app.get('/api/health', (_req, res) => res.json({ ok: true, service: 'vibemusic-auth-v2' }));

// ───────── РЕГИСТРАЦИЯ (3 шага) ─────────

/** 1. Отправить код на почту */
app.post('/api/auth/send-code', rateLimit, codeRateLimit, async (req, res) => {
  const { email } = req.body || {};
  if (typeof email !== 'string' || !EMAIL_RE.test(email.trim())) {
    return sendError(res, 400, 'Укажите корректный email.');
  }
  const normalizedEmail = email.trim().toLowerCase();
  const now = Date.now();

  // Чистим старые коды
  db.prepare('DELETE FROM verification_codes WHERE email = ? AND expires_at < ?').run(normalizedEmail, now);

  // Генерируем код
  const code = genCode();
  db.prepare('INSERT INTO verification_codes (email, code, action, expires_at, created_at) VALUES (?, ?, ?, ?, ?)')
    .run(normalizedEmail, code, 'register', now + CODE_TTL_MS, now);

  // Отправляем
  await sendEmailCode(normalizedEmail, code);
  res.json({ ok: true, message: 'Код отправлен на почту.' });
});

/** 2. Подтвердить код */
app.post('/api/auth/verify-code', rateLimit, (req, res) => {
  const { email, code } = req.body || {};
  if (typeof email !== 'string' || typeof code !== 'string') {
    return sendError(res, 400, 'Укажите email и код.');
  }
  const normalizedEmail = email.trim().toLowerCase();
  const now = Date.now();

  const row = db.prepare(
    'SELECT * FROM verification_codes WHERE email = ? AND code = ? AND action = ? AND used = 0 AND expires_at > ? ORDER BY id DESC LIMIT 1'
  ).get(normalizedEmail, code.trim(), 'register', now);

  if (!row) return sendError(res, 400, 'Неверный или истёкший код.');
  db.prepare('UPDATE verification_codes SET used = 1 WHERE id = ?').run(row.id);
  res.json({ ok: true, message: 'Email подтверждён.' });
});

/** 3. Завершить регистрацию (после верификации кода) */
app.post('/api/auth/complete-registration', rateLimit, (req, res) => {
  const { email, password } = req.body || {};
  if (typeof email !== 'string' || !EMAIL_RE.test(email.trim())) {
    return sendError(res, 400, 'Укажите корректный email.');
  }
  if (typeof password !== 'string' || password.length < 8 || password.length > 128) {
    return sendError(res, 400, 'Пароль должен быть от 8 до 128 символов.');
  }
  const normalizedEmail = email.trim().toLowerCase();
  const displayName = normalizedEmail.split('@')[0].slice(0, 32);

  // Проверяем, что код был подтверждён (есть использованный код за последние 10 мин)
  const verified = db.prepare(
    'SELECT id FROM verification_codes WHERE email = ? AND action = ? AND used = 1 AND created_at > ? LIMIT 1'
  ).get(normalizedEmail, 'register', Date.now() - 600_000);

  if (!verified) return sendError(res, 400, 'Сначала подтвердите email через код.');

  if (stmtFindUser.get(normalizedEmail)) {
    return sendError(res, 409, 'Пользователь с таким email уже зарегистрирован.');
  }

  const hash = bcrypt.hashSync(password, BCRYPT_ROUNDS);
  const info = stmtInsertUser.run(normalizedEmail, displayName, hash);
  const row = stmtUserById.get(Number(info.lastInsertRowid));
  // Чистим коды
  db.prepare('DELETE FROM verification_codes WHERE email = ?').run(normalizedEmail);
  res.status(201).json({ token: signToken(row), user: publicUser(row) });
});

// ───────── ВХОД ─────────

/** Вход по паролю (email или телефон) */
app.post('/api/auth/login', rateLimit, (req, res) => {
  const { login, password } = req.body || {};
  if (typeof login !== 'string' || typeof password !== 'string') {
    return sendError(res, 400, 'Укажите email/телефон и пароль.');
  }
  const trimmed = login.trim();
  const isEmail = EMAIL_RE.test(trimmed);
  // Ищем по email или по телефону
  let row;
  if (isEmail) {
    row = stmtFindUser.get(trimmed.toLowerCase());
  } else {
    const phoneClean = trimmed.replace(/[^+\d]/g, '');
    row = stmtFindUserByPhone.get(phoneClean, '');
  }
  if (!row) {
    return sendError(res, 401, 'Неверный email/телефон или пароль.');
  }
  if (!row.password_hash) return sendError(res, 401, 'Для этого аккаунта нужен вход по коду.');
  if (!bcrypt.compareSync(password, row.password_hash)) {
    return sendError(res, 401, 'Неверный email/телефон или пароль.');
  }
  res.json({ token: signToken(row), user: publicUser(row) });
});

/** Отправить код для входа */
app.post('/api/auth/send-code-login', rateLimit, codeRateLimit, async (req, res) => {
  const { login } = req.body || {};
  if (typeof login !== 'string') return sendError(res, 400, 'Укажите email или телефон.');
  const trimmed = login.trim();
  const isEmail = EMAIL_RE.test(trimmed);
  let row, target;
  if (isEmail) {
    target = trimmed.toLowerCase();
    row = stmtFindUser.get(target);
    if (!row) return sendError(res, 404, 'Аккаунт с таким email не найден.');
  } else {
    const phoneClean = trimmed.replace(/[^+\d]/g, '');
    row = stmtFindUserByPhone.get(phoneClean, '');
    if (!row) return sendError(res, 404, 'Аккаунт с таким телефоном не найден.');
    target = row.email; // шлём на почту (SMS позже)
  }
  const now = Date.now();
  db.prepare('DELETE FROM verification_codes WHERE email = ? AND action = ? AND expires_at < ?').run(target, 'login', now);
  const code = genCode();
  db.prepare('INSERT INTO verification_codes (email, code, action, expires_at, created_at) VALUES (?, ?, ?, ?, ?)')
    .run(target, code, 'login', now + CODE_TTL_MS, now);
  await sendEmailCode(target, code);
  res.json({ ok: true, message: 'Код для входа отправлен на почту.' });
});

/** Вход по коду */
app.post('/api/auth/login-with-code', rateLimit, (req, res) => {
  const { login, code } = req.body || {};
  if (typeof login !== 'string' || typeof code !== 'string') {
    return sendError(res, 400, 'Укажите email/телефон и код.');
  }
  const trimmed = login.trim();
  const isEmail = EMAIL_RE.test(trimmed);
  let row, target;
  if (isEmail) {
    target = trimmed.toLowerCase();
    row = stmtFindUser.get(target);
    if (!row) return sendError(res, 404, 'Аккаунт с таким email не найден.');
  } else {
    const phoneClean = trimmed.replace(/[^+\d]/g, '');
    row = stmtFindUserByPhone.get(phoneClean, '');
    if (!row) return sendError(res, 404, 'Аккаунт с таким телефоном не найден.');
    target = row.email;
  }
  const now = Date.now();
  const vc = db.prepare(
    'SELECT id FROM verification_codes WHERE email = ? AND code = ? AND action = ? AND used = 0 AND expires_at > ? ORDER BY id DESC LIMIT 1'
  ).get(target, code.trim(), 'login', now);
  if (!vc) return sendError(res, 400, 'Неверный или истёкший код.');
  db.prepare('UPDATE verification_codes SET used = 1 WHERE id = ?').run(vc.id);
  db.prepare('DELETE FROM verification_codes WHERE email = ? AND action = ?').run(target, 'login');
  res.json({ token: signToken(row), user: publicUser(row) });
});

// ───────── ПРОФИЛЬ ─────────

/** Информация об аккаунте */
app.get('/api/auth/me', authMiddleware, (req, res) => {
  res.json({ user: publicUser(req.user) });
});

/** Добавить/обновить телефон */
app.put('/api/auth/profile/phone', authMiddleware, (req, res) => {
  const { phone } = req.body || {};
  const phoneStr = typeof phone === 'string'
    ? phone.trim().replace(/[^+\d]/g, '').slice(0, 20)
    : '';
  if (phoneStr && !PHONE_RE.test(phoneStr)) {
    return sendError(res, 400, 'Некорректный номер телефона.');
  }
  stmtUpdatePhone.run(phoneStr, req.user.id);
  const row = stmtUserById.get(req.user.id);
  res.json({ user: publicUser(row) });
});

/** Обновить имя пользователя */
app.put('/api/auth/profile/username', authMiddleware, (req, res) => {
  const { username } = req.body || {};
  if (typeof username !== 'string' || username.trim().length < 2 || username.trim().length > 32) {
    return sendError(res, 400, 'Имя от 2 до 32 символов.');
  }
  stmtUpdateUsername.run(username.trim(), req.user.id);
  const row = stmtUserById.get(req.user.id);
  res.json({ user: publicUser(row) });
});

// ───────── СИНХРОНИЗАЦИЯ ─────────

app.post('/api/sync/push', authMiddleware, (req, res) => {
  const userId = Number(req.user.id);
  const { items } = req.body || {};
  if (!Array.isArray(items)) return sendError(res, 400, 'Ожидается массив items.');
  const now = Date.now();
  const stmtUpsert = db.prepare('INSERT OR REPLACE INTO sync_data (user_id, key, value, updated_at) VALUES (?, ?, ?, ?)');
  for (const item of items) {
    if (typeof item.key !== 'string' || !item.key) continue;
    const val = typeof item.value === 'string' ? item.value : JSON.stringify(item.value ?? {});
    stmtUpsert.run(userId, item.key, val, now);
  }
  res.json({ ok: true, syncedAt: now });
});

app.get('/api/sync/pull', authMiddleware, (req, res) => {
  const userId = Number(req.user.id);
  const rows = db.prepare('SELECT key, value, updated_at FROM sync_data WHERE user_id = ?').all(userId);
  const items = {};
  for (const r of rows) items[r.key] = { value: r.value, updatedAt: Number(r.updated_at) };
  res.json({ items });
});

// ───────── ОШИБКИ ─────────

app.use((_req, res) => sendError(res, 404, 'Не найдено.'));
app.use((err, _req, res, _next) => {
  if (err.type === 'entity.parse.failed' || err instanceof SyntaxError) return sendError(res, 400, 'Некорректный JSON.');
  console.error('[auth] ошибка:', err.message);
  sendError(res, 500, 'Внутренняя ошибка сервера.');
});

app.listen(PORT, () => {
  console.log(`[auth] VibeMusic auth-server v2 запущен на порту ${PORT}, база: ${DB_PATH}`);
  if (mailTransport) console.log('[auth] SMTP настроен — письма уходят на почту');
  else console.log('[auth] SMTP не настроен — коды выводятся в консоль. Установи nodemailer и SMTP_* переменные для отправки писем.');
});
