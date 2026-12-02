"""AUDIT_03: B-11 (invitations), B-17 (foreign case id), B-19 (stuck replace_content), B-20 (absolute session age)."""
from datetime import UTC, datetime, timedelta

from sqlalchemy import select, update

from app.db import SessionLocal
from app.jobs import run_cleanup
from app.models import AuthSession, File, FileVersion
from tests.conftest import b64, bearer, sha


def inv(u, role="viewer"):
    return {"invitee_user_id": u.id, "wrapped_key_for_invitee": b64(b"w-" + u.id.encode()), "role": role}


# ───────── B-17 ─────────

async def test_creating_a_case_with_someone_elses_id_looks_like_any_missing_case(register):
    a, b = await register(), await register()
    case = await a.create_case()
    r = await b.req("POST", "/v1/cases", json={"id": case["id"], "sealed_header": b64(b"x"),
                                               "recovery_wrapped_key": b64(b"y")})
    assert r.status_code == 404
    # The owner's repeat POST is still an idempotent 200.
    again = await a.req("POST", "/v1/cases", json={"id": case["id"], "sealed_header": b64(b"x"),
                                                   "recovery_wrapped_key": b64(b"y")})
    assert again.status_code == 200


# ───────── B-11 ─────────

async def test_invitee_can_decline_and_owner_can_invite_again(register):
    owner, guest = await register(), await register()
    case = await owner.create_case()
    await owner.req("POST", f"/v1/cases/{case['id']}/invites", json=inv(guest))
    invite = (await guest.req("GET", "/v1/invites")).json()[0]
    assert (await guest.req("POST", f"/v1/invites/{invite['id']}/decline")).status_code == 204
    assert (await guest.req("GET", "/v1/invites")).json() == []
    assert (await guest.req("GET", f"/v1/cases/{case['id']}/wrapped-key")).status_code == 404
    assert (await guest.req("POST", f"/v1/invites/{invite['id']}/accept")).status_code == 404
    # A second decline of the same invitation is a plain 404, and the owner may invite again.
    assert (await guest.req("POST", f"/v1/invites/{invite['id']}/decline")).status_code == 404
    assert (await owner.req("POST", f"/v1/cases/{case['id']}/invites", json=inv(guest))).status_code == 204
    assert len((await guest.req("GET", "/v1/invites")).json()) == 1


async def test_only_the_invitee_can_decline_and_not_after_accepting(register):
    owner, guest, other = await register(), await register(), await register()
    case = await owner.create_case()
    await owner.req("POST", f"/v1/cases/{case['id']}/invites", json=inv(guest))
    invite = (await guest.req("GET", "/v1/invites")).json()[0]
    assert (await other.req("POST", f"/v1/invites/{invite['id']}/decline")).status_code == 404
    assert (await owner.req("POST", f"/v1/invites/{invite['id']}/decline")).status_code == 404
    assert (await guest.req("POST", f"/v1/invites/{invite['id']}/accept")).status_code == 200
    assert (await guest.req("POST", f"/v1/invites/{invite['id']}/decline")).status_code == 404  # leave instead


async def test_waiting_invitations_per_user_are_capped(register, settings):
    settings.max_pending_invites_per_user = 2
    owner, guest = await register(), await register()
    cases = [await owner.create_case() for _ in range(3)]
    for c in cases[:2]:
        assert (await owner.req("POST", f"/v1/cases/{c['id']}/invites", json=inv(guest))).status_code == 204
    over = await owner.req("POST", f"/v1/cases/{cases[2]['id']}/invites", json=inv(guest))
    assert over.status_code == 400
    # Refreshing an invitation that is already waiting does not count as a new one.
    again = await owner.req("POST", f"/v1/cases/{cases[0]['id']}/invites", json=inv(guest, "editor"))
    assert again.status_code == 204
    # Declining one frees a place.
    first = (await guest.req("GET", "/v1/invites")).json()[0]
    await guest.req("POST", f"/v1/invites/{first['id']}/decline")
    assert (await owner.req("POST", f"/v1/cases/{cases[2]['id']}/invites", json=inv(guest))).status_code == 204


async def test_members_per_case_are_capped(register, settings):
    settings.max_members_per_case = 2
    owner = await register()
    a, b, c = await register(), await register(), await register()
    case = await owner.create_case()
    assert (await owner.req("POST", f"/v1/cases/{case['id']}/invites", json=inv(a))).status_code == 204
    assert (await owner.req("POST", f"/v1/cases/{case['id']}/invites", json=inv(b))).status_code == 204
    assert (await owner.req("POST", f"/v1/cases/{case['id']}/invites", json=inv(c))).status_code == 400
    assert (await owner.req("POST", f"/v1/cases/{case['id']}/invites", json=inv(a, "editor"))).status_code == 204
    await owner.req("DELETE", f"/v1/cases/{case['id']}/members/{a.id}")
    assert (await owner.req("POST", f"/v1/cases/{case['id']}/invites", json=inv(c))).status_code == 204


# ───────── B-20 ─────────

async def test_session_ends_after_the_absolute_age_even_if_refreshed(client, register, settings):
    u = await register()
    async with SessionLocal() as db:
        await db.execute(update(AuthSession).where(AuthSession.user_id == u.id).values(
            created_at=datetime.now(UTC) - timedelta(days=settings.session_max_age_days + 1)))
        await db.commit()
    r = await client.post("/v1/auth/refresh", json={"refresh_token": u.session["refresh_token"]})
    assert r.status_code == 401
    async with SessionLocal() as db:
        assert (await db.execute(select(AuthSession).where(AuthSession.user_id == u.id))).first() is None


async def test_young_session_still_refreshes(client, register):
    u = await register()
    r = await client.post("/v1/auth/refresh", json={"refresh_token": u.session["refresh_token"]})
    assert r.status_code == 200
    assert (await client.get("/v1/account", headers=bearer(r.json()["access_token"]))).status_code == 200


async def test_cleanup_removes_sessions_past_the_absolute_age(register, settings):
    old, young = await register(), await register()
    async with SessionLocal() as db:
        await db.execute(update(AuthSession).where(AuthSession.user_id == old.id).values(
            created_at=datetime.now(UTC) - timedelta(days=settings.session_max_age_days + 1)))
        await db.commit()
    stats = await run_cleanup()
    assert stats["sessions_expired"] == 1
    async with SessionLocal() as db:
        left = set((await db.execute(select(AuthSession.user_id))).scalars())
    assert left == {young.id}


# ───────── B-19 ─────────

async def test_cleanup_restores_content_of_a_file_whose_new_upload_never_came(register, settings):
    u = await register()
    case = await u.create_case()
    f = await u.add_file(case["id"], b"version-one")
    r = await u.req("POST", f"/v1/files/{f['id']}/versions", json={
        "expected_revision": f["revision"], "sealed_metadata": b64(b"m2"), "ciphertext_size": 11,
        "ciphertext_sha256": sha(b"version-two")})
    assert r.status_code == 200
    # Not uploaded, and not old enough yet: left alone.
    assert (await run_cleanup())["stuck_replacements_reverted"] == 0
    async with SessionLocal() as db:
        await db.execute(update(File).where(File.id == f["id"]).values(
            updated_at=datetime.now(UTC) - timedelta(hours=settings.orphan_file_hours + 1)))
        await db.commit()
    assert (await run_cleanup())["stuck_replacements_reverted"] == 1
    blob = await u.req("GET", f"/v1/files/{f['id']}/blob")
    assert blob.status_code == 200 and blob.content == b"version-one"
    async with SessionLocal() as db:
        assert (await db.execute(select(FileVersion).where(FileVersion.file_id == f["id"]))).first() is None
        row = await db.get(File, f["id"])
        assert row.blob_key is not None and row.revision == f["revision"] + 2


async def test_cleanup_leaves_a_normal_replacement_alone(register, settings):
    u = await register()
    case = await u.create_case()
    f = await u.add_file(case["id"], b"one")
    await u.req("POST", f"/v1/files/{f['id']}/versions", json={
        "expected_revision": f["revision"], "sealed_metadata": b64(b"m2"), "ciphertext_size": 3,
        "ciphertext_sha256": sha(b"two")})
    up = await u.req("PUT", f"/v1/files/{f['id']}/blob", content=b"two", headers={"X-Content-SHA256": sha(b"two")})
    assert up.status_code == 204
    async with SessionLocal() as db:
        await db.execute(update(File).where(File.id == f["id"]).values(
            updated_at=datetime.now(UTC) - timedelta(hours=settings.orphan_file_hours + 1)))
        await db.commit()
    assert (await run_cleanup())["stuck_replacements_reverted"] == 0
    assert (await u.req("GET", f"/v1/files/{f['id']}/blob")).content == b"two"
