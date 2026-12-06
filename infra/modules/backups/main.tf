# Бакет бэкапов: db/ (pg_dump -Fc) и blobs/ (rsync).
# Retention policy 7 дней не даёт удалить объект даже скомпрометированной VM.
# GCS не разрешает versioning вместе с retention policy, поэтому вместо
# версионирования работает soft delete (7 дней) + retention.

resource "google_storage_bucket" "this" {
  project                     = var.project_id
  name                        = var.bucket_name
  location                    = upper(var.region)
  storage_class               = "STANDARD"
  uniform_bucket_level_access = true
  public_access_prevention    = "enforced"
  force_destroy               = false

  retention_policy {
    retention_period = var.retention_days * 86400
    is_locked        = false
  }

  soft_delete_policy {
    retention_duration_seconds = 7 * 86400
  }

  lifecycle_rule {
    condition {
      age = var.lifecycle_days
    }
    action {
      type = "Delete"
    }
  }

  labels = { app = "lokey" }
}

resource "google_storage_bucket_iam_member" "writers" {
  for_each = var.object_admins

  bucket = google_storage_bucket.this.name
  role   = "roles/storage.objectAdmin"
  member = each.value
}
