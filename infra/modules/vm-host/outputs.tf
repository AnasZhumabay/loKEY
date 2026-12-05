output "external_ip" { value = google_compute_address.this.address }
output "instance_name" { value = google_compute_instance.this.name }
output "service_account_email" { value = google_service_account.vm.email }
output "service_account_member" { value = google_service_account.vm.member }
