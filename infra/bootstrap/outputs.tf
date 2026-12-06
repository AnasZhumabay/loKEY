output "project_ids" {
  value = { for k, p in google_project.this : k => p.project_id }
}

output "project_numbers" {
  value = { for k, p in google_project.this : k => p.number }
}

output "tfstate_bucket" {
  description = "Вписать в envs/*.backend.hcl и bootstrap/backend.hcl."
  value       = google_storage_bucket.tfstate.name
}
