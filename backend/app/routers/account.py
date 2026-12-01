"""/v1/account — profile, backup email, MFA, storage usage, sessions."""
import pyotp
from fastapi import APIRouter, Request, Response
from sqlalchemy import delete, select

from app.core.config import get_settings
from app.core.errors import Conflict, NotFound, ValidationFailed
from app.core.ratelimit import limiter
from app.core.security import hash_password, open_secret, seal_secret, verify_password
from app.deps import DB, CurrentAuth, Storage, device_from, ip_hint
from app.models import AuthSession, Backup, Case, File, FileVersion, User
from app.routers.auth import MIN_PASSWORD, valid_email
from app.routers.cases import delete_blobs
from app.schemas.dto import (
    AccountDTO,
    BackupEmailRequest,
    CaseUsageDTO,
    ChangePasswordRequest,
    DeleteAccountRequest,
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

PASSWORD_FAILS = 5            # wrong current passwords per user ...
PASSWORD_FAIL_WINDOW = 900    # ... per 15 minutes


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
    secret = open_secret(user.mfa_secret_sealed, user.id) if user.mfa_secret_sealed else None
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
        user.mfa_secret_sealed = seal_secret(secret, user.id)
        user.mfa_method, user.mfa_last_step = "authenticator", None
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


async def _require_password(db, auth, request, user: User, password: str) -> None:
    """Re-authentication for sensitive actions. Wrong password = 400: 401/403 would look like a dead session."""
    key = f"pw-fail:{user.id}"
    limiter.check(key, PASSWORD_FAILS, PASSWORD_FAIL_WINDOW)
    if not await verify_password(user.password_hash, password):
        limiter.add(key)
        audit.record_request(db, auth, request, "passwordCheckFailed")
        await db.commit()
        raise ValidationFailed("Неверный пароль")
    limiter.reset(key)


@router.post("/password", status_code=204)
async def change_password(body: ChangePasswordRequest, request: Request, auth: CurrentAuth, db: DB):
    """B-18: change the password. Needs the current one (and a TOTP code if MFA is on); other devices are signed out."""
    user = await db.get(User, auth.user.id, with_for_update=True)
    await _require_password(db, auth, request, user, body.current_password)
    if user.mfa_enabled:
        await _require_code(db, auth, request, user, body.code)
    if len(body.new_password) < MIN_PASSWORD:
        raise ValidationFailed("Пароль — минимум 8 символов")
    if body.new_password == body.current_password:
        raise ValidationFailed("Новый пароль должен отличаться от текущего")
    user.password_hash = await hash_password(body.new_password)
    await db.execute(delete(AuthSession).where(AuthSession.user_id == user.id, AuthSession.id != auth.session.id))
    audit.record_request(db, auth, request, "passwordChanged")
    await db.commit()
    return Response(status_code=204)


@router.post("/delete", status_code=204)
async def delete_account(body: DeleteAccountRequest, request: Request, auth: CurrentAuth, db: DB, storage: Storage):
    """B-18: delete the account for good: all rows go by FK cascade, then the blobs on disk.

    POST, not DELETE with a body: some HTTP clients and proxies drop a body on DELETE.
    """
    user = await db.get(User, auth.user.id, with_for_update=True)
    await _require_password(db, auth, request, user, body.password)
    if user.mfa_enabled:
        await _require_code(db, auth, request, user, body.code)
    owned = select(File.id).join(Case, Case.id == File.case_id).where(Case.owner_id == user.id)
    keys = [k for (k,) in await db.execute(select(File.blob_key).where(File.id.in_(owned), File.blob_key.is_not(None)))]
    keys += [k for (k,) in await db.execute(select(FileVersion.blob_key).where(FileVersion.file_id.in_(owned)))]
    keys += [k for (k,) in await db.execute(select(Backup.blob_key).where(Backup.user_id == user.id))]
    await db.execute(delete(User).where(User.id == user.id))
    await db.commit()
    await delete_blobs(storage, [k for k in keys if k])
    return Response(status_code=204)
