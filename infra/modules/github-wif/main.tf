# GitHub Actions получает короткоживущий токен через OIDC, без JSON-ключей.
# Пускаются только workflow из одного репозитория и только с ветки main.

resource "google_iam_workload_identity_pool" "github" {
  project                   = var.project_id
  workload_identity_pool_id = "github"
  display_name              = "GitHub Actions"
}

resource "google_iam_workload_identity_pool_provider" "github" {
  project                            = var.project_id
  workload_identity_pool_id          = google_iam_workload_identity_pool.github.workload_identity_pool_id
  workload_identity_pool_provider_id = "github-oidc"
  display_name                       = "GitHub OIDC"

  attribute_mapping = {
    "google.subject"       = "assertion.sub"
    "attribute.repository" = "assertion.repository"
    "attribute.ref"        = "assertion.ref"
  }

  attribute_condition = "assertion.repository == \"${var.github_repository}\" && assertion.ref == \"refs/heads/${var.github_branch}\""

  oidc {
    issuer_uri = "https://token.actions.githubusercontent.com"
  }
}

resource "google_service_account" "deployer" {
  project      = var.project_id
  account_id   = "github-deployer"
  display_name = "GitHub Actions deployer"
}

resource "google_service_account_iam_member" "wif" {
  service_account_id = google_service_account.deployer.name
  role               = "roles/iam.workloadIdentityUser"
  member             = "principalSet://iam.googleapis.com/${google_iam_workload_identity_pool.github.name}/attribute.repository/${var.github_repository}"
}

# IAP SSH на VM + OS Login.
resource "google_project_iam_member" "deployer" {
  for_each = toset(concat([
    "roles/iap.tunnelResourceAccessor",
    "roles/compute.osAdminLogin",
    "roles/compute.viewer",
    # gcloud и firebase-tools вызывают API от имени проекта.
    "roles/serviceusage.serviceUsageConsumer",
  ], var.extra_roles))

  project = var.project_id
  role    = each.value
  member  = google_service_account.deployer.member
}

# Для OS Login на VM, работающей от своего сервисного аккаунта.
resource "google_service_account_iam_member" "act_as_vm" {
  service_account_id = "projects/${var.project_id}/serviceAccounts/${var.vm_service_account_email}"
  role               = "roles/iam.serviceAccountUser"
  member             = google_service_account.deployer.member
}
