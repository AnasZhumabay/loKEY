"""Passwords, tokens, MFA secrets.

* Passwords: argon2id (slow on purpose; run in a thread so the event loop isn't blocked).
* Tokens: opaque random strings. The DB stores only SHA-256(token), so a DB leak doesn't leak sessions,
  and revoking a session = deleting its row (takes effect immediately).
* TOTP secrets: encrypted at rest with AES-GCM under a key derived from LOKEY_SECRET_KEY.
"""
import hashlib
import hmac
import os
import secrets

import anyio
from argon2 import PasswordHasher
from argon2.exceptions import InvalidHashError, VerificationError, VerifyMismatchError
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

from app.core.config import get_settings

_ph = PasswordHasher()  # argon2id, library defaults (RFC 9106 low-memory profile)
_DUMMY_HASH = _ph.hash("timing-equaliser-not-a-real-password")


async def hash_password(password: str) -> str:
    return await anyio.to_thread.run_sync(_ph.hash, password)


async def verify_password(stored_hash: str | None, password: str) -> bool:
    """Constant-ish time: an unknown user still costs one argon2 verify."""
    def _verify() -> bool:
        try:
            return _ph.verify(stored_hash or _DUMMY_HASH, password) and stored_hash is not None
        except (VerifyMismatchError, VerificationError, InvalidHashError):
            return False
    return await anyio.to_thread.run_sync(_verify)


def new_token() -> str:
    return secrets.token_urlsafe(32)  # 256 bits


def token_hash(token: str) -> str:
    return hashlib.sha256(token.encode()).hexdigest()


def safe_equal(a: str, b: str) -> bool:
    return hmac.compare_digest(a.encode(), b.encode())


def _mfa_key_for(secret: str) -> bytes:
    return hashlib.sha256(b"lokey/mfa-secret/v1:" + secret.encode()).digest()


def _key_id(key: bytes) -> int:
    return key[0]  # one byte is enough to pick candidates; the GCM tag decides


def _mfa_keys() -> list[bytes]:
    s = get_settings()
    olds = [k.strip() for k in s.secret_key_previous.split(",") if k.strip()]
    return [_mfa_key_for(k) for k in [s.secret_key, *olds]]


_V2 = 0x02


def seal_secret(plain: str, user_id: str) -> bytes:
    """0x02 | key id | nonce(12) | AES-GCM(secret).

    AAD = 'lokey-mfa|<user id>', so a sealed secret cannot be moved to another user.
    """
    key = _mfa_keys()[0]
    nonce = os.urandom(12)
    aad = f"lokey-mfa|{user_id}".encode()
    return bytes([_V2, _key_id(key)]) + nonce + AESGCM(key).encrypt(nonce, plain.encode(), aad)


def open_secret(sealed: bytes, user_id: str) -> str:
    """Opens the v2 format, or the legacy one (nonce | ct, AAD 'lokey-mfa', current key only) written before B-08."""
    if len(sealed) > 14 + 16 and sealed[0] == _V2:
        for key in _mfa_keys():
            if _key_id(key) != sealed[1]:
                continue
            try:
                return AESGCM(key).decrypt(sealed[2:14], sealed[14:], f"lokey-mfa|{user_id}".encode()).decode()
            except Exception:  # noqa: BLE001 - wrong key or tampered: try the next candidate, then legacy
                continue
    # Legacy blobs start with a random nonce byte, which can equal 0x02 by chance: so this is also the fallback.
    for key in _mfa_keys():
        try:
            return AESGCM(key).decrypt(sealed[:12], sealed[12:], b"lokey-mfa").decode()
        except Exception:  # noqa: BLE001
            continue
    raise ValueError("cannot open sealed secret")


def needs_reseal(sealed: bytes) -> bool:
    """True for legacy blobs and blobs sealed under an old key: callers re-seal them on the next successful use."""
    return not (len(sealed) > 14 + 16 and sealed[0] == _V2 and sealed[1] == _key_id(_mfa_keys()[0]))
