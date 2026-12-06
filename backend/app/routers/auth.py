"""/v1/auth/* — register, login (+MFA), refresh, logout, password reset."""
import re
import secrets
from datetime import timedelta

from fastapi import APIRouter, Request, Response
from sqlalchemy import delete, func, or_, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import get_settings
from app.core.errors import MFAInvalid, Unauthorized, ValidationFailed
from app.core.ratelimit import limiter
from app.core.security import (
    hash_password,
    needs_reseal,
    new_token,
    open_secret,
    safe_equal,
    seal_secret,
    token_hash,
    verify_password,
)
from app.deps import DB, CurrentAuth, Device, device_from, ip_hint
from app.models import AuthSession, MFAChallenge, PasswordResetCode, User
from app.schemas.dto import (
    AccountDTO,
    EmailRequest,
    LoginRequest,
    LoginResponse,
    MFAVerifyRequest,
    PasswordResetConfirm,
    RefreshRequest,
    RegisterRequest,
    SessionDTO,
)
from app.schemas.types import utcnow
from app.services import audit, mfa
from app.services.mailer import send_mail

router = APIRouter(prefix="/v1/auth", tags=["auth"])

EMAIL_RE = re.compile(r"^[^@\s]+@[^@\s]+\.[^@\s]+$")
USERNAME_RE = re.compile(r"^[\w.\-]{3,32}$")  # \w is Unicode: Cyrillic names are fine
MIN_PASSWORD = 8  # same as the app (AuthView.validate)

LOGIN_FAILS, LOGIN_FAIL_WINDOW = 10, 15 * 60  # wrong passwords per (account, IP)
LOGIN_FAILS_ANY_IP, LOGIN_FAILS_ANY_IP_WINDOW = 100, 60 * 60  # per account from all IPs together
IP_LOGINS, IP_LOGIN_WINDOW = 60, 5 * 60
REGISTERS, REGISTER_WINDOW = 30, 10 * 60
RESETS, RESET_WINDOW = 5, 60 * 60
MFA_ATTEMPTS = 5


def valid_email(email: str) -> bool:
    return bool(EMAIL_RE.match(email))


def issue_session(db: AsyncSession, user: User, device: Device) -> SessionDTO:
    """Create a session row and return the tokens (only their hashes are stored)."""
    s = get_settings()
    now = utcnow()
    access, refresh = new_token(), new_token()
    row = AuthSession(
        user_id=user.id, access_hash=token_hash(access), refresh_hash=token_hash(refresh),
        access_expires_at=now + timedelta(seconds=s.access_token_ttl_seconds),
        refresh_expires_at=now + timedelta(days=s.refresh_token_ttl_days),
        device_name=device.name, platform=device.platform, app_version=device.app_version, ip=device.ip,
        created_at=now, last_active_at=now,
    )
    db.add(row)
    return SessionDTO(access_token=access, refresh_token=refresh, expires_at=row.access_expires_at,
                      account=AccountDTO.model_validate(user))


@router.post("/register", response_model=SessionDTO)
async def register(body: RegisterRequest, request: Request, db: DB):
    device = device_from(request)
    limiter.hit(f"register:{device.ip}", REGISTERS, REGISTER_WINDOW)
    email, username = body.email.strip(), body.username.strip()
    if not valid_email(email):
        raise ValidationFailed("Введите корректный email")
    if len(username) < 3:
        raise ValidationFailed("Имя пользователя — минимум 3 символа")
    if not USERNAME_RE.match(username):
        raise ValidationFailed("Имя пользователя: до 32 символов, буквы, цифры, «.», «_», «-»")
    if len(body.password) < MIN_PASSWORD:
        raise ValidationFailed("Пароль — минимум 8 символов")

    taken = (await db.execute(select(User.email, User.username).where(
        or_(func.lower(User.email) == email.lower(), func.lower(User.username) == username.lower())))).first()
    if taken:
        raise ValidationFailed("Этот email уже зарегистрирован" if taken.email.lower() == email.lower()
                               else "Это имя пользователя уже занято")

    user = User(email=email, username=username, password_hash=await hash_password(body.password),
                mfa_enabled=False, created_at=utcnow())
    db.add(user)
    try:
        await db.flush()
    except IntegrityError:  # lost a race with an identical registration
        raise ValidationFailed("Этот email или имя пользователя уже заняты") from None
    session = issue_session(db, user, device)
    await db.commit()
    return session


@router.post("/login", response_model=LoginResponse, response_model_exclude_none=True)
async def login(body: LoginRequest, request: Request, db: DB):
    device = device_from(request)
    ident = body.identifier.strip()
    if not ident or not body.password:
        raise ValidationFailed("Введите логин и пароль")
    # B-04: the strict limit is per (account, IP), so a stranger can't lock the owner out by failing from
    # their own address. A looser per-account cap still stops guessing spread over many IPs.
    fail_key = f"login-fail:{ident.lower()}:{device.ip}"
    any_ip_key = f"login-fail-any:{ident.lower()}"
    limiter.check(fail_key, LOGIN_FAILS, LOGIN_FAIL_WINDOW)
    limiter.check(any_ip_key, LOGIN_FAILS_ANY_IP, LOGIN_FAILS_ANY_IP_WINDOW)
    limiter.hit(f"login-ip:{device.ip}", IP_LOGINS, IP_LOGIN_WINDOW)

    user = (await db.execute(select(User).where(
        or_(func.lower(User.email) == ident.lower(), func.lower(User.username) == ident.lower())))).scalar_one_or_none()
    if not await verify_password(user.password_hash if user else None, body.password):
        limiter.add(fail_key)
        limiter.add(any_ip_key)
        if user is not None:
            audit.record(db, user.id, "loginFailed", device_name=device.name, ip_hint=ip_hint(device.ip))
            await db.commit()
        raise Unauthorized("Неверный логин или пароль")
    limiter.reset(fail_key)

    if user.mfa_enabled:
        mfa.check_not_locked(user.id)  # too many wrong codes: no new challenge
        ch = MFAChallenge(user_id=user.id, attempts=0, device_name=device.name, platform=device.platform,
                          app_version=device.app_version,
                          expires_at=utcnow() + timedelta(seconds=get_settings().mfa_challenge_ttl_seconds))
        db.add(ch)
        await db.commit()
        return LoginResponse(mfa_challenge_id=ch.id)

    session = issue_session(db, user, device)
    audit.record(db, user.id, "login", device_name=device.name, ip_hint=ip_hint(device.ip))
    await db.commit()
    return LoginResponse(session=session)


@router.post("/mfa/verify", response_model=SessionDTO)
async def verify_mfa(body: MFAVerifyRequest, request: Request, db: DB):
    limiter.hit(f"mfa-ip:{device_from(request).ip}", mfa.MFA_IP_ATTEMPTS, mfa.MFA_IP_WINDOW)
    ch = await db.get(MFAChallenge, body.challenge_id, with_for_update=True)
    if ch is None or ch.expires_at <= utcnow() or ch.attempts >= MFA_ATTEMPTS:
        if ch is not None:
            await db.delete(ch)
            await db.commit()
        raise Unauthorized("Срок подтверждения истёк, войдите снова")
    user = await db.get(User, ch.user_id, with_for_update=True)
    mfa.check_not_locked(ch.user_id)  # a locked user is refused even with a correct code
    secret = open_secret(user.mfa_secret_sealed, user.id) if user and user.mfa_secret_sealed else None
    step = mfa.totp_step(secret, body.code.strip(), user.mfa_last_step) if secret else None
    if step is None:
        ch.attempts += 1
        mfa.record_failure(ch.user_id)
        audit.record(db, ch.user_id, "mfaCodeFailed", device_name=ch.device_name,
                     ip_hint=ip_hint(device_from(request).ip))
        await db.commit()
        raise MFAInvalid()

    mfa.clear_failures(user.id)
    user.mfa_last_step = step
    if needs_reseal(user.mfa_secret_sealed):  # legacy format or an old key: move it to the current one
        user.mfa_secret_sealed = seal_secret(secret, user.id)
    await db.delete(ch)
    device = Device(name=ch.device_name, platform=ch.platform, app_version=ch.app_version, ip=device_from(request).ip)
    session = issue_session(db, user, device)
    audit.record(db, user.id, "login", device_name=device.name, ip_hint=ip_hint(device.ip))
    await db.commit()
    return session


@router.post("/refresh", response_model=SessionDTO)
async def refresh(body: RefreshRequest, request: Request, db: DB):
    h = token_hash(body.refresh_token)
    sess = (await db.execute(
        select(AuthSession).where(AuthSession.refresh_hash == h).with_for_update())).scalar_one_or_none()
    now = utcnow()
    retry = False
    if sess is None:
        prev = (await db.execute(
            select(AuthSession).where(AuthSession.prev_refresh_hash == h).with_for_update())).scalar_one_or_none()
        grace = timedelta(seconds=get_settings().refresh_retry_grace_seconds)
        if prev is not None and prev.prev_refresh_at is not None and now - prev.prev_refresh_at <= grace:
            # B-09: the previous token came back moments after rotation: most likely the response was lost
            # and the app is retrying. Rotate again from the same predecessor instead of killing the session.
            sess, retry = prev, True
        else:
            # An already-rotated token came back late: it was probably stolen. Kill that session.
            await db.execute(delete(AuthSession).where(AuthSession.prev_refresh_hash == h))
            await db.commit()
            raise Unauthorized()
    if sess.refresh_expires_at <= now:
        await db.delete(sess)
        await db.commit()
        raise Unauthorized()
    if sess.created_at + timedelta(days=get_settings().session_max_age_days) <= now:
        # B-20: absolute limit. Refresh used to extend a session forever; now the user signs in again after N days.
        await db.delete(sess)
        await db.commit()
        raise Unauthorized()

    s = get_settings()
    access, new_refresh = new_token(), new_token()
    if not retry:  # a retry keeps the original predecessor and its timestamp, so the grace window never grows
        sess.prev_refresh_hash, sess.prev_refresh_at = sess.refresh_hash, now
    sess.refresh_hash = token_hash(new_refresh)
    sess.access_hash = token_hash(access)
    sess.access_expires_at = now + timedelta(seconds=s.access_token_ttl_seconds)
    sess.refresh_expires_at = now + timedelta(days=s.refresh_token_ttl_days)
    sess.last_active_at = now
    sess.ip = device_from(request).ip
    user = await db.get(User, sess.user_id)
    await db.commit()
    return SessionDTO(access_token=access, refresh_token=new_refresh, expires_at=sess.access_expires_at,
                      account=AccountDTO.model_validate(user))


@router.post("/logout", status_code=204)
async def logout(auth: CurrentAuth, request: Request, db: DB):
    audit.record(db, auth.user.id, "logout", device_name=auth.session.device_name,
                 ip_hint=ip_hint(device_from(request).ip))
    await db.execute(delete(AuthSession).where(AuthSession.id == auth.session.id))
    await db.commit()
    return Response(status_code=204)


def _reset_hash(user_id: str, code: str) -> str:
    return token_hash(f"{user_id}:{code}")


@router.post("/password-reset", status_code=204)
async def password_reset(body: EmailRequest, request: Request, db: DB):
    """Always 204: never reveal whether an account exists. Sends a 6-digit code valid for 15 minutes.
    Note: a reset can't recover case keys — they are only on the device / in the 12-word phrase."""
    limiter.hit(f"reset:{device_from(request).ip}", RESETS, RESET_WINDOW)
    email = body.email.strip()
    if not valid_email(email):
        raise ValidationFailed("Введите корректный email")
    user = (await db.execute(select(User).where(func.lower(User.email) == email.lower()))).scalar_one_or_none()
    if user is not None:
        limiter.hit(f"reset-user:{user.id}", RESETS, RESET_WINDOW)
        code = f"{secrets.randbelow(1_000_000):06d}"
        await db.execute(delete(PasswordResetCode).where(PasswordResetCode.user_id == user.id))
        db.add(PasswordResetCode(
            user_id=user.id, code_hash=_reset_hash(user.id, code),
            expires_at=utcnow() + timedelta(minutes=get_settings().password_reset_ttl_minutes)))
        await db.commit()
        await send_mail(user.email, "loKEY: код для сброса пароля",
                        f"Ваш код: {code}\nОн действует {get_settings().password_reset_ttl_minutes} минут. "
                        "Если вы не запрашивали сброс, просто проигнорируйте письмо.\n\n"
                        "Важно: сброс пароля не восстанавливает ключи кейсов — они хранятся только на устройстве "
                        "и в 12 словах восстановления.")
    return Response(status_code=204)


@router.post("/password-reset/confirm", status_code=204)
async def password_reset_confirm(body: PasswordResetConfirm, request: Request, db: DB):
    """Contract 1.4.0 (additive). Wrong/expired code → 400 validation. Success revokes every session."""
    limiter.hit(f"reset-confirm:{device_from(request).ip}", 20, RESET_WINDOW)
    bad = ValidationFailed("Неверный или просроченный код")
    email = body.email.strip()
    user = (await db.execute(select(User).where(func.lower(User.email) == email.lower()))).scalar_one_or_none()
    if user is None:
        raise bad
    row = (await db.execute(select(PasswordResetCode).where(PasswordResetCode.user_id == user.id)
                            .with_for_update())).scalar_one_or_none()
    if row is None or row.expires_at < utcnow() or row.attempts >= MFA_ATTEMPTS:
        raise bad
    if not safe_equal(row.code_hash, _reset_hash(user.id, body.code)):
        row.attempts += 1
        await db.commit()
        raise bad
    user.password_hash = await hash_password(body.new_password)
    await db.execute(delete(PasswordResetCode).where(PasswordResetCode.user_id == user.id))
    await db.execute(delete(AuthSession).where(AuthSession.user_id == user.id))
    await db.commit()
    return Response(status_code=204)
