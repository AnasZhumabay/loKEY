# infra: как поднять инфраструктуру

Что создаётся и зачем, описано в `ARCHITECTURE.md`. Здесь только порядок команд. Всё выполняется в PowerShell из папки `infra/`.

## 0. Что нужно заранее

- Terraform 1.6 или новее (`terraform version`).
- Google Cloud CLI: `winget install Google.CloudSDK`, затем новый терминал.
- Вход от имени владельца биллинга (делает он сам):

```powershell
gcloud auth login
gcloud auth application-default login
gcloud billing accounts list
```

- Решить ID проектов. Они глобально уникальны; если `lo-key-516005` занят, взять, например, `lokey-prod-2612` и поправить его везде: `bootstrap/terraform.tfvars`, `envs/*.tfvars`, `extra_registry_readers` в `envs/prod.tfvars`, `envs/*.backend.hcl`.

## 1. Bootstrap: проекты, state, бюджеты

```powershell
cd bootstrap
Copy-Item terraform.tfvars.example terraform.tfvars   # вписать billing_account и почты
terraform init
terraform plan -out tfplan
terraform apply tfplan
```

## 2. Перенести state bootstrap в бакет

```powershell
Copy-Item backend.hcl.example backend.hcl
```

Раскомментировать `backend "gcs" {}` в `bootstrap/versions.tf`, затем:

```powershell
terraform init -migrate-state -backend-config="backend.hcl"
cd ..
```

## 3. Staging (первым, чтобы его сервисный аккаунт существовал до prod)

```powershell
terraform init -reconfigure -backend-config="envs/staging.backend.hcl"
terraform plan -var-file="envs/staging.tfvars" -out tfplan
terraform apply tfplan
```

## 4. Prod

```powershell
terraform init -reconfigure -backend-config="envs/prod.backend.hcl"
terraform plan -var-file="envs/prod.tfvars" -out tfplan
terraform apply tfplan
```

Если `google_firebase_project` падает с ошибкой про условия использования, один раз открыть https://console.firebase.google.com, добавить Firebase к существующему проекту `lo-key-516005` и повторить apply: Terraform подхватит его.

## 5. Секреты

```powershell
./scripts/init-secrets.ps1 -ProjectId lo-key-staging-516005
./scripts/init-secrets.ps1 -ProjectId lo-key-516005
```

## 6. DNS и GitHub

```powershell
terraform output dns_records
terraform output firebase_dns_records
terraform output github_variables
```

- A-записи `api.` и `staging-api.` создать у регистратора, TTL 300.
- Записи Firebase добавить туда же, подтверждение домена займёт до суток.
- Значения из `github_variables` прописаны в `.github/workflows/api.yml` и `web.yml`. Если ID проектов другие, поменять их там.

## Проверка

```powershell
gcloud compute ssh lokey-prod-1 --zone europe-west1-b --tunnel-through-iap --project lo-key-516005 --command "docker version && systemctl is-active google-cloud-ops-agent"
```

Повторный `terraform plan` для каждого окружения должен показывать `No changes`.

## Переключение между окружениями

Конфигурация одна, state разный. Перед работой с другим окружением всегда:

```powershell
terraform init -reconfigure -backend-config="envs/<env>.backend.hcl"
```
