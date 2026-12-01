"""/v1/account — profile, backup email, MFA, storage usage, sessions."""
import pyotp
from fastapi import APIRouter, Request, Response
from sqlalchemy import delete, select

from app.core.config import get_settings
from app.core.errors import Conflict, NotFound, ValidationFailed
from app.core.ratelimit import limiter
from app.core.security import open_secret, seal_secret
from app.deps import DB, CurrentAuth, device_from, ip_hint
from app.models import AuthSession, User
from app.routers.auth import valid_email
from app.schemas.dto import (
    AccountDTO,
    BackupEmailRequest,
    CaseUsageDTO,
    MFAConfirmRequest,
    MFARequest,
    MFASetupDTO,
    SessionInfoDTO,
    StorageUsageDTO,
)
from app.services import audit, mfa
from app.services.billing import limit_bytes
from app.services.vault import used_bytes

router = APIRouter(prefix="/v1/account", tags=["account"])


@router.get("", response_model=AccountDTO)
async def me(auth: CurrentAuth):
    return AccountDTO.model_validate(auth.user)


@router.patch("", response_model=AccountDTO)
async def update_account(body: BackupEmailRequest, auth: CurrentAuth, db: DB):
    if "backup_email" in body.model_fields_set:  # {"backup_email": null} clears it
        email = body.backup_email.strip() if body.backup_email else None
        if email and not valid_email(email):
            raise ValidationFailed("Введите корректный email")
        auth.user.backup_email = email or None
        await db.commit()
    return AccountDTO.model_validate(auth.user)


async def _require_code(db, auth, request, user: User, code: str | None) -> None:
    """The caller must prove they hold the authenticator: a valid, not yet used TOTP code.

    Wrong code = 400 (not 401/403): the app treats 401/403 on an authenticated call as a dead session.
    Failures count against the same per-user limit as login (services/mfa.py).
    """
    code = (code or "").strip()
    if not code:
        raise ValidationFailed("Нужен код подтверждения")
    mfa.check_not_locked(user.id)
    secret = open_secret(user.mfa_secret_sealed) if user.mfa_secret_sealed else None
    step = mfa.totp_step(secret, code, user.mfa_last_step) if secret else None
    if step is None:
        mfa.record_failure(user.id)
        audit.record_request(db, auth, request, "mfaCodeFailed")
        await db.commit()
        raise ValidationFailed("Неверный код подтверждения")
    mfa.clear_failures(user.id)
    user.mfa_last_step = step


def _audit_mfa(db, auth, request) -> None:
    audit.record(db, auth.user.id, "mfaChanged", device_name=auth.session.device_name,
                 ip_hint=ip_hint(device_from(request).ip))


@router.put("/mfa", response_model=MFASetupDTO, responses={204: {"description": "MFA disabled"}})
async def set_mfa(body: MFARequest, auth: CurrentAuth, request: Request, db: DB):
    """Enable: returns a new secret that stays *pending* until POST /mfa/confirm proves it was scanned.
    Disable: needs the current code (a stolen access token must not be enough to switch MFA off)."""
    legacy = get_settings().mfa_legacy_one_step
    user = await db.get(User, auth.user.id, with_for_update=True)
    if body.enabled and body.method == "sms":
        raise ValidationFailed("SMS-подтверждение пока недоступно, выберите приложение-аутентификатор")

    if body.enabled:
        if user.mfa_enabled:
            raise Conflict("Двухфакторная защита уже включена. Чтобы выдать новый ключ, сначала отключите её")
        limiter.hit(f"mfa-setup:{user.id}", mfa.MFA_SETUPS, mfa.MFA_SETUP_WINDOW)
        secret = pyotp.random_base32()
        user.mfa_secret_sealed, user.mfa_method, user.mfa_last_step = seal_secret(secret), "authenticator", None
        user.mfa_enabled = legacy  # strict mode: pending until confirmed
        if legacy:
            _audit_mfa(db, auth, request)
        await db.commit()
        return MFASetupDTO(method="authenticator",
                           otpauth_uri=pyotp.TOTP(secret).provisioning_uri(name=user.email, issuer_name="loKEY"))

    was_enabled = user.mfa_enabled
    if was_enabled and not legacy:
        await _require_code(db, auth, request, user, body.code)
    user.mfa_secret_sealed, user.mfa_method, user.mfa_enabled, user.mfa_last_step = None, None, False, None
    if was_enabled:  # cancelling a pending setup is not a security change
        _audit_mfa(db, auth, request)
    await db.commit()
    return Response(status_code=204)


@router.post("/mfa/confirm", response_model=AccountDTO)
async def confirm_mfa(body: MFAConfirmRequest, auth: CurrentAuth, request: Request, db: DB):
    """Second step of enabling: the code proves the secret reached the user's authenticator app."""
    user = await db.get(User, auth.user.id, with_for_update=True)
    if user.mfa_enabled:
        return AccountDTO.model_validate(user)  # repeat of a successful confirm
    if not user.mfa_secret_sealed:
        raise ValidationFailed("Сначала запросите включение двухфакторной защиты")
    await _require_code(db, auth, request, user, body.code)
    user.mfa_enabled = True
    _audit_mfa(db, auth, request)
    await db.commit()
    return AccountDTO.model_validate(user)


@router.get("/storage", response_model=StorageUsageDTO)
async def storage(auth: CurrentAuth, db: DB):
    used, per_case = await used_bytes(db, auth.user.id)
    return StorageUsageDTO(used_bytes=used, limit_bytes=await limit_bytes(db, auth.user.id),
                           per_case=[CaseUsageDTO(case_id=c, bytes=b) for c, b in per_case.items()])


@router.get("/sessions", response_model=list[SessionInfoDTO])
async def list_sessions(auth: CurrentAuth, db: DB):
    rows = (await db.execute(select(AuthSession).where(AuthSession.user_id == auth.user.id)
                             .order_by(AuthSession.last_active_at.desc()))).scalars()
    return [SessionInfoDTO(id=s.id, device_name=s.device_name, platform=s.platform, app_version=s.app_version,
                           approx_location=None, created_at=s.created_at, last_active_at=s.last_active_at,
                           is_current=s.id == auth.session.id) for s in rows]


@router.delete("/sessions/{session_id}", status_code=204)
async def revoke_session(session_id: str, auth: CurrentAuth, request: Request, db: DB):
    res = await db.execute(delete(AuthSession).where(AuthSession.id == session_id,
                                                     AuthSession.user_id == auth.user.id))
    if res.rowcount == 0:
        raise NotFound()
    audit.record_request(db, auth, request, "sessionRevoked")
    await db.commit()
    return Response(status_code=204)


@router.post("/sessions/revoke-others", status_code=204)
async def revoke_others(auth: CurrentAuth, request: Request, db: DB):
    await db.execute(delete(AuthSession).where(AuthSession.user_id == auth.user.id,
                                               AuthSession.id != auth.session.id))
    audit.record_request(db, auth, request, "otherSessionsRevoked")
    await db.commit()
    return Response(status_code=204)
