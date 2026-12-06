variable "project_id" { type = string }
variable "accessor_member" { type = string }
variable "secret_ids" {
  type    = list(string)
  default = ["postgres-password", "lokey-secret-key"]
}
