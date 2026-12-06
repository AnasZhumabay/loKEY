# Доступ команды. Деплой делает только CI (github-deployer).

locals {
  devops_roles = [
    "roles/editor",
    "roles/iap.tunnelResourceAccessor",
    "roles/compute.osAdminLogin",
    "roles/secretmanager.admin",
  ]
  viewer_roles = [
    "roles/viewer",
    "roles/logging.viewer",
  ]

  team_bindings = merge(
    { for pair in setproduct(var.devops_members, local.devops_roles) : "${pair[0]}|${pair[1]}" => { member = pair[0], role = pair[1] } },
    { for pair in setproduct(var.viewer_members, local.viewer_roles) : "${pair[0]}|${pair[1]}" => { member = pair[0], role = pair[1] } },
  )
}

resource "google_project_iam_member" "team" {
  for_each = local.team_bindings

  project = var.project_id
  role    = each.value.role
  member  = each.value.member
}

# DevOps входит на VM по IAP от своего имени, для этого нужен actAs на SA VM.
resource "google_service_account_iam_member" "devops_act_as_vm" {
  for_each = toset(var.devops_members)

  service_account_id = "projects/${var.project_id}/serviceAccounts/${module.vm.service_account_email}"
  role               = "roles/iam.serviceAccountUser"
  member             = each.value
}
