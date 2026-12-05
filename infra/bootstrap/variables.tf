variable "billing_account" {
  description = "ID биллинг-аккаунта, формат XXXXXX-XXXXXX-XXXXXX."
  type        = string
}

variable "org_id" {
  description = "ID организации, в которой создаются проекты."
  type        = string
}

variable "prod_project_name" {
  description = "Отображаемое имя prod-проекта (у импортированного проекта оставляем текущее)."
  type        = string
  default     = "lo-key"
}

variable "ops_project_id" {
  description = "Служебный проект: Terraform state, бюджеты, kill switch. Не lokey-prod."
  type        = string
  default     = "lo-key-ops-516005"
}

variable "prod_project_id" {
  type    = string
  default = "lo-key-516005"
}

variable "staging_project_id" {
  type    = string
  default = "lo-key-staging-516005"
}

variable "ops_region" {
  description = "Регион служебных ресурсов (бакет state, функция kill switch)."
  type        = string
  default     = "europe-west1"
}

variable "billing_admins" {
  description = "Дополнительные администраторы биллинга, формат user:email."
  type        = list(string)
  default     = []
}

variable "budget_alert_emails" {
  description = "Почты для алертов бюджета (кроме админов биллинга, которые получают их всегда)."
  type        = list(string)
  default     = []
}

variable "first_period_budget_usd" {
  type    = number
  default = 80
}

variable "first_period_start" {
  description = "Начало первого периода, YYYY-MM-DD."
  type        = string
  default     = "2026-12-05"
}

variable "first_period_end" {
  description = "Конец первого периода (24 дня), YYYY-MM-DD."
  type        = string
  default     = "2026-12-29"
}

variable "monthly_budget_usd" {
  type    = number
  default = 100
}

variable "staging_instance" {
  description = "VM, которую останавливает kill switch при 100% бюджета."
  type = object({
    name = string
    zone = string
  })
  default = {
    name = "lokey-staging-1"
    zone = "us-central1-a"
  }
}
