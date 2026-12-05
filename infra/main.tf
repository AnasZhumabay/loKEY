# Одна конфигурация на оба окружения. Окружение выбирается парой файлов:
#   envs/<env>.backend.hcl  (где лежит state)
#   envs/<env>.tfvars       (что создавать)

locals {
  api_host = var.domain == "" ? "" : "${var.api_subdomain}.${var.domain}"

  services = concat(
    [
      "compute.googleapis.com",
      "iam.googleapis.com",
      "iamcredentials.googleapis.com",
      "sts.googleapis.com",
      "iap.googleapis.com",
      "oslogin.googleapis.com",
      "secretmanager.googleapis.com",
      "storage.googleapis.com",
      "logging.googleapis.com",
      "monitoring.googleapis.com",
      "cloudresourcemanager.googleapis.com",
      "serviceusage.googleapis.com",
    ],
    var.enable_registry ? ["artifactregistry.googleapis.com"] : [],
    var.enable_firebase ? [
      "firebase.googleapis.com",
      "firebasehosting.googleapis.com",
      "fcm.googleapis.com",
    ] : [],
  )
}

resource "google_project_service" "this" {
  for_each = toset(local.services)

  project            = var.project_id
  service            = each.value
  disable_on_destroy = false
}

module "network" {
  source = "./modules/network"

  project_id = var.project_id
  region     = var.region

  depends_on = [google_project_service.this]
}

module "vm" {
  source = "./modules/vm-host"

  project_id              = var.project_id
  env                     = var.env
  name                    = var.vm.name
  region                  = var.region
  zone                    = var.zone
  machine_type            = var.vm.machine_type
  disk_type               = var.vm.disk_type
  disk_size_gb            = var.vm.disk_size_gb
  deletion_protection     = var.vm.deletion_protection
  snapshot_retention_days = var.vm.snapshot_retention_days
  subnetwork              = module.network.subnetwork
  network_tag             = module.network.tag

  depends_on = [google_project_service.this]
}

module "secrets" {
  source = "./modules/secrets"

  project_id      = var.project_id
  accessor_member = module.vm.service_account_member

  depends_on = [google_project_service.this]
}

module "backups" {
  source = "./modules/backups"
  count  = var.enable_backups ? 1 : 0

  project_id    = var.project_id
  region        = var.region
  bucket_name   = "${var.project_id}-backups"
  object_admins = { vm = module.vm.service_account_member }

  depends_on = [google_project_service.this]
}

module "github" {
  source = "./modules/github-wif"

  project_id               = var.project_id
  github_repository        = var.github_repository
  vm_service_account_email = module.vm.service_account_email
  extra_roles              = var.enable_firebase ? ["roles/firebasehosting.admin"] : []

  depends_on = [google_project_service.this]
}

module "registry" {
  source = "./modules/registry"
  count  = var.enable_registry ? 1 : 0

  project_id = var.project_id
  region     = var.region
  readers    = merge({ vm = module.vm.service_account_member }, var.extra_registry_readers)
  writers    = { ci = module.github.deployer_member }

  depends_on = [google_project_service.this]
}

# Staging-VM читает образы из реестра prod. Доступ ей выдаёт prod-конфигурация
# через extra_registry_readers (см. envs/prod.tfvars).

module "monitoring" {
  source = "./modules/monitoring"

  project_id          = var.project_id
  env                 = var.env
  alert_emails        = var.alert_emails
  uptime_host         = local.api_host
  enable_uptime_check = var.enable_uptime_check

  depends_on = [google_project_service.this]
}
