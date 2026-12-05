# ruff: noqa: E501
"""AUDIT_03 B-18: change password (other devices signed out) and delete account (data and blobs gone)."""
from sqlalchemy import func, select

from app.core.config import get_settings
from app.db import SessionLocal
from app.models import AuthSession, File, User
from app.storage import LocalBlobStorage
from tests.conftest import bearer
from tests.test_auth import _enable_mfa, clock  # noqa: F401 - clock is a fixture


async def _login(client, name, password):
    r = await client.post("/v1/auth/login", json={"identifier": name, "password": password})
    assert r.status_code == 200, r.text
    return r.json()["session"]


async def test_change_password_signs_out_other_devices(client, register):
    u = await register(password="old-password-1")
    other = await _login(client, u.username, "old-password-1")
    r = await u.req("POST", "/v1/account/password", json={"current_password": "old-password-1", "new_password": "new-password-2"})
    assert r.status_code == 204, r.text
    # this device keeps working, the other one is dead, the old password no longer logs in, the new one does
    assert (await u.req("GET", "/v1/account")).status_code == 200
    assert (await client.get("/v1/account", headers=bearer(other["access_token"]))).status_code == 401
    assert (await client.post("/v1/auth/login", json={"identifier": u.username, "password": "old-password-1"})).status_code == 401
    await _login(client, u.username, "new-password-2")


async def test_change_password_checks_current_and_new(client, register):
    u = await register(password="old-password-1")
    for body in [
        {"current_password": "WRONG-password", "new_password": "new-password-2"},   # 400, never 401 (dead-session rule)
        {"current_password": "old-password-1", "new_password": "short"},
        {"current_password": "old-password-1", "new_password": "old-password-1"},
    ]:
        r = await u.req("POST", "/v1/account/password", json=body)
        assert r.status_code in (400, 422), (body, r.text)
    await _login(client, u.username, "old-password-1")   # nothing changed


async def test_wrong_current_password_is_rate_limited(client, register):
    u = await register(password="old-password-1")
    codes = []
    for _ in range(7):
        r = await u.req("POST", "/v1/account/password", json={"current_password": "nope-nope-1", "new_password": "new-password-2"})
        codes.append(r.status_code)
    assert codes[:5] == [400] * 5 and 429 in codes[5:], codes
    # even the right password is refused while locked
    r = await u.req("POST", "/v1/account/password", json={"current_password": "old-password-1", "new_password": "new-password-2"})
    assert r.status_code == 429


async def test_change_password_with_mfa_needs_a_code(client, register, clock):  # noqa: F811
    u = await register(password="old-password-1")
    totp = await _enable_mfa(u, clock)
    body = {"current_password": "old-password-1", "new_password": "new-password-2"}
    assert (await u.req("POST", "/v1/account/password", json=body)).status_code == 400
    assert (await u.req("POST", "/v1/account/password", json={**body, "code": "000000"})).status_code == 400
    clock.tick()
    r = await u.req("POST", "/v1/account/password", json={**body, "code": totp.at(clock.t)})
    assert r.status_code == 204, r.text


async def test_new_audit_kinds_are_hidden_from_the_app_list(client, register):
    u = await register(password="old-password-1")
    await u.req("POST", "/v1/account/password", json={"current_password": "wrong-pass-1", "new_password": "new-password-2"})
    await u.req("POST", "/v1/account/password", json={"current_password": "old-password-1", "new_password": "new-password-2"})
    r = await u.req("GET", "/v1/audit")
    assert r.status_code == 200
    assert all(e["kind"] in {"login", "logout", "loginFailed", "caseCreated", "caseUnlocked", "caseLocked", "unlockFailed",
                             "caseDeleted", "fileAdded", "fileTrashed", "fileRestored", "keyRecovered", "mfaChanged"}
               for e in r.json())


async def test_delete_account_removes_everything(client, register, tmp_path):
    u = await register(password="old-password-1")
    case = await u.create_case()
    f = await u.add_file(case["id"], b"secret-bytes")
    friend = await register()
    storage = LocalBlobStorage(get_settings().blob_dir)
    async with SessionLocal() as db:
        blob_key = (await db.execute(select(File.blob_key).where(File.id == f["id"]))).scalar_one()
    assert await storage.exists(blob_key)
    # wrong password: refused, nothing deleted
    assert (await u.req("POST", "/v1/account/delete", json={"password": "wrong-pass-1"})).status_code == 400
    assert (await u.req("GET", "/v1/account")).status_code == 200
    r = await u.req("POST", "/v1/account/delete", json={"password": "old-password-1"})
    assert r.status_code == 204, r.text
    assert (await u.req("GET", "/v1/account")).status_code == 401
    assert (await client.post("/v1/auth/login", json={"identifier": u.username, "password": "old-password-1"})).status_code == 401
    async with SessionLocal() as db:
        assert (await db.execute(select(func.count()).select_from(User).where(User.id == u.id))).scalar() == 0
        assert (await db.execute(select(func.count()).select_from(File).where(File.id == f["id"]))).scalar() == 0
        assert (await db.execute(select(func.count()).select_from(AuthSession).where(AuthSession.user_id == u.id))).scalar() == 0
    assert not await storage.exists(blob_key)                                # blob removed from disk
    assert (await friend.req("GET", "/v1/account")).status_code == 200      # other users untouched
    # the name is free again
    assert (await client.post("/v1/auth/register", json={"email": u.email, "username": u.username, "password": "new-password-2"})).status_code == 200


async def test_delete_account_with_mfa_needs_a_code(client, register, clock):  # noqa: F811
    u = await register(password="old-password-1")
    totp = await _enable_mfa(u, clock)
    assert (await u.req("POST", "/v1/account/delete", json={"password": "old-password-1"})).status_code == 400
    clock.tick()
    r = await u.req("POST", "/v1/account/delete", json={"password": "old-password-1", "code": totp.at(clock.t)})
    assert r.status_code == 204, r.text
