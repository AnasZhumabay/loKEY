"""TOTP checking and the per-user failure limit shared by login, MFA setup and MFA disable.

The 5-attempts-per-challenge rule alone does not stop guessing: whoever knows the password can ask for a
fresh challenge again and again. So failures are also counted per *user* across all challenges and
endpoints, and a locked user gets 429 whatever code is sent.
(In-memory like the other limits; with several API replicas this must move to Redis or the DB.)
"""
import pyotp

from app.core.ratelimit import limiter
from app.core.security import safe_equal
from app.schemas.types import utcnow

MFA_FAILS, MFA_FAIL_WINDOW = 10, 15 * 60  # wrong codes per user
MFA_IP_ATTEMPTS, MFA_IP_WINDOW = 60, 5 * 60  # /auth/mfa/verify calls per IP
MFA_SETUPS, MFA_SETUP_WINDOW = 5, 60 * 60  # new secrets per user


def _key(user_id: str) -> str:
    return f"mfa-fail:{user_id}"


def check_not_locked(user_id: str) -> None:
    """Raise 429 when the user already had MFA_FAILS wrong codes inside the window."""
    limiter.check(_key(user_id), MFA_FAILS, MFA_FAIL_WINDOW)


def record_failure(user_id: str) -> None:
    limiter.add(_key(user_id))


def clear_failures(user_id: str) -> None:
    limiter.reset(_key(user_id))


def totp_step(secret: str, code: str, last_step: int | None) -> int | None:
    """Return the matched time-step (±1 step of clock drift), refusing already-used steps (replay)."""
    if not code.isdigit() or len(code) != 6:
        return None
    totp = pyotp.TOTP(secret)
    now_step = int(utcnow().timestamp()) // totp.interval
    for step in (now_step - 1, now_step, now_step + 1):
        if safe_equal(totp.at(step * totp.interval), code) and (last_step is None or step > last_step):
            return step
    return None
