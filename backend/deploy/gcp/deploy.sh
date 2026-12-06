#!/bin/bash
# Выкладка на VM. Запускается из CI через IAP SSH от root:
#   sudo bash /opt/lokey/deploy.sh <образ api> <домен>
# Секреты берутся из Secret Manager сервисным аккаунтом VM и пишутся в .env (0600), в CI их нет.
set -euo pipefail

API_IMAGE="${1:?usage: deploy.sh <api image> <domain>}"
LOKEY_DOMAIN="${2:?usage: deploy.sh <api image> <domain>}"
APP_DIR=/opt/lokey

cd "$APP_DIR"
PROJECT="$(curl -fsS -H 'Metadata-Flavor: Google' \
  http://metadata.google.internal/computeMetadata/v1/project/project-id)"

secret() {
  gcloud secrets versions access latest --secret "$1" --project "$PROJECT" --quiet
}

umask 077
{
  echo "API_IMAGE=${API_IMAGE}"
  echo "LOKEY_DOMAIN=${LOKEY_DOMAIN}"
  echo "POSTGRES_PASSWORD=$(secret postgres-password)"
  echo "LOKEY_SECRET_KEY=$(secret lokey-secret-key)"
} > .env.new
mv .env.new .env

# Контейнер api работает от uid 10001 (см. backend/Dockerfile).
install -d -m 0750 -o 10001 -g 10001 /data/blobs

# Docker берёт токен для Artifact Registry из метаданных VM.
gcloud auth configure-docker "${API_IMAGE%%/*}" --quiet >/dev/null 2>&1

docker compose pull --quiet
docker compose up -d --remove-orphans --wait --wait-timeout 300
docker compose ps
echo "${API_IMAGE}" >> "$APP_DIR/deployed-images.log"
docker image prune -f >/dev/null
