"""Outgoing email. SMTP when configured; otherwise dev/test log the message, prod sends nothing."""
import asyncio
import logging
import smtplib
from email.message import EmailMessage

from app.core.config import get_settings

log = logging.getLogger("lokey.mail")


def _send_sync(to: str, subject: str, body: str) -> None:
    s = get_settings()
    msg = EmailMessage()
    msg["From"], msg["To"], msg["Subject"] = s.smtp_from, to, subject
    msg.set_content(body)
    with smtplib.SMTP(s.smtp_host, s.smtp_port, timeout=15) as smtp:
        smtp.starttls()
        if s.smtp_user:
            smtp.login(s.smtp_user, s.smtp_password or "")
        smtp.send_message(msg)


async def send_mail(to: str, subject: str, body: str) -> None:
    s = get_settings()
    if not s.smtp_host:
        if s.env != "prod":
            log.warning("DEV MAIL (SMTP не настроен) → %s | %s | %s", to, subject, body)
        else:
            log.error("SMTP не настроен: письмо для сброса пароля не отправлено")
        return
    try:
        await asyncio.to_thread(_send_sync, to, subject, body)
    except Exception:  # never reveal delivery problems to the caller
        log.exception("Не удалось отправить письмо")
