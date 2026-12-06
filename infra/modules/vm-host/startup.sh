#!/bin/bash
# Подготовка пустого хоста: Docker Engine + Compose plugin, Ops Agent, каталоги.
# Приложение здесь не ставится: его разворачивает deploy.yml.
# Скрипт идемпотентен и выполняется при каждой загрузке VM.
set -euo pipefail

if ! command -v docker >/dev/null 2>&1; then
  apt-get update
  apt-get install -y ca-certificates curl gnupg
  install -m 0755 -d /etc/apt/keyrings
  curl -fsSL https://download.docker.com/linux/debian/gpg -o /etc/apt/keyrings/docker.asc
  chmod a+r /etc/apt/keyrings/docker.asc
  . /etc/os-release
  echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/debian ${VERSION_CODENAME} stable" \
    > /etc/apt/sources.list.d/docker.list
  apt-get update
  apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
  systemctl enable --now docker
fi

if ! systemctl is-active --quiet google-cloud-ops-agent; then
  curl -fsSL https://dl.google.com/cloudagents/add-google-cloud-ops-agent-repo.sh -o /tmp/add-ops-agent.sh
  bash /tmp/add-ops-agent.sh --also-install
fi

# Docker пишет логи в journald, Ops Agent отправляет их в Cloud Logging.
if [ ! -f /etc/docker/daemon.json ]; then
  echo '{"log-driver":"journald"}' > /etc/docker/daemon.json
  systemctl restart docker
fi

# Чтобы docker pull из Artifact Registry работал от root без ключей.
REGION="$(curl -fsSH 'Metadata-Flavor: Google' \
  http://metadata.google.internal/computeMetadata/v1/instance/zone | awk -F/ '{print $NF}' | sed 's/-[a-z]$//')"
gcloud auth configure-docker "${REGION}-docker.pkg.dev,europe-west1-docker.pkg.dev" --quiet >/dev/null 2>&1 || true

install -d -m 0750 /opt/lokey
install -d -m 0750 /data/blobs
