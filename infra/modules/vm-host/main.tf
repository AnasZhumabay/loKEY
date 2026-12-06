resource "google_service_account" "vm" {
  project      = var.project_id
  account_id   = "lokey-vm"
  display_name = "lokey VM runtime"
}

resource "google_project_iam_member" "vm" {
  for_each = toset([
    "roles/logging.logWriter",
    "roles/monitoring.metricWriter",
  ])

  project = var.project_id
  role    = each.value
  member  = google_service_account.vm.member
}

resource "google_compute_address" "this" {
  project      = var.project_id
  name         = "${var.name}-ip"
  region       = var.region
  address_type = "EXTERNAL"
  network_tier = "PREMIUM"
}

resource "google_compute_instance" "this" {
  project      = var.project_id
  name         = var.name
  zone         = var.zone
  machine_type = var.machine_type
  tags         = [var.network_tag]
  labels       = { app = "lokey", env = var.env }

  deletion_protection       = var.deletion_protection
  allow_stopping_for_update = true

  boot_disk {
    auto_delete = false
    initialize_params {
      image  = var.image
      size   = var.disk_size_gb
      type   = var.disk_type
      labels = { app = "lokey", env = var.env }
    }
  }

  network_interface {
    subnetwork = var.subnetwork
    access_config {
      nat_ip       = google_compute_address.this.address
      network_tier = "PREMIUM"
    }
  }

  service_account {
    email  = google_service_account.vm.email
    scopes = ["cloud-platform"]
  }

  shielded_instance_config {
    enable_secure_boot          = true
    enable_vtpm                 = true
    enable_integrity_monitoring = true
  }

  metadata = {
    enable-oslogin = "TRUE"
    startup-script = file("${path.module}/startup.sh")
  }

  lifecycle {
    # Обновление образа Debian не должно пересоздавать VM с данными.
    ignore_changes = [boot_disk[0].initialize_params[0].image]
  }
}

resource "google_compute_resource_policy" "snapshots" {
  count   = var.snapshot_retention_days > 0 ? 1 : 0
  project = var.project_id
  name    = "${var.name}-daily"
  region  = var.region

  snapshot_schedule_policy {
    schedule {
      daily_schedule {
        days_in_cycle = 1
        start_time    = "02:00"
      }
    }
    retention_policy {
      max_retention_days    = var.snapshot_retention_days
      on_source_disk_delete = "KEEP_AUTO_SNAPSHOTS"
    }
    snapshot_properties {
      labels            = { app = "lokey", env = var.env }
      storage_locations = [var.region]
    }
  }
}

resource "google_compute_disk_resource_policy_attachment" "snapshots" {
  count   = var.snapshot_retention_days > 0 ? 1 : 0
  project = var.project_id
  name    = google_compute_resource_policy.snapshots[0].name
  disk    = google_compute_instance.this.name
  zone    = var.zone
}
