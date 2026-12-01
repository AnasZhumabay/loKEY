# ruff: noqa: E501
"""B-08: a sealed TOTP secret is bound to its user, carries a key id, survives key rotation and legacy blobs still open."""
import os

import pytest
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

from app.core import security
from app.core.config import get_settings


def test_round_trip_and_format():
    blob = security.seal_secret("JBSWY3DPEHPK3PXP", "user-1")
    assert blob[0] == 0x02
    assert security.open_secret(blob, "user-1") == "JBSWY3DPEHPK3PXP"
    assert not security.needs_reseal(blob)


def test_blob_cannot_be_moved_to_another_user():
    blob = security.seal_secret("JBSWY3DPEHPK3PXP", "user-1")
    with pytest.raises(ValueError):
        security.open_secret(blob, "user-2")


def test_tampering_is_detected():
    blob = bytearray(security.seal_secret("JBSWY3DPEHPK3PXP", "user-1"))
    blob[-1] ^= 1
    with pytest.raises(ValueError):
        security.open_secret(bytes(blob), "user-1")


def test_legacy_blob_opens_and_is_marked_for_reseal():
    nonce = os.urandom(12)
    legacy = nonce + AESGCM(security._mfa_keys()[0]).encrypt(nonce, b"JBSWY3DPEHPK3PXP", b"lokey-mfa")
    assert security.open_secret(legacy, "any-user") == "JBSWY3DPEHPK3PXP"
    assert security.needs_reseal(legacy)


def test_legacy_blob_whose_first_byte_is_the_version_still_opens():
    key = security._mfa_keys()[0]
    for _ in range(20000):
        nonce = os.urandom(12)
        if nonce[0] == 0x02:
            break
    legacy = nonce + AESGCM(key).encrypt(nonce, b"JBSWY3DPEHPK3PXP", b"lokey-mfa")
    assert security.open_secret(legacy, "u") == "JBSWY3DPEHPK3PXP"


def test_key_rotation_keeps_old_secrets_readable(monkeypatch):
    old = get_settings().secret_key
    blob = security.seal_secret("JBSWY3DPEHPK3PXP", "u")
    s = get_settings()
    monkeypatch.setattr(s, "secret_key", "n" * 40)
    monkeypatch.setattr(s, "secret_key_previous", old)
    assert security.open_secret(blob, "u") == "JBSWY3DPEHPK3PXP"
    assert security.needs_reseal(blob)
    fresh = security.seal_secret("JBSWY3DPEHPK3PXP", "u")
    assert not security.needs_reseal(fresh)
    monkeypatch.setattr(s, "secret_key_previous", "")
    with pytest.raises(ValueError):
        security.open_secret(blob, "u")
