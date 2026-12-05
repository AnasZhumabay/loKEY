# Своя VPC вместо default: в default Google открывает SSH и RDP всему интернету.

resource "google_compute_network" "this" {
  project                 = var.project_id
  name                    = "lokey-vpc"
  auto_create_subnetworks = false
}

resource "google_compute_subnetwork" "this" {
  project                  = var.project_id
  name                     = "lokey-${var.region}"
  region                   = var.region
  network                  = google_compute_network.this.id
  ip_cidr_range            = var.cidr
  private_ip_google_access = true
}

resource "google_compute_firewall" "web" {
  project     = var.project_id
  name        = "lokey-allow-web"
  network     = google_compute_network.this.name
  direction   = "INGRESS"
  target_tags = ["lokey-web"]

  source_ranges = ["0.0.0.0/0"]
  allow {
    protocol = "tcp"
    ports    = ["80", "443"]
  }
}

# SSH только через Identity-Aware Proxy.
resource "google_compute_firewall" "iap_ssh" {
  project     = var.project_id
  name        = "lokey-allow-iap-ssh"
  network     = google_compute_network.this.name
  direction   = "INGRESS"
  target_tags = ["lokey-web"]

  source_ranges = ["35.235.240.0/20"]
  allow {
    protocol = "tcp"
    ports    = ["22"]
  }
}
