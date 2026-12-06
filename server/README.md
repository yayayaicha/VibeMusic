# VibeMusic Auth Server

Сервер регистрации и входа для приложения VibeMusic (Stage 1).

## Стек
- **Node.js ≥ 22.13** (используется встроенный модуль `node:sqlite` — нативные зависимости не нужны)
- **Express** — HTTP-фреймворк
- **bcryptjs** — хеширование паролей (12 раундов)
- **jsonwebtoken** — JWT-токены (HS256, срок жизни 30 дней)

## Эндпоинты
| Метод | Путь | Описание |
|---|---|---|
| GET  | `/api/health` | Проверка живости |
| POST | `/api/auth/register` | `{email, password, username?}` → `{token, user}` (201) |
| POST | `/api/auth/login` | `{email, password}` → `{token, user}` (200) |
| GET  | `/api/auth/me` | `Authorization: Bearer <token>` → `{user}` (200) |

Правила: email нормализуется (lowercase, уникален), пароль 8–128 символов,
rate-limit 20 запросов/минуту на IP для auth-эндпоинтов, ошибки входа не раскрывают
существование аккаунта.

## Запуск локально
```bash
npm install
npm start          # порт 8787 (или PORT=XXXX npm start)
```

## Деплой (Render / Railway)

### Текущее состояние продакшена (задепложено и проверено)
- **Railway**: проект `vibemusic-auth`, сервис `vibemusic-auth` (workspace `yayayaicha's Projects`).
  - Продакшен-адрес: **https://vibemusic-auth-production.up.railway.app** ✅ (проверено: health/register/login/me + persistence после redeploy)
  - Переменные: `JWT_SECRET` (задан), `NODE_VERSION=24`
  - Volume `vibemusic-auth-volume` примонтирован к `/app/data` — SQLite переживает redeploy.
- Кастомный домен **не используется**: `vibemusic.com` не принадлежит владельцу
  проекта (зарегистрирован третьим лицом, на нём старая страница 2010 года).
  Приложение ходит напрямую на рабочий адрес Railway.

### Свой домен — опционально (когда купите)
Если захотите красивый адрес (например, купите домен на Namecheap/Reg.ru, ~$10/год):
1. Привязать его к сервису: `railway domain <ваш-домен>` (в каталоге `server/`).
2. В DNS-панели нового домена добавить записи, которые покажет
   `railway domain status <ваш-домен>` (обычно CNAME + TXT верификации).
3. Поменять `BASE_URL` в `app/src/main/java/com/violetmusic/app/data/AuthRepository.kt`
   на `https://<ваш-домен>` и пересобрать приложение.

### Как переехать/пересоздать вручную
1. Каталог `server/` — это готовый web service (start command: `npm start`).
2. Установите **Node.js ≥ 22.13** (на Railway уже стоит `NODE_VERSION=24`).
3. Задайте переменную окружения **`JWT_SECRET`** (длинная случайная строка, ≥16 символов).
   Без неё сервер сгенерирует секрет и сохранит в `data/secret.key` — допустимо для
   одиночного инстанса, но при ребилде/переезде все токены инвалидируются.
4. `PORT` задаётся платформой автоматически.
5. **Диск:** файл БД `data/vibemusic.db`. На Railway volume уже примонтирован к `/app/data`;
   на Render эфемерный диск — подключите Persistent Disk и укажите `DB_PATH`.
6. Адрес сервера в приложении: константа `BASE_URL` (+ `FALLBACK_URL`)
   в `app/src/main/java/com/violetmusic/app/data/AuthRepository.kt`.

## Переменные окружения
| Переменная | По умолчанию | Описание |
|---|---|---|
| `PORT` | `8787` | Порт HTTP |
| `JWT_SECRET` | генерируется в `data/secret.key` | Секрет подписи JWT |
| `DB_PATH` | `data/vibemusic.db` | Путь к файлу SQLite |
| `CORS_ORIGIN` | `*` | Access-Control-Allow-Origin |