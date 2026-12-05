# Бюджеты считают полную стоимость без учёта кредита $300, чтобы алерты
# показывали реальный расход, а не ноль за счёт кредита.

locals {
  budget_projects = [
    "projects/${google_project.this["prod"].number}",
    "projects/${google_project.this["staging"].number}",
    "projects/${google_project.this["ops"].number}",
  ]
  thresholds = [0.5, 0.8, 1.0]

  start = split("-", var.first_period_start)
  end   = split("-", var.first_period_end)
}

resource "google_pubsub_topic" "budget" {
  project = google_project.this["ops"].project_id
  name    = "budget-alerts"

  depends_on = [google_project_service.ops]
}

resource "google_monitoring_notification_channel" "budget_email" {
  for_each = toset(var.budget_alert_emails)

  project      = google_project.this["ops"].project_id
  display_name = "Budget: ${each.value}"
  type         = "email"
  labels = {
    email_address = each.value
  }

  depends_on = [google_project_service.ops]
}

resource "google_billing_budget" "first_period" {
  provider        = google.billing
  billing_account = var.billing_account
  display_name    = "lokey-first-24-days"

  budget_filter {
    projects               = local.budget_projects
    credit_types_treatment = "EXCLUDE_ALL_CREDITS"

    custom_period {
      start_date {
        year  = tonumber(local.start[0])
        month = tonumber(local.start[1])
        day   = tonumber(local.start[2])
      }
      end_date {
        year  = tonumber(local.end[0])
        month = tonumber(local.end[1])
        day   = tonumber(local.end[2])
      }
    }
  }

  amount {
    specified_amount {
      currency_code = "USD"
      units         = tostring(var.first_period_budget_usd)
    }
  }

  dynamic "threshold_rules" {
    for_each = local.thresholds
    content {
      threshold_percent = threshold_rules.value
    }
  }

  all_updates_rule {
    pubsub_topic                     = google_pubsub_topic.budget.id
    monitoring_notification_channels = [for c in google_monitoring_notification_channel.budget_email : c.id]
  }

  depends_on = [google_project_service.ops]
}

resource "google_billing_budget" "monthly" {
  provider        = google.billing
  billing_account = var.billing_account
  display_name    = "lokey-monthly"

  budget_filter {
    projects               = local.budget_projects
    credit_types_treatment = "EXCLUDE_ALL_CREDITS"
    calendar_period        = "MONTH"
  }

  amount {
    specified_amount {
      currency_code = "USD"
      units         = tostring(var.monthly_budget_usd)
    }
  }

  dynamic "threshold_rules" {
    for_each = local.thresholds
    content {
      threshold_percent = threshold_rules.value
    }
  }

  all_updates_rule {
    pubsub_topic                     = google_pubsub_topic.budget.id
    monitoring_notification_channels = [for c in google_monitoring_notification_channel.budget_email : c.id]
  }

  depends_on = [google_project_service.ops]
}
