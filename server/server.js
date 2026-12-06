/**
 * VibeMusic — сервер аутентификации.
 *
 * Стек: Node.js >= 22.13 (встроенный node:sqlite), Express, bcryptjs, jsonwebtoken.
 * Хранилище: SQLite-файл data/vibemusic.db (создаётся автоматически).
 *
 * Переменные окружения:
 *   PORT        — порт HTTP-сервера (по умолчанию 8787)
 *   JWT_SECRET  — секрет подписи токенов (если не задан, генерируется и сохраняется
 *                 в data/secret.key — нормально для одиночного деплоя, но для
 *                 продакшена задайте секрет через панель Render/Railway)
 *   CORS_ORIGIN — разрешённый origin (по умолчанию *; API использует Bearer-токены)
 *
 * Запуск:  npm install && npm start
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

// ---каталог данных и секрет---
fs.mkdirSync(DATA_DIR, { recursive: true });

function loadJwtSecret() {
  if (process.env.JWT_SECRET && process.env.JWT_SECRET.length >= 16) {
    return process.env.JWT_SECRET;
  }
  const secretPath = path.join(DATA_DIR, 'secret.key');
  if (fs.existsSync(secretPath)) {
    return fs.readFileSync(secretPath, 'utf8').trim();
  }
  const generated = crypto.randomBytes(48).toString('hex');
  fs.writeFileSync(secretPath, generated, { mode: 0o600 });
  console.log('[auth] JWT_SECRET не задан — сгенерирован новый секрет в data/secret.key');
  return generated;
}

const JWT_SECRET = loadJwtSecret();
const TOKEN_TTL = '30d';
const BCRYPT_ROUNDS = 12;

// ---база данных---
const db = new DatabaseSync(DB_PATH);
db.exec('PRAGMA journal_mode = WAL;');
db.exec(`
  CREATE TABLE IF NOT EXISTS users (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    email         TEXT    NOT NULL UNIQUE,
    username      TEXT    NOT NULL,
    password_hash TEXT    NOT NULL,
    phone         TEXT    NOT NULL DEFAULT '',
    created_at    TEXT    NOT NULL DEFAULT (datetime('now'))
  );
  CREATE INDEX IF NOT EXISTS idx_users_email_lower ON users(email);
`);

const stmtFindUser = db.prepare('SELECT * FROM users WHERE email = ?');
const stmtInsertUser = db.prepare(
  'INSERT INTO users (email, username, password_hash, phone) VALUES (?, ?, ?, ?)'
);
const stmtUserById = db.prepare('SELECT id, email, username, phone, created_at FROM users WHERE id = ?');

// ---таблицы синхронизации данных---
db.exec(`
  CREATE TABLE IF NOT EXISTS sync_data (
    user_id    INTEGER NOT NULL,
    key        TEXT    NOT NULL,
    value      TEXT    NOT NULL DEFAULT '{}',
    updated_at INTEGER NOT NULL,
    PRIMARY KEY (user_id, key)
  );
`);

// ---утилиты---
const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

function publicUser(row) {
  return { id: row.id, email: row.email, username: row.username, phone: row.phone || '', createdAt: row.created_at };
}

function signToken(user) {
  return jwt.sign({ sub: String(user.id), email: user.email }, JWT_SECRET, { expiresIn: TOKEN_TTL });
}

function sendError(res, status, message) {
  res.status(status).json({ error: message });
}

// ---простой rate-limit по IP (in-memory)---
const rateBuckets = new Map(); // ip -> { count, resetAt }
const RATE_WINDOW_MS = 60_000;
const RATE_MAX = 20; // запросов в минуту на IP для auth-эндпоинтов

function rateLimit(req, res, next) {
  const ip = req.ip || req.socket.remoteAddress || 'unknown';
  const now = Date.now();
  let bucket = rateBuckets.get(ip);
  if (!bucket || bucket.resetAt < now) {
    bucket = { count: 0, resetAt: now + RATE_WINDOW_MS };
    rateBuckets.set(ip, bucket);
  }
  bucket.count += 1;
  if (bucket.count > RATE_MAX) {
    return sendError(res, 429, 'Слишком много запросов. Подождите минуту.');
  }
  next();
}

// ---middleware---
const app = express();
app.disable('x-powered-by');
app.use(express.json({ limit: '16kb' }));

const corsOrigin = process.env.CORS_ORIGIN || '*';
app.use((req, res, next) => {
  res.setHeader('Access-Control-Allow-Origin', corsOrigin);
  res.setHeader('Access-Control-Allow-Methods', 'GET, POST, OPTIONS');
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Authorization');
  if (req.method === 'OPTIONS') return res.sendStatus(204);
  next();
});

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
  } catch {
    sendError(res, 401, 'Сессия истекла или токен недействителен.');
  }
}

// ---эндпоинты---
app.get('/api/health', (_req, res) => res.json({ ok: true, service: 'vibemusic-auth' }));

app.post('/api/auth/register', rateLimit, (req, res) => {
  const { email, password, username, phone } = req.body || {};
  if (typeof email !== 'string' || !EMAIL_RE.test(email.trim())) {
    return sendError(res, 400, 'Укажите корректный email.');
  }
  if (typeof password !== 'string' || password.length < 8 || password.length > 128) {
    return sendError(res, 400, 'Пароль должен быть от 8 до 128 символов.');
  }
  const normalizedEmail = email.trim().toLowerCase();
  const displayName =
    typeof username === 'string' && username.trim().length >= 2 && username.trim().length <= 32
      ? username.trim()
      : normalizedEmail.split('@')[0].slice(0, 32);

  if (stmtFindUser.get(normalizedEmail)) {
    return sendError(res, 409, 'Пользователь с таким email уже зарегистрирован.');
  }

  // Нормализуем номер телефона: убираем всё кроме цифр и +
  const phoneStr = typeof phone === 'string'
    ? phone.trim().replace(/[^+\d]/g, '').slice(0, 20)
    : '';

  const hash = bcrypt.hashSync(password, BCRYPT_ROUNDS);
  const info = stmtInsertUser.run(normalizedEmail, displayName, hash, phoneStr);
  const row = stmtUserById.get(Number(info.lastInsertRowid));
  res.status(201).json({ token: signToken(row), user: publicUser(row) });
});

app.post('/api/auth/login', rateLimit, (req, res) => {
  const { email, password } = req.body || {};
  if (typeof email !== 'string' || typeof password !== 'string') {
    return sendError(res, 400, 'Укажите email и пароль.');
  }
  const normalizedEmail = email.trim().toLowerCase();
  const row = stmtFindUser.get(normalizedEmail);
  // Единое сообщение об ошибке, чтобы не раскрывать существование аккаунта.
  if (!row || !bcrypt.compareSync(password, row.password_hash)) {
    return sendError(res, 401, 'Неверный email или пароль.');
  }
  res.json({ token: signToken(row), user: publicUser(row) });
});

app.get('/api/auth/me', authMiddleware, (req, res) => {
  res.json({ user: publicUser(req.user) });
});

// ---синхронизация данных (избранное, плейлисты, настройки)---
app.post('/api/sync/push', authMiddleware, (req, res) => {
  const userId = Number(req.user.id);
  const { items } = req.body || {};
  if (!Array.isArray(items)) return sendError(res, 400, 'Ожидается массив items.');
  const now = Date.now();
  const stmtUpsert = db.prepare(
    'INSERT OR REPLACE INTO sync_data (user_id, key, value, updated_at) VALUES (?, ?, ?, ?)'
  );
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
  for (const r of rows) {
    items[r.key] = { value: r.value, updatedAt: Number(r.updated_at) };
  }
  res.json({ items });
});

// 404 и обработчик ошибок
app.use((_req, res) => sendError(res, 404, 'Не найдено.'));
// eslint-disable-next-line no-unused-vars
app.use((err, _req, res, _next) => {
  if (err.type === 'entity.parse.failed' || err instanceof SyntaxError) {
    return sendError(res, 400, 'Некорректный JSON в запросе.');
  }
  console.error('[auth] ошибка:', err.message);
  sendError(res, 500, 'Внутренняя ошибка сервера.');
});

app.listen(PORT, () => {
  console.log(`[auth] VibeMusic auth-server запущен на порту ${PORT}, база: ${DB_PATH}`);
});