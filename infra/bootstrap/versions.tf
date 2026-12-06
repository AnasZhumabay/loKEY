terraform {
  required_version = ">= 1.6"

  required_providers {
    google = {
      source  = "hashicorp/google"
      version = "~> 6.0"
    }
    archive = {
      source  = "hashicorp/archive"
      version = "~> 2.4"
    }
  }

  # Первый apply идёт с локальным state. После него state переносится
  # в бакет, который создаёт этот же слой: см. infra/README.md, шаг 3.
  backend "gcs" {}
}

provider "google" {}

# Billing Budgets API требует quota-проект при работе от пользователя.
# Отдельный алиас, потому что при создании проектов lokey-ops ещё не существует.
provider "google" {
  alias                 = "billing"
  billing_project       = var.ops_project_id
  user_project_override = true
}
