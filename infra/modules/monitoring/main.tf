locals {
  channels = [for c in google_monitoring_notification_channel.email : c.id]
  uptime   = var.enable_uptime_check && var.uptime_host != ""
}

resource "google_monitoring_notification_channel" "email" {
  for_each = toset(var.alert_emails)

  project      = var.project_id
  display_name = "lokey ${var.env}: ${each.value}"
  type         = "email"
  labels = {
    email_address = each.value
  }
}

# Включается после первого деплоя API, иначе алерт будет срабатывать сразу.
resource "google_monitoring_uptime_check_config" "api" {
  count = local.uptime ? 1 : 0

  project      = var.project_id
  display_name = "lokey-${var.env}-api-ready"
  timeout      = "10s"
  period       = "300s"

  http_check {
    path         = "/health/ready"
    port         = 443
    use_ssl      = true
    validate_ssl = true
  }

  monitored_resource {
    type = "uptime_url"
    labels = {
      project_id = var.project_id
      host       = var.uptime_host
    }
  }
}

resource "google_monitoring_alert_policy" "uptime" {
  count = local.uptime ? 1 : 0

  project      = var.project_id
  display_name = "lokey ${var.env}: API /health/ready down"
  combiner     = "OR"

  conditions {
    display_name = "2 failed checks in a row"
    condition_threshold {
      filter          = "resource.type = \"uptime_url\" AND metric.type = \"monitoring.googleapis.com/uptime_check/check_passed\" AND metric.labels.check_id = \"${google_monitoring_uptime_check_config.api[0].uptime_check_id}\""
      comparison      = "COMPARISON_GT"
      threshold_value = 1
      duration        = "600s"
      aggregations {
        alignment_period     = "300s"
        per_series_aligner   = "ALIGN_NEXT_OLDER"
        cross_series_reducer = "REDUCE_COUNT_FALSE"
        group_by_fields      = ["resource.label.host"]
      }
    }
  }

  notification_channels = local.channels
}

resource "google_monitoring_alert_policy" "disk" {
  project      = var.project_id
  display_name = "lokey ${var.env}: disk > 80%"
  combiner     = "OR"

  conditions {
    display_name = "Disk usage above 80%"
    condition_threshold {
      filter          = "resource.type = \"gce_instance\" AND metric.type = \"agent.googleapis.com/disk/percent_used\" AND metric.labels.state = \"used\" AND metric.labels.device = starts_with(\"/dev/sd\")"
      comparison      = "COMPARISON_GT"
      threshold_value = 80
      duration        = "300s"
      aggregations {
        alignment_period   = "60s"
        per_series_aligner = "ALIGN_MEAN"
      }
    }
  }

  notification_channels = local.channels
}

resource "google_monitoring_alert_policy" "memory" {
  project      = var.project_id
  display_name = "lokey ${var.env}: memory > 90% for 10 min"
  combiner     = "OR"

  conditions {
    display_name = "Memory usage above 90%"
    condition_threshold {
      filter          = "resource.type = \"gce_instance\" AND metric.type = \"agent.googleapis.com/memory/percent_used\" AND metric.labels.state = \"used\""
      comparison      = "COMPARISON_GT"
      threshold_value = 90
      duration        = "600s"
      aggregations {
        alignment_period   = "60s"
        per_series_aligner = "ALIGN_MEAN"
      }
    }
  }

  notification_channels = local.channels
}
