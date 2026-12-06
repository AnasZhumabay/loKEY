output "network" { value = google_compute_network.this.self_link }
output "subnetwork" { value = google_compute_subnetwork.this.self_link }
output "tag" { value = "lokey-web" }
