# loKEY: запуск сервера в Google Cloud для iPhone-приложения

Инструкция для того, кто поднимает сервер. Итог работы — **один HTTPS-адрес** (например `https://api.example.com`),
который мы впишем в iOS-приложение.

## Что это за сервер

- FastAPI + PostgreSQL, всё в Docker (`docker-compose.yml` + `docker-compose.prod.yml`).
- Контракт API **1.3.0**, проверка: `GET /health` → `{"status":"ok","contract":"1.3.0"}`.
- Сервер хранит **только шифртекст**: файлы, ключи и сообщения шифруются в приложении. Расшифровать их сервер не может.
- HTTPS делает Caddy сам (сертификат Let's Encrypt), нужен только домен.

## Требования iPhone-приложения (обязательно)

| Что | Почему |
|---|---|
| **HTTPS с настоящим сертификатом** | iOS не подключается по `http://` и к самоподписанным сертификатам |
| **Домен**, а не голый IP | Let's Encrypt выдаёт сертификат только на домен |
| `GET /health` отвечает `"contract":"1.3.0"` | иначе форматы данных не совпадут |
| Тело запроса до **6 ГБ** | файлы загружаются целиком (в Caddyfile уже `max_size 6GB`) |
| Постоянный диск для файлов | файлы лежат в Docker-томе `blobs` (`/data/blobs`), их нельзя терять при перезапуске |

## Где запускать: Compute Engine (виртуальная машина)

**Рекомендуем обычную ВМ, а не Cloud Run.** Файлы сейчас хранятся на локальном диске (`LocalBlobStorage`),
а Cloud Run не хранит диск между перезапусками: загруженные файлы пропадут. Cloud Run станет возможен, когда
хранилище переведут на Google Cloud Storage (в коде для этого есть заготовка: `app/storage.py`).

### 1. Создать ВМ

- Compute Engine → VM instances → Create.
- Тип: **e2-small** (2 vCPU, 2 ГБ) для начала, регион ближе к пользователям.
- Образ: **Ubuntu 22.04 LTS**, диск **SSD 30+ ГБ** (под файлы пользователей; потом можно увеличить).
- Firewall: включить **Allow HTTP** и **Allow HTTPS** (порты 80 и 443). Порты 8080 и 5432 наружу **не открывать**.
- VPC network → IP addresses: сделать внешний IP машины **статическим**, иначе он сменится после перезагрузки.

### 2. Домен

У регистратора домена создать **A-запись**: `api.example.com → <статический IP ВМ>`.
Проверить: `dig +short api.example.com` должен вернуть этот IP. Без этого Caddy не получит сертификат.

### 3. Docker на ВМ

```bash
sudo apt update && sudo apt install -y docker.io docker-compose-v2 git
sudo usermod -aG docker $USER && newgrp docker
```

### 4. Код и секреты

```bash
git clone <репозиторий loKEY> lokey && cd lokey/backend
cp .env.prod.example .env
chmod 600 .env
```

Заполнить `.env` (каждый `[PLACEHOLDER]`, иначе сервер не запустится):

```bash
LOKEY_DOMAIN=api.example.com
POSTGRES_USER=lokey
POSTGRES_DB=lokey
POSTGRES_PASSWORD=<случайная строка>
LOKEY_SECRET_KEY=<случайная строка 32+ символа>
```

Сгенерировать случайные строки: `python3 -c "import secrets; print(secrets.token_urlsafe(48))"`.
**`.env` никогда не коммитить и никому не пересылать.** Если секрет утёк — сменить его.

### 5. Запуск

```bash
docker compose -f docker-compose.yml -f docker-compose.prod.yml up -d --build
docker compose -f docker-compose.yml -f docker-compose.prod.yml logs -f caddy api   # Ctrl+C чтобы выйти
```

Миграции базы применяются сами при старте контейнера `api`. Через минуту Caddy получит сертификат.

> В той же сборке Caddy раздаёт и веб-версию (`../web`). Для iPhone это не мешает: API живёт на путях `/v1/*` и `/health/*`.

## Проверка перед тем, как отдать адрес

```bash
curl https://api.example.com/health          # {"status":"ok","contract":"1.3.0"}
curl https://api.example.com/health/ready    # {"status":"ready"}  (база доступна)
```

Полная проверка контракта (137 проверок; с любого компьютера с Python 3, из корня репозитория):

```bash
python3 -I Docs/backend-kit/contract_check.py --base-url https://api.example.com
```

Ожидаемо: **0 FAIL** (допустим 1 WARN — проба квоты 2 ГБ, бесплатный тариф 5 ГБ).

## Что прислать нам

1. Адрес: `https://api.example.com`.
2. Вывод `curl https://api.example.com/health`.
3. Итог `contract_check.py` (строку с PASS / FAIL).

Пароли, `.env` и ключи **не присылать** — приложению они не нужны.

## Обслуживание

- **Резервные копии** (обязательно): Compute Engine → Disks → Create snapshot schedule (ежедневно).
  В снимке диска будут и база (том `pgdata`), и файлы (том `blobs`).
- **Обновление кода:** `git pull && docker compose -f docker-compose.yml -f docker-compose.prod.yml up -d --build`.
- **Логи доступа выключены намеренно**: они записывали бы, кто с кем и когда общается. Не включайте их.
- Сервер рассчитан на **один процесс API**: ограничение частоты запросов хранится в памяти. Для нескольких копий нужен Redis.

## Известные ограничения (решаются отдельно)

- Сброс пароля по почте пока заглушка: нужен SMTP-провайдер.
- Покупки StoreKit сервер в проде не принимает без проверки Apple (`LOKEY_ALLOW_TEST_PURCHASES` выключен в prod).
- Ключ чата нельзя заменить (409): после переустановки приложения нужна процедура сброса.

Подробности по устройству сервера — в `README.md` этой папки.
