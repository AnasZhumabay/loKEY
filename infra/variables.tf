# Всё, что зависит от аккаунта, задаётся здесь и в envs/<env>.tfvars.
# В коде модулей ID проектов не захардкожены.

variable "env" {
  description = "prod или staging."
  type        = string
  validation {
    condition     = contains(["prod", "staging"], var.env)
    error_message = "env должен быть prod или staging."
  }
}

variable "project_id" { type = string }

variable "region" { type = string }

variable "zone" { type = string }

variable "domain" {
  description = "Купленный домен без схемы, например lokey.kz. Пусто = DNS-зависимые ресурсы не создаются."
  type        = string
  default     = ""
}

variable "api_subdomain" {
  description = "api для prod, staging-api для staging."
  type        = string
}

variable "vm" {
  type = object({
    name                    = string
    machine_type            = string
    disk_type               = string
    disk_size_gb            = number
    deletion_protection     = bool
    snapshot_retention_days = number
  })
}

variable "enable_registry" {
  description = "Artifact Registry живёт только в prod."
  type        = bool
  default     = false
}

variable "registry_project_id" {
  description = "Проект с Artifact Registry, откуда VM тянет образы."
  type        = string
}

variable "extra_registry_readers" {
  description = "Доп. читатели реестра (staging-VM из другого проекта). Карта ключ => member."
  type        = map(string)
  default     = {}
}

variable "enable_backups" {
  type    = bool
  default = false
}

variable "enable_firebase" {
  type    = bool
  default = false
}

variable "web_host" {
  description = "Хост веб-клиента на Firebase Hosting: домен или app.<домен>. Пусто = без своего домена."
  type        = string
  default     = ""
}

variable "github_repository" {
  description = "owner/repo, ровно как в GitHub (регистр важен для OIDC)."
  type        = string
  default     = "AnasZhumabay/loKEY"
}

variable "alert_emails" {
  type    = list(string)
  default = []
}

variable "enable_uptime_check" {
  description = "Включить после первого деплоя API."
  type        = bool
  default     = false
}

variable "devops_members" {
  description = "Editor + IAP SSH. Формат user:email."
  type        = list(string)
  default     = []
}

variable "viewer_members" {
  description = "Viewer + Logs Viewer. Формат user:email."
  type        = list(string)
  default     = []
}
