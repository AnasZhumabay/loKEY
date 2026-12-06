variable "project_id" { type = string }
variable "env" { type = string }

variable "alert_emails" {
  type    = list(string)
  default = []
}

variable "uptime_host" {
  description = "Например api.example.com. Пусто = без uptime-проверки."
  type        = string
  default     = ""
}

variable "enable_uptime_check" {
  type    = bool
  default = false
}
