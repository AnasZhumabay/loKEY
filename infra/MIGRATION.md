# Переезд в другой аккаунт или биллинг

Если меняется только плательщик, переезжать не нужно: проекты перепривязываются к другому биллинг-аккаунту в Billing → Account management, без простоя. Тогда достаточно поменять `billing_account` в `bootstrap/terraform.tfvars` и сделать `terraform apply` в bootstrap.

Полный переезд в другой Google-аккаунт занимает 1–2 часа. Сначала отрепетировать на staging.

## Порядок

1. За сутки снизить TTL DNS-записей `api.` и `staging-api.` до 300 с.
2. В новом аккаунте выбрать новые ID проектов и вписать их и новый `billing_account` в `bootstrap/terraform.tfvars`, `envs/*.tfvars`, `envs/*.backend.hcl`, `bootstrap/backend.hcl`.
3. Пройти `README.md` с шага 1: bootstrap, staging, prod. State нового аккаунта будет в его собственном бакете `<ops>-tfstate`.
4. Скопировать значения секретов из старого Secret Manager в новый (те же значения, иначе сессии пользователей сбросятся):

```powershell
gcloud secrets versions access latest --secret lokey-secret-key --project <старый> | gcloud secrets versions add lokey-secret-key --data-file=- --project <новый>
```

   То же для `postgres-password`.
5. Вписать новые ID проектов, WIF-провайдеры и сервисные аккаунты (`terraform output github_variables`) в `.github/workflows/api.yml`, `.github/workflows/web.yml` и `web/.firebaserc`.
6. Остановить API на старой VM, сделать финальный `pg_dump -Fc` и перенести блобы: `gcloud storage rsync -r gs://<старый>-backups gs://<новый>-backups`.
7. Запустить workflow `api` (Run workflow): он соберёт образ в новый реестр и поднимет стек на новых VM. Восстановить дамп в контейнер `db` (`pg_restore`) и блобы в `/data/blobs`, проверить `/health/ready`.
8. Переключить A-записи `api.` и `staging-api.` на новые IP (`terraform output dns_records`), перепривязать домен в Firebase Hosting.
9. Неделю держать старые проекты остановленными, потом снять `deletion_protection` и `deletion_policy` и выполнить `terraform destroy` в старом state.
