env        = "staging"
project_id = "lo-key-staging-516005"
region     = "us-central1" # Free Tier e2-micro только в us-central1/us-east1/us-west1
zone       = "us-central1-a"

domain        = "lo-key.org"
api_subdomain = "staging-api"

vm = {
  name                    = "lokey-staging-1"
  machine_type            = "e2-micro"
  disk_type               = "pd-standard" # Free Tier: 30 GB Standard PD
  disk_size_gb            = 30
  deletion_protection     = false
  snapshot_retention_days = 0
}

enable_registry     = false
registry_project_id = "lo-key-516005"

enable_backups  = false
enable_firebase = false

github_repository   = "AnasZhumabay/loKEY"
enable_uptime_check = false

devops_members = []
viewer_members = []
