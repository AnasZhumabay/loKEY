# loKEY — целевая инфраструктура в Google Cloud

Состояние на 06.12.2026. Здесь описано, что должно существовать и где это описано в Terraform. Почему выбрано именно так, расписано в плане команды: https://claude.ai/artifact/VPJLNZTRboXm1E7miWwqCD

Вся инфраструктура создаётся из `infra/` командой `terraform apply`. Руками в консоли ничего не создаётся: так её можно поднять в другом аккаунте за час-два (см. `MIGRATION.md`).

## Общая схема

```
                          Биллинг-аккаунт (кредит $300)
                                     │
          ┌──────────────────────────┼───────────────────────────┐
          │                          │                           │
   lo-key-ops-516005                  lo-key-516005 (europe-west1)    lo-key-staging-516005 (us-central1)
   ├─ бакет tfstate           ├─ VPC lokey-vpc             ├─ VPC lokey-vpc
   ├─ бюджеты $80 / $100      ├─ VM lokey-prod-1           ├─ VM lokey-staging-1
   └─ функция kill switch ────┼──────── останавливает ────►│   (e2-micro, Free Tier)
                              │   (e2-medium, static IP)   ├─ Secret Manager
                              ├─ Artifact Registry ◄───────┤   (читает образы из prod)
                              ├─ Secret Manager            └─ WIF для GitHub Actions
                              ├─ бакет lo-key-516005-backups
                              ├─ снапшоты диска, 7 дней
                              ├─ Monitoring + алерты
                              ├─ WIF для GitHub Actions
                              └─ Firebase (Hosting, FCM)

DNS у регистратора:
  app.lo-key.org  → Firebase Hosting
  api.lo-key.org            → A-запись, IP lokey-prod-1
  staging-api.lo-key.org    → A-запись, IP lokey-staging-1
```

Клиенты (iOS, веб, Android) ходят в API по HTTPS. На VM работает Docker Compose: `caddy` (HTTPS, Let's Encrypt) → `api` (FastAPI, :8080) → `db` (PostgreSQL 16), блобы на томе `/data/blobs`. Сами контейнеры ставит CI (`api.yml`, см. раздел CI/CD), Terraform готовит только пустой хост с Docker и Ops Agent.

## Проекты

| Проект | Зачем | Слой Terraform |
| --- | --- | --- |
| `lo-key-ops-516005` | Terraform state, бюджеты, функция остановки staging | `infra/bootstrap` |
| `lo-key-516005` | Боевое API, реестр образов, бэкапы, Firebase | `infra/` + `envs/prod.*` |
| `lo-key-staging-516005` | Тестовый стенд на Free Tier | `infra/` + `envs/staging.*` |

Prod-проект `lo-key-516005` уже был создан в консоли, Terraform берёт его под управление через `import`. Остальные два создаются в организации владельца биллинга. Отдельный ops-проект нужен, чтобы state и бюджеты не жили внутри проекта, который они описывают. Проекты сами по себе бесплатны.

В организации действуют политики secure-by-default: запрет JSON-ключей сервисных аккаунтов, uniform bucket access, без автоматических прав для default-аккаунтов. Конфигурация с ними совместима.

DNS домена `lo-key.org` в Cloudflare. Записи `api`, `staging-api` и `app` ставятся в режиме DNS only (серое облако): Caddy и Firebase сами выпускают сертификаты Let's Encrypt.

## Ресурсы prod (`lo-key-516005`, europe-west1)

| Ресурс | Имя | Параметры | Модуль |
| --- | --- | --- | --- |
| Сеть | `lokey-vpc`, подсеть `lokey-europe-west1` | 10.10.0.0/24, без сети default | `network` |
| Firewall | `lokey-allow-web`, `lokey-allow-iap-ssh` | вход только 80/443; SSH только из IAP 35.235.240.0/20 | `network` |
| VM | `lokey-prod-1` | e2-medium, Debian 12, Balanced PD 30 GiB, Shielded VM, OS Login, защита от удаления | `vm-host` |
| IP | `lokey-prod-1-ip` | статический внешний IPv4, Premium tier | `vm-host` |
| Снапшоты | `lokey-prod-1-daily` | ежедневно в 02:00 UTC, хранить 7 дней | `vm-host` |
| Сервисный аккаунт VM | `lokey-vm@` | logging/monitoring writer, secretAccessor на свои секреты, objectAdmin на бакет бэкапов, reader реестра | `vm-host` и др. |
| Реестр | `europe-west1-docker.pkg.dev/lo-key-516005/lokey` | образы `api:sha-<commit>`, хранить последние 15, остальные удалять через 30 дней | `registry` |
| Секреты | `postgres-password`, `lokey-secret-key` | только контейнеры, значения кладёт `scripts/init-secrets.ps1` | `secrets` |
| Бэкапы | бакет `lo-key-516005-backups` | `db/` и `blobs/`; удаление через 30 дней, retention 7 дней, soft delete 7 дней, публичный доступ запрещён | `backups` |
| Мониторинг | алерты | диск > 80%, память > 90% 10 мин; uptime `https://api.lo-key.org/health/ready` раз в 5 мин, алерт после 2 провалов (включается после первого деплоя) | `monitoring` |
| CI-доступ | пул `github`, провайдер `github-oidc`, SA `github-deployer@` | только `AnasZhumabay/loKEY`, ветка `main`; IAP SSH, OS Login, запись в реестр, Firebase Hosting | `github-wif` |
| Firebase | сайт Hosting по умолчанию, свой домен, FCM | веб-клиент и тихие push | `firebase.tf` |

## Ресурсы staging (`lo-key-staging-516005`, us-central1)

Та же конфигурация с другими значениями в `envs/staging.tfvars`:

| Отличие от prod | Значение |
| --- | --- |
| VM | `lokey-staging-1`, e2-micro, Standard PD 30 GiB (Free Tier), без защиты от удаления |
| Снапшоты, бэкапы, реестр, Firebase | нет |
| Образы | из реестра prod (prod выдаёт `lokey-vm@lo-key-staging-516005` роль reader) |
| Секреты, WIF, алерты | свои, отдельно от prod |

## Деньги

| Что | Как устроено |
| --- | --- |
| Бюджет первого периода | `lokey-first-24-days`: $80 с 05.12 по 29.12.2026 |
| Месячный бюджет | `lokey-monthly`: $100 в календарный месяц |
| Алерты | 50%, 80%, 100%, на почту админам биллинга и в `budget_alert_emails` |
| Учёт кредита | бюджеты считают стоимость без кредита $300, чтобы видеть реальный расход |
| Предохранитель | при 100% любого бюджета функция `stop-staging-on-budget` останавливает `lokey-staging-1`; prod не трогается |
| Ориентир | ~$45 в месяц, ~$36 за первые 24 дня (prod VM $26.90, диск $3, два IP по $3.65, трафик ~$6) |

## Доступ людей

| Кто | Роли |
| --- | --- |
| Владелец биллинга | Owner на проектах, Billing Admin |
| Второй участник | Billing Admin (`billing_admins` в bootstrap) |
| DevOps | Editor, IAP SSH, OS Admin Login, Secret Manager Admin |
| Остальные | Viewer, Logs Viewer |
| CI | только `github-deployer@`, вход через Workload Identity Federation, без JSON-ключей |

## Terraform: структура

```
infra/
├─ ARCHITECTURE.md        этот файл
├─ README.md              порядок запуска
├─ MIGRATION.md           переезд в другой аккаунт
├─ bootstrap/             слой уровня биллинга, применяется один раз
│  ├─ main.tf             проекты, бакет state, админы биллинга
│  ├─ budget.tf           два бюджета + Pub/Sub
│  ├─ killswitch.tf       Cloud Function, останавливающая staging
│  └─ functions/stop-staging/
├─ versions.tf, variables.tf, main.tf, iam.tf, firebase.tf, outputs.tf
│                         одна конфигурация на оба окружения
├─ envs/
│  ├─ prod.tfvars, prod.backend.hcl
│  └─ staging.tfvars, staging.backend.hcl
├─ modules/
│  ├─ network/  vm-host/  secrets/  backups/
│  └─ registry/  monitoring/  github-wif/
└─ scripts/init-secrets.ps1
```

Всё, что зависит от аккаунта, задаётся переменными: `project_id`, `billing_account`, `region`, `domain`. State лежит в `gs://lo-key-ops-516005-tfstate` (префиксы `bootstrap`, `env/prod`, `env/staging`), с версионированием.

## Что Terraform сознательно не делает

| Что | Где это будет |
| --- | --- |
| Значения секретов | `scripts/init-secrets.ps1`, чтобы они не попали в state |
| DNS-записи | у регистратора по output `dns_records` и `firebase_dns_records` |
| Контейнеры приложения | CI: `api.yml`, файлы стека в `backend/deploy/gcp/` |
| Ночной `pg_dump` в бакет бэкапов | ещё не сделан, пока только снапшоты диска |
| Лог-алерты на 5xx и ошибку бэкапа | после первого деплоя, когда известен формат логов |
| Защита ветки, Dependabot, CodeQL | настройки GitHub, отдельно |

## CI/CD (GitHub Actions)

| Workflow | Когда | Что делает |
| --- | --- | --- |
| `backend-ci.yml` | PR с изменениями в `backend/` | ruff, pytest на PostgreSQL 16 |
| `api.yml` | push в `main` с изменениями в `backend/`, или вручную | тесты → образ `api:sha-<commit>` в реестр → staging → prod; ручной запуск с `tag` = откат |
| `_deploy-vm.yml` | вызывается из `api.yml` | IAP SSH на VM (повтор, если OS Login не пустил: код 255), копирует `backend/deploy/gcp/`, `deploy.sh` пишет `.env` из Secret Manager и делает `docker compose up --wait`, затем проверка `/health/ready` |
| `web.yml` | PR и push в `main` с изменениями в `web/` | тесты и сборка; из `main` выкладка на Firebase Hosting |

Вход в GCP только через Workload Identity Federation (`github-deployer@` в каждом проекте), ключей нет. Prod ждёт подтверждения, если у GitHub-окружения `production` включены Required reviewers.

На VM в `/opt/lokey`: `compose.yml` (db, api, caddy), `Caddyfile` (только API), `deploy.sh`, `.env` (0600, из Secret Manager), `deployed-images.log`. Файлы пользователей в `/data/blobs` на диске VM, база в томе `lokey_pgdata`; оба попадают в ежедневные снапшоты.
