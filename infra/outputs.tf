output "vm_external_ip" {
  value = module.vm.external_ip
}

output "dns_records" {
  description = "Записи, которые нужно создать у регистратора."
  value = local.api_host == "" ? {} : {
    (local.api_host) = { type = "A", value = module.vm.external_ip, ttl = 300 }
  }
}

output "firebase_dns_records" {
  description = "Записи для подтверждения своего домена в Firebase Hosting."
  value       = try(google_firebase_hosting_custom_domain.web[0].required_dns_updates, null)
}

output "registry_url" {
  value = try(module.registry[0].url, "${var.region}-docker.pkg.dev/${var.registry_project_id}/lokey")
}

output "backups_bucket" {
  value = try(module.backups[0].bucket, null)
}

output "github_variables" {
  description = "Значения для .github/workflows/api.yml и web.yml: проект, WIF-провайдер, сервисный аккаунт."
  value = {
    GCP_PROJECT_ID   = var.project_id
    GCP_ZONE         = var.zone
    GCP_VM_NAME      = module.vm.instance_name
    GCP_WIF_PROVIDER = module.github.provider_name
    GCP_DEPLOYER_SA  = module.github.deployer_email
  }
}
