from fastapi import Request
from sqlalchemy.ext.asyncio import AsyncSession

from app.deps import Auth, device_from, ip_hint
from app.models import AuditEvent
from app.schemas.types import utcnow


def record(db: AsyncSession, user_id: str, kind: str, *, device_name: str, ip_hint: str | None = None,
           case_id: str | None = None) -> None:
    """Add an audit row to the current transaction (the caller commits). Never store content, only facts."""
    db.add(AuditEvent(user_id=user_id, kind=kind, case_id=case_id, device_name=device_name, ip_hint=ip_hint,
                      at=utcnow()))


def record_request(db: AsyncSession, auth: Auth, request: Request, kind: str, *, case_id: str | None = None) -> None:
    """record() for an authenticated request: device name from the session, coarse IP from the request."""
    record(db, auth.user.id, kind, case_id=case_id, device_name=auth.session.device_name,
           ip_hint=ip_hint(device_from(request).ip))
