# При 100% любого из бюджетов функция останавливает staging-VM.
# Prod не трогается: его остановка = простой для пользователей.

resource "google_service_account" "killswitch" {
  project      = google_project.this["ops"].project_id
  account_id   = "budget-killswitch"
  display_name = "Stops staging VM when budget is exhausted"
}

# Только остановка инстансов в staging, без прав на prod.
resource "google_project_iam_member" "killswitch_staging" {
  project = google_project.this["staging"].project_id
  role    = "roles/compute.instanceAdmin.v1"
  member  = google_service_account.killswitch.member
}

# В организации включена политика iam.automaticIamGrantsForDefaultServiceAccounts,
# поэтому сборка функции идёт от своего аккаунта, а не от default compute SA.
resource "google_service_account" "functions_build" {
  project      = google_project.this["ops"].project_id
  account_id   = "functions-build"
  display_name = "Builds Cloud Functions"
}

resource "google_project_iam_member" "functions_build" {
  for_each = toset([
    "roles/cloudbuild.builds.builder",
    "roles/logging.logWriter",
    "roles/artifactregistry.writer",
    "roles/storage.objectViewer",
  ])

  project = google_project.this["ops"].project_id
  role    = each.value
  member  = google_service_account.functions_build.member
}

# Аккаунт триггера должен принимать события Eventarc и использовать API проекта.
resource "google_project_iam_member" "killswitch_ops" {
  for_each = toset([
    "roles/eventarc.eventReceiver",
    "roles/serviceusage.serviceUsageConsumer",
  ])

  project = google_project.this["ops"].project_id
  role    = each.value
  member  = google_service_account.killswitch.member
}

data "archive_file" "killswitch" {
  type        = "zip"
  source_dir  = "${path.module}/functions/stop-staging"
  output_path = "${path.module}/.build/stop-staging.zip"
}

resource "google_storage_bucket" "functions" {
  project                     = google_project.this["ops"].project_id
  name                        = "${var.ops_project_id}-functions"
  location                    = upper(var.ops_region)
  uniform_bucket_level_access = true
  public_access_prevention    = "enforced"

  depends_on = [google_project_service.ops]
}

resource "google_storage_bucket_object" "killswitch" {
  bucket = google_storage_bucket.functions.name
  name   = "stop-staging-${data.archive_file.killswitch.output_md5}.zip"
  source = data.archive_file.killswitch.output_path
}

resource "google_cloudfunctions2_function" "killswitch" {
  # Eventarc проверяет quota-проект вызывающего: без него пользовательские
  # учётные данные получают 403 serviceusage.services.use.
  provider = google.billing

  project  = google_project.this["ops"].project_id
  name     = "stop-staging-on-budget"
  location = var.ops_region

  build_config {
    runtime         = "python312"
    entry_point     = "stop_staging"
    service_account = google_service_account.functions_build.id
    source {
      storage_source {
        bucket = google_storage_bucket.functions.name
        object = google_storage_bucket_object.killswitch.name
      }
    }
  }

  service_config {
    max_instance_count    = 1
    available_memory      = "256M"
    timeout_seconds       = 60
    service_account_email = google_service_account.killswitch.email
    environment_variables = {
      TARGET_PROJECT  = google_project.this["staging"].project_id
      TARGET_ZONE     = var.staging_instance.zone
      TARGET_INSTANCE = var.staging_instance.name
    }
  }

  event_trigger {
    trigger_region        = var.ops_region
    event_type            = "google.cloud.pubsub.topic.v1.messagePublished"
    pubsub_topic          = google_pubsub_topic.budget.id
    retry_policy          = "RETRY_POLICY_DO_NOT_RETRY"
    service_account_email = google_service_account.killswitch.email
  }

  depends_on = [
    google_project_iam_member.functions_build,
    google_project_iam_member.killswitch_ops,
  ]
}

# Eventarc вызывает функцию от имени этого же аккаунта.
resource "google_cloud_run_service_iam_member" "killswitch_invoker" {
  provider = google.billing
  project  = google_project.this["ops"].project_id
  location = var.ops_region
  service  = google_cloudfunctions2_function.killswitch.name
  role     = "roles/run.invoker"
  member   = google_service_account.killswitch.member
}
