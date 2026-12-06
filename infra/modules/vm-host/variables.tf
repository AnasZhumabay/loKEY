variable "project_id" { type = string }
variable "env" { type = string }
variable "name" { type = string }
variable "region" { type = string }
variable "zone" { type = string }
variable "machine_type" { type = string }
variable "subnetwork" { type = string }
variable "network_tag" { type = string }

variable "image" {
  type    = string
  default = "debian-cloud/debian-12"
}

variable "disk_size_gb" {
  type    = number
  default = 30
}

variable "disk_type" {
  description = "pd-balanced для prod, pd-standard для Free Tier."
  type        = string
  default     = "pd-balanced"
}

variable "deletion_protection" {
  type    = bool
  default = true
}

variable "snapshot_retention_days" {
  description = "0 = без расписания снапшотов."
  type        = number
  default     = 7
}
