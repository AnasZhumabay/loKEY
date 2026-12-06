variable "project_id" { type = string }
variable "region" { type = string }
variable "bucket_name" { type = string }

variable "object_admins" {
  description = "Карта ключ => member. Ключи статичные, чтобы for_each знал их на этапе plan."
  type        = map(string)
  default     = {}
}

variable "retention_days" {
  type    = number
  default = 7
}

variable "lifecycle_days" {
  type    = number
  default = 30
}
