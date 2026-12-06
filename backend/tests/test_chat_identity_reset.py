"""P3: POST /v1/chat/identity/reset (replace the chat identity key after a reinstall)."""
import os

from sqlalchemy import select

from app.db import SessionLocal
from app.models import AuditEvent
from tests.conftest import b64
from tests.test_auth import _enable_mfa, clock  # noqa: F401 - clock is a fixture
from tests.test_chat_v13 import envelope

PW = "correct-horse"


async def publish(u, key=None):
    key = key or os.urandom(32)
    r = await u.req("PUT", "/v1/chat/identity", json={"public_key": b64(key)})
    assert r.status_code == 200, r.text
    return key


def reset_body(key, **kw):
    return {"public_key": b64(key), "password": PW, **kw}


async def kinds_of(u) -> list[str]:
    async with SessionLocal() as db:
        rows = await db.execute(select(AuditEvent.kind).where(AuditEvent.user_id == u.id).order_by(AuditEvent.seq))
        return list(rows.scalars())


async def test_reset_replaces_the_key_and_contacts_see_it(register):
    a, b = await register(), await register()
    await publish(a)
    new = os.urandom(32)
    r = await a.req("POST", "/v1/chat/identity/reset", json=reset_body(new))
    assert r.status_code == 200 and r.json()["identity_key"] == b64(new)
    assert (await b.req("GET", f"/v1/chat/users/{a.id}")).json()["identity_key"] == b64(new)
    # A plain PUT with yet another key is still refused.
    assert (await a.req("PUT", "/v1/chat/identity", json={"public_key": b64(os.urandom(32))})).status_code == 409
    assert "chatKeyReset" in await kinds_of(a)


async def test_wrong_password_changes_nothing(register):
    a = await register()
    old = await publish(a)
    r = await a.req("POST", "/v1/chat/identity/reset", json={**reset_body(os.urandom(32)), "password": "wrong-pass-1"})
    assert r.status_code == 400
    assert (await a.req("PUT", "/v1/chat/identity", json={"public_key": b64(old)})).status_code == 200


async def test_mfa_needs_a_code(client, register, clock):  # noqa: F811
    a = await register()
    old = await publish(a)
    totp = await _enable_mfa(a, clock)
    new = os.urandom(32)
    assert (await a.req("POST", "/v1/chat/identity/reset", json=reset_body(new))).status_code == 400
    assert (await a.req("POST", "/v1/chat/identity/reset", json=reset_body(new, code="000000"))).status_code == 400
    assert (await a.req("PUT", "/v1/chat/identity", json={"public_key": b64(old)})).status_code == 200  # unchanged
    clock.tick()
    ok = await a.req("POST", "/v1/chat/identity/reset", json=reset_body(new, code=totp.at(clock.t)))
    assert ok.status_code == 200 and ok.json()["identity_key"] == b64(new)


async def test_needs_a_registered_key_and_a_valid_length(register):
    a = await register()
    assert (await a.req("POST", "/v1/chat/identity/reset", json=reset_body(os.urandom(32)))).status_code == 400
    await publish(a)
    assert (await a.req("POST", "/v1/chat/identity/reset", json=reset_body(b"short"))).status_code == 400


async def test_same_key_is_a_harmless_repeat(register):
    a = await register()
    key = await publish(a)
    r = await a.req("POST", "/v1/chat/identity/reset", json=reset_body(key))
    assert r.status_code == 200 and r.json()["identity_key"] == b64(key)
    assert "chatKeyReset" not in await kinds_of(a)


async def test_waiting_messages_for_the_old_key_are_dropped(register):
    a, b = await register(), await register()
    await publish(a)
    await publish(b)
    assert (await b.req("POST", "/v1/chat/messages", json=envelope(b, a))).status_code == 204
    assert (await a.req("POST", "/v1/chat/messages", json=envelope(a, b))).status_code == 204
    await a.req("POST", "/v1/chat/identity/reset", json=reset_body(os.urandom(32)))
    assert (await a.req("GET", "/v1/chat/messages?limit=10")).json() == []            # for the old key: gone
    assert len((await b.req("GET", "/v1/chat/messages?limit=10")).json()) == 1         # a's own sent mail is untouched


async def test_resets_are_limited_per_hour(register):
    a = await register()
    await publish(a)
    for _ in range(3):
        assert (await a.req("POST", "/v1/chat/identity/reset", json=reset_body(os.urandom(32)))).status_code == 200
    assert (await a.req("POST", "/v1/chat/identity/reset", json=reset_body(os.urandom(32)))).status_code == 429


async def test_stranger_cannot_reset_someone_elses_key(client, register):
    a = await register()
    await publish(a)
    r = await client.post("/v1/chat/identity/reset", json=reset_body(os.urandom(32)))
    assert r.status_code == 401
