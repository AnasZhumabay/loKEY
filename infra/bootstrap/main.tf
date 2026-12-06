# Слой bootstrap: всё, что живёт на уровне биллинг-аккаунта и не принадлежит
# одному окружению. Применяется владельцем биллинга один раз.

locals {
  projects = {
    ops     = { id = var.ops_project_id, name = "lo-key-ops" }
    prod    = { id = var.prod_project_id, name = var.prod_project_name }
    staging = { id = var.staging_project_id, name = "lo-key-staging" }
  }
}

# Prod-проект уже создан в консоли: Terraform берёт его под управление, а не создаёт.
import {
  to = google_project.this["prod"]
  id = var.prod_project_id
}

resource "google_project" "this" {
  for_each = local.projects

  project_id      = each.value.id
  name            = each.value.name
  org_id          = var.org_id
  billing_account = var.billing_account
  labels = {
    app = "lokey"
    env = each.key
  }

  # Сеть default создаётся Google с правилами SSH/RDP из интернета.
  # Окружения используют свою VPC, а default удаляется.
  auto_create_network = false
  deletion_policy     = "PREVENT"

  lifecycle {
    # Флаг действует только при создании; у импортированного проекта его не меняем.
    ignore_changes = [auto_create_network]
  }
}

resource "google_project_service" "ops" {
  for_each = toset([
    "billingbudgets.googleapis.com",
    "cloudbilling.googleapis.com",
    "storage.googleapis.com",
    "pubsub.googleapis.com",
    "cloudfunctions.googleapis.com",
    "cloudbuild.googleapis.com",
    "run.googleapis.com",
    "eventarc.googleapis.com",
    "artifactregistry.googleapis.com",
    "monitoring.googleapis.com",
    "iam.googleapis.com",
    "serviceusage.googleapis.com",
    "cloudresourcemanager.googleapis.com",
  ])

  project            = google_project.this["ops"].project_id
  service            = each.value
  disable_on_destroy = false
}

# Бакет для Terraform state обоих окружений и самого bootstrap.
resource "google_storage_bucket" "tfstate" {
  project                     = google_project.this["ops"].project_id
  name                        = "${var.ops_project_id}-tfstate"
  location                    = upper(var.ops_region)
  storage_class               = "STANDARD"
  uniform_bucket_level_access = true
  public_access_prevention    = "enforced"
  force_destroy               = false

  versioning {
    enabled = true
  }

  lifecycle_rule {
    condition {
      num_newer_versions = 20
      with_state         = "ARCHIVED"
    }
    action {
      type = "Delete"
    }
  }

  depends_on = [google_project_service.ops]
}

resource "google_billing_account_iam_member" "admins" {
  for_each = toset(var.billing_admins)

  billing_account_id = var.billing_account
  role               = "roles/billing.admin"
  member             = each.value
}
