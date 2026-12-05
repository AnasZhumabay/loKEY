output "provider_name" {
  description = "GitHub Variable GCP_WIF_PROVIDER."
  value       = google_iam_workload_identity_pool_provider.github.name
}

output "deployer_email" {
  description = "GitHub Variable GCP_DEPLOYER_SA."
  value       = google_service_account.deployer.email
}

output "deployer_member" {
  value = google_service_account.deployer.member
}
