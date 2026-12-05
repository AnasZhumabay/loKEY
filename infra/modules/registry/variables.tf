variable "project_id" { type = string }
variable "region" { type = string }

variable "readers" {
  description = "Карта ключ => member."
  type        = map(string)
  default     = {}
}

variable "writers" {
  description = "Карта ключ => member."
  type        = map(string)
  default     = {}
}
