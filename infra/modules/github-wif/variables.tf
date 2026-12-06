variable "project_id" { type = string }
variable "github_repository" { type = string }
variable "vm_service_account_email" { type = string }

variable "github_branch" {
  type    = string
  default = "main"
}

variable "extra_roles" {
  type    = list(string)
  default = []
}
