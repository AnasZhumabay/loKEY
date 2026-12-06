"""AUDIT_03 B-13: sharing, access removal, chat key, sessions, MFA failures and billing leave an audit trail.

The new kinds are stored but not returned by GET /v1/audit (the app's AuditKind enum is closed).
"""
import os

from sqlalchemy import select

from app.db import SessionLocal
from app.models import AuditEvent
from app.schemas.dto import CONTRACT_AUDIT_KINDS
from tests.conftest import b64


async def kinds_of(user) -> list[str]:
    async with SessionLocal() as db:
        rows = await db.execute(select(AuditEvent.kind).where(AuditEvent.user_id == user.id).order_by(AuditEvent.seq))
        return list(rows.scalars())


def inv(u, role="viewer"):
    return {"invitee_user_id": u.id, "wrapped_key_for_invitee": b64(b"w-" + u.id.encode()), "role": role}


async def test_share_accept_and_removal_are_recorded(register):
    owner, member, other = await register(), await register(), await register()
    case = await owner.create_case()
    for u in (member, other):
        assert (await owner.req("POST", f"/v1/cases/{case['id']}/invites", json=inv(u))).status_code == 204
        invite = (await u.req("GET", "/v1/invites")).json()[0]
        assert (await u.req("POST", f"/v1/invites/{invite['id']}/accept")).status_code == 200
    assert (await owner.req("DELETE", f"/v1/cases/{case['id']}/members/{member.id}")).status_code == 204
    assert (await other.req("DELETE", f"/v1/cases/{case['id']}/members/{other.id}")).status_code == 204

    assert await kinds_of(owner) == ["caseShared", "caseShared", "memberRemoved"]
    assert await kinds_of(member) == ["inviteAccepted", "caseAccessRevoked"]  # told that access was taken away
    assert await kinds_of(other) == ["inviteAccepted", "caseLeft"]  # left on their own: no "revoked by" row


async def test_new_kinds_are_hidden_from_the_app_audit_list(register):
    owner, member = await register(), await register()
    case = await owner.create_case()
    await owner.add_file(case["id"])  # a contract kind (fileAdded) so the list is not empty
    await owner.req("POST", f"/v1/cases/{case['id']}/invites", json=inv(member))
    assert "caseShared" in await kinds_of(owner)
    shown = {e["kind"] for e in (await owner.req("GET", "/v1/audit")).json()}
    assert shown and shown <= CONTRACT_AUDIT_KINDS and "caseShared" not in shown


async def test_chat_key_registration_and_refused_swap(register):
    a = await register()
    key = os.urandom(32)
    await a.req("PUT", "/v1/chat/identity", json={"public_key": b64(key)})
    await a.req("PUT", "/v1/chat/identity", json={"public_key": b64(key)})  # same key again: nothing new
    assert (await a.req("PUT", "/v1/chat/identity", json={"public_key": b64(os.urandom(32))})).status_code == 409
    assert await kinds_of(a) == ["chatKeyRegistered", "chatKeySwapRefused"]


async def test_session_revocation_is_recorded(client, register):
    u = await register()
    other = (await client.post("/v1/auth/login", json={"identifier": u.username, "password": u.password})).json()
    sid = next(s["id"] for s in (await u.req("GET", "/v1/account/sessions")).json() if not s["is_current"])
    assert other["session"]["access_token"]
    assert (await u.req("DELETE", f"/v1/account/sessions/{sid}")).status_code == 204
    assert (await u.req("POST", "/v1/account/sessions/revoke-others")).status_code == 204
    kinds = await kinds_of(u)
    assert "sessionRevoked" in kinds and "otherSessionsRevoked" in kinds


async def test_wrong_mfa_codes_are_recorded(client, register):
    u = await register()
    await u.req("PUT", "/v1/account/mfa", json={"enabled": True, "method": "authenticator"})
    assert (await u.req("POST", "/v1/account/mfa/confirm", json={"code": "000000"})).status_code == 400
    assert await kinds_of(u) == ["mfaCodeFailed"]


async def test_wrong_code_at_login_is_recorded(client, register, settings):
    settings.mfa_legacy_one_step = True
    u = await register()
    await u.req("PUT", "/v1/account/mfa", json={"enabled": True, "method": "authenticator"})
    ch = (await client.post("/v1/auth/login", json={"identifier": u.username, "password": u.password})).json()
    await client.post("/v1/auth/mfa/verify", json={"challenge_id": ch["mfa_challenge_id"], "code": "000000"})
    assert (await kinds_of(u)).count("mfaCodeFailed") == 1


async def test_plan_changes_are_recorded(register):
    u = await register()
    await u.req("POST", "/v1/billing/purchase", json={"plan_id": "plus_10_month"})
    await u.req("POST", "/v1/billing/cancel", json={})
    assert await kinds_of(u) == ["planPurchased", "planCancelled"]
