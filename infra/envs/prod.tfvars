env        = "prod"
project_id = "lo-key-516005"
region     = "europe-west1"
zone       = "europe-west1-b"

domain        = "lo-key.org"
api_subdomain = "api"
web_host      = "app.lo-key.org"

vm = {
  name                    = "lokey-prod-1"
  machine_type            = "e2-medium"
  disk_type               = "pd-balanced"
  disk_size_gb            = 30
  deletion_protection     = true
  snapshot_retention_days = 7
}

enable_registry     = true
registry_project_id = "lo-key-516005"
extra_registry_readers = {
  staging_vm = "serviceAccount:lokey-vm@lo-key-staging-516005.iam.gserviceaccount.com"
}

enable_backups  = true
enable_firebase = true

github_repository   = "AnasZhumabay/loKEY"
enable_uptime_check = false # включить после первого деплоя API

devops_members = []
viewer_members = []
