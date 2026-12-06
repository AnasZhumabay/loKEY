# Firebase поверх lokey-prod: Hosting для веб-клиента и Cloud Messaging.
# Ресурсы Firebase есть только в провайдере google-beta.

resource "google_firebase_project" "this" {
  provider = google-beta
  count    = var.enable_firebase ? 1 : 0

  project = var.project_id

  depends_on = [google_project_service.this]
}

# Сайт по умолчанию (site_id = project_id) Firebase создаёт сам.
# Свой домен. Записи, которые нужно добавить у регистратора, смотреть
# в output firebase_dns_records.
resource "google_firebase_hosting_custom_domain" "web" {
  provider = google-beta
  count    = var.enable_firebase && var.web_host != "" ? 1 : 0

  project               = var.project_id
  site_id               = var.project_id
  custom_domain         = var.web_host
  wait_dns_verification = false

  depends_on = [google_firebase_project.this]
}
