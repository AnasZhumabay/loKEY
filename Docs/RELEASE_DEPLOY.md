# loKEY — выкладка на сервер (ветка `release`)

Дата: 2026-12-06. Ветка `release` отправлена, PR #3 в main.
**Слияние в main сразу выкатит всё в прод**: деплоит CI, образ `api:sha-<commit>`.

## Адреса

| Что | Адрес |
|---|---|
| Prod API | https://api.lo-key.org |
| Staging API | https://staging-api.lo-key.org |
| Веб | https://app.lo-key.org (Firebase Hosting) |
| Образы | `europe-west1-docker.pkg.dev/lo-key-516005/lokey/api:sha-<commit>` |

На VM: Docker Compose, Caddy (HTTPS) → api:8080 → PostgreSQL 16, файлы в `/data/blobs`.

## Сведённые ветки

`release` = `origin/main` + ветки ниже, по очереди:

1. **`backend-wip`**: сброс пароля по почте, новые настройки, светлая тема, «Итоги года», веб-клиент `web/`.
2. **`security-backend-hardening`**: B-01…B-20, сброс ключа чата с паролем и 2FA.
3. **`security-crypto`**: P0/P1, ротация ключей, «Выйти и стереть все данные».
4. **Настройка под сервер** (см. ниже).
5. **Свежий `main`** с инфраструктурой серверщика (`infra/`, PR #4).
6. **Android** перенесён в папку `android/`.

Как решены конфликты:

- **Сброс ключа чата** был сделан в двух ветках по-разному, оставлены оба способа:
  - `PUT /v1/chat/identity/reset` разрешён только в первые 10 минут после входа. Его уже вызывают iOS, веб и Android.
  - `POST /v1/chat/identity/reset` требует пароль, а при включённой 2FA ещё и код.
  - Оба способа пишут событие `chatKeyReset` в журнал и ограничены 3 сменами в час.
- **Экран настроек**: кнопка «Выйти и стереть все данные» перенесена в новый дизайн.
- **Xcode-проект** пересобран через `xcodegen`.

## Что изменено под сервер

### Бэкенд (`backend/`)

- **CORS** для `https://app.lo-key.org`. Список можно поменять в `LOKEY_CORS_ORIGINS` (через запятую). Куки не используются, только Bearer-токены. Заголовок `Retry-After` доступен сайту.
- **Адрес БД**: если `LOKEY_DATABASE_URL` не задан, он собирается из `POSTGRES_PASSWORD`. Значения по умолчанию: `POSTGRES_USER=lokey`, `POSTGRES_DB=lokey`, `POSTGRES_HOST=db`, `POSTGRES_PORT=5432`.
- **Секретный ключ**: `LOKEY_SECRET_KEY`, случайная строка от 32 символов.
- **Файлы**: в образе задано `LOKEY_BLOB_DIR=/data/blobs`.
- **Режим**: без `LOKEY_ENV` сервер работает как prod. Тогда нет `/docs` и нет тестовых покупок.
- **Порт и проверки**: сервер слушает 8080, проверка готовности на `/health/ready` (БД отвечает), проверка «процесс жив» на `/health`.
- **Миграции** запускаются сами при старте контейнера (`alembic upgrade head`).
- Адрес отправителя писем по умолчанию: `no-reply@lo-key.org`.
- `/metrics` пока нет, добавим позже.

### Веб (`web/`)

- `firebase.json`:
  - все пути отдаются через `index.html`;
  - строгая политика безопасности (CSP): `connect-src` разрешает только сам сайт и оба адреса API;
  - долгий кэш для `/assets` и `/fonts`.
- `.firebaserc`: проект `lo-key-516005`. **Проверить**, что сайт Firebase находится именно в этом проекте.
- Адрес API берётся из конфига, в коде его нет:
  - `.env.production` → `VITE_API_BASE=https://api.lo-key.org`
  - `.env.staging` → `VITE_API_BASE=https://staging-api.lo-key.org`
  - Если адрес не задан, сборка падает.

```sh
cd web
npm ci
npm run build            # боевая сборка → dist/
npm run build:staging    # тестовая сборка → dist/
firebase deploy --only hosting
```

### iOS

`loKEY/App/AppStore.swift`, `AppConfig.apiBaseURL`:

- Debug → `https://staging-api.lo-key.org`
- Release → `https://api.lo-key.org`

### Android (папка `android/`)

Отдельный Gradle-проект. Xcode его не видит: `project.yml` берёт только папки `loKEY*`. Сборка: `cd android && ./gradlew assembleDebug` (нужен `local.properties` с `sdk.dir`, в git он не попадает).

`app/build.gradle.kts`, `API_BASE_URL`:

- debug → `https://staging-api.lo-key.org` (по умолчанию в debug включены моки)
- release → `https://api.lo-key.org`

## Проверено

- Бэкенд: прошли 132 теста, из них 6 новых в `tests/test_deploy.py` (CORS, сборка адреса БД).
- Веб: прошли 9 тестов; обе сборки, prod и staging, подставляют нужный адрес API.
- Docker-образ API собирается. Внутри образа: `prod`, `/data/blobs`, CORS для app.lo-key.org, адрес БД `db:5432/lokey`.
- iOS: собирается (симулятор).
- Android: собираются debug и release.

### Проверка на живом бэкенде (локально, Docker, ветка `release`)

- **Найдена и исправлена ошибка:** после слияния веток у миграций было две «головы» (`a1b2c3d4e5f6` сброс пароля и `b9a4c1d27e30` hardening). Из-за этого контейнер не запускался (`alembic upgrade head` падал), и на сервере было бы так же. Добавлена миграция-слияние `c7e1f0a2b3d4` и тест `test_migrations_have_one_head`. На чистой базе миграции дают ровно схему моделей (`alembic check`: изменений нет).
- **Сайт → бэкенд, по шагам:** регистрация, новый кейс, шифрование и загрузка файла, открытие и расшифровка файла, чат между двумя аккаунтами (код-приглашение, сообщение отправлено, получено и расшифровано). Все запросы отвечают 2xx, ошибок в консоли нет.
- **iOS и Android:** все запросы приложений (iOS 42, Android 39) есть на сервере (сверено с `/openapi.json`). Через интерфейс приложений не проверялось: это сделать после выкладки на staging.

## Передать тому, кто настраивал сервер

1. `Dockerfile` лежит в **`backend/`**, сборку в CI надо запускать из этой папки.
2. Если сервис Postgres в их compose называется не `db`, задать `POSTGRES_HOST`.
3. API стоит за Caddy, поэтому нужна `FORWARDED_ALLOW_IPS` с подсетью Caddy. Иначе ограничения по IP (защита входа, лимиты) будут видеть адрес Caddy вместо адреса клиента.
4. Чтобы письма для сброса пароля отправлялись, нужны `LOKEY_SMTP_HOST`, `LOKEY_SMTP_PORT`, `LOKEY_SMTP_USER`, `LOKEY_SMTP_PASSWORD`. Без них в проде письма не уходят.
5. Для staging тот же образ, но со своими `POSTGRES_PASSWORD` и `LOKEY_SECRET_KEY`. Если тестовый сайт будет на другом домене, добавить его в `LOKEY_CORS_ORIGINS`.

## Следующий шаг

Слить PR #3 в main. Контейнеры ставит `deploy.yml` с `docker-compose.prod.yml` (см. `infra/ARCHITECTURE.md`), в main их пока нет: без них слияние ничего не выкатит.
