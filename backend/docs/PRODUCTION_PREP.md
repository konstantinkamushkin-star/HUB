# Подготовка к production (до аренды сервера)

Чеклист и решения, которые стоит зафиксировать **до** выбора VPS. Реальные секреты храните в менеджере паролей или в секретах CI/CD — **не** коммитьте в репозиторий.

## 1. Секреты и переменные окружения

| Переменная | Назначение | Где хранить значение |
|------------|------------|----------------------|
| `JWT_SECRET` | Подпись JWT | Менеджер паролей; сгенерировать: `openssl rand -base64 48` |
| `DB_*` | PostgreSQL | Секреты хостинга / managed DB |
| `REDIS_PASSWORD` | Redis (если включён) | Секреты хостинга |
| `SMTP_*` | Почта (сброс пароля и т.д.) | Секреты |
| `OPENAI_API_KEY` | Импорт поездок (опционально) | Секреты |

Полный перечень см. в корне backend: `.env.example`.

## 2. Домены и HTTPS

Запишите заранее (в этом файле или в wiki), без реальных секретов:

- **API**: один поддомен удобен для TLS и CORS, например `https://api.divehub.example`.
- **CORS_ORIGINS**: только точные origin’ы браузерных клиентов (с протоколом и без trailing slash):
  - админка: `https://admin.divehub.example`
  - веб-приложение (если есть): `https://app.divehub.example`
- **Нативное iOS-приложение** обычно не шлёт браузерный `Origin`; для мобильного API часто достаточно тех origin’ов, которые реально открывают API в браузере (админка, веб). Уточните под ваши клиенты.

HTTPS на границе: **Caddy** или **Nginx** + Let’s Encrypt, либо TLS у облачного балансировщика.

## 3. Проверка «как в проде» локально

1. PostgreSQL **с PostGIS**, пустая или тестовая БД.
2. Прогнать миграции (как у вас принято: скрипты `npm run migrate:*` из `package.json`).
3. В `.env` для проверки:
   - `NODE_ENV=production`
   - `CORS_ORIGINS=https://ваш-тестовый-origin.example` (или список через запятую) — **обязательно**, иначе приложение не стартует в production.
4. Команды:

```bash
npm ci
npm run verify:prod-build   # только сборка
# затем с поднятой БД и Redis:
npm run start:prod
```

Проверка: `GET /api/health`, при необходимости — авторизация и критичные эндпоинты.

**Docker (опционально):** из папки `backend` — `docker compose up --build` (см. `docker-compose.yml`). После первого старта БД выполните миграции с хоста или из контейнера API (те же `npm run migrate:*` при установленных зависимостях) — автоматический прогон миграций в compose не встроен.

## 4. Медиа (`uploads/media`) и Dive Editor

| Сценарий | Рекомендация |
|----------|----------------|
| Один инстанс API | Достаточно каталога на диске + бэкап тома |
| Несколько инстансов | Общий сетевой том **или** объектное хранилище (S3-совместимое) + доработка `MediaService` |

Текущая реализация — **локальный диск** относительно рабочей директории процесса (`uploads/media`).

**Public GET signature (feed/explore):**

- New public uploads always land under `uploads/media/s/` and **require** `?exp=&sig=` on GET (even if the env flag is forced off).
- `MEDIA_PUBLIC_REQUIRE_SIGNATURE` unset → **defaults to true** whenever `NODE_ENV` is not `development`/`local` (see `resolvePublicMediaRequireSignature`). Set explicitly to `false` only for legacy flat UUID migration windows.
- Prefer leaving the flag unset (or `true`) in staging/production; clients re-sign feed URLs.

**Dive Editor** (`/api/v1/image/*`): промежуточные загрузки — `IMAGE_PROCESSING_WORK_DIR` (по умолчанию `uploads/image-processing`); готовые кадры пишутся в `uploads/media` (UUID.jpg) через `MediaService`. В Docker Compose оба пути лежат под `/app/uploads` (том `divehub_uploads`). Задайте `IMAGE_PROCESSING_WORK_DIR` явно при кастомном layout (см. `.env.example`).

## 5. Где держать PostgreSQL

- **На том же VPS**, что и API: проще старт, вы сами настраиваете бэкапы и обновления; нужен образ/пакет с **PostGIS**.
- **Managed** (Neon, Supabase, RDS, Aiven и т.д.): проще бэкапы и доступность; VPS можно взять меньше по RAM.

От выбора зависит размер VPS и политика бэкапов.

## 6. Redis

В production используйте **отдельный** Redis (контейнер на том же хосте или managed). При `NODE_ENV=production` (или `REDIS_REQUIRED=true`) приложение **не стартует** без Redis — in-memory fallback только для local/dev. Access-token denylist дополнительно пишется в Postgres (`066_access_token_denylist`) и при недоступности Redis в production проверки denylist **fail closed**.

## 7. WebSocket (чат)

- **Один инстанс** API — проще всего.
- **Несколько инстансов** за балансировщиком — нужны **sticky sessions** (cookie/session affinity) **или** доработка архитектуры (общий pub/sub, другой транспорт).

Решение заранее влияет на конфиг балансировщика и масштабирование.

## 8. За reverse proxy

Когда API за Nginx/Caddy/облаком, задайте `TRUST_PROXY` (см. `.env.example`) — иначе rate limit и логи по IP могут быть неверными.

## 9. Российский vault PII (split storage)

Российские учётки (`data_region=ru`) хранят PII только на RU Postgres; основной API (NL/foreign) держит остальные данные.

| Переменная | Назначение |
|------------|------------|
| `RU_DB_HOST` | Хост RU Postgres (часто `127.0.0.1` через SSH-tunnel) |
| `RU_DB_PORT` | Порт (по умолчанию `5432`) |
| `RU_DB_USERNAME` / `RU_DB_PASSWORD` / `RU_DB_DATABASE` | Доступ к БД `ru_accounts` |
| `RU_DB_REQUIRED` | Если `true`, `GET /api/health` → unhealthy при недоступном vault |

Шаги деплоя:

1. Поднять Postgres на RU (`deploy/ru-accounts-compose.yml` или эквивалент).
2. Применить `migrations/ru/001_ru_account_pii.sql` на RU DB.
3. На NL: миграции `050`…`071` через `npm run migrate:*` / `apply-all-migrations.cjs` (включая `071_ru_account_data_region.sql`).
4. SSH-tunnel контейнер (`ru-db-tunnel` в `docker-compose.server.yml`) → задайте `RU_DB_SSH_HOST` (и при необходимости `RU_DB_SSH_USER` / `RU_DB_SSH_PORT`), затем `RU_DB_HOST=ru-db-tunnel` (или `127.0.0.1` при туннеле на хосте).
5. Проверка: `GET /api/health` → `ruDb: "up"`; GDPR delete чистит `ru_account_pii` (см. `GDPR_RUNBOOK.md` §8.2).

**Не коммитить** ключи туннеля и пароли. VPN (Hiddify/Amnezia/AdGuard на хостах) не трогать при деплое API — отдельные unit-файлы.

---

**Связанные файлы:** `.env.example`, `.env.production.example`, `Dockerfile`, `docker-compose.yml`, `docker-compose.server.yml`, `deploy/ru-accounts-compose.yml`, скрипт `verify:prod-build` в `package.json`, `docs/GDPR_RUNBOOK.md`.
