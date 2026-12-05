"""Auth, MFA, refresh rotation, sessions, account."""
import re
from datetime import UTC, datetime, timedelta
from urllib.parse import parse_qs, urlparse

import pyotp
import pytest

from app.core.ratelimit import limiter
from app.services import mfa as mfa_service
from tests.conftest import bearer

DATE = re.compile(r"^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\dZ$")


async def test_register_returns_session_in_contract_format(register):
    u = await register("anna")
    s = u.session
    assert DATE.match(s["expires_at"]) and DATE.match(s["account"]["created_at"])
    assert s["account"]["mfa_enabled"] is False and s["account"]["username"] == "anna"
    assert s["access_token"] != s["refresh_token"]


async def test_register_validation_messages(client, register):
    await register("taken")
    cases = [
        ({"email": "bad", "username": "ok_name", "password": "12345678"}, "Введите корректный email"),
        ({"email": "a@b.co", "username": "ab", "password": "12345678"}, "Имя пользователя — минимум 3 символа"),
        ({"email": "a@b.co", "username": "ok_name", "password": "1234567"}, "Пароль — минимум 8 символов"),
        ({"email": "TAKEN@example.com", "username": "other", "password": "12345678"}, "Этот email уже зарегистрирован"),
        ({"email": "new@example.com", "username": "TaKeN", "password": "12345678"}, "Это имя пользователя уже занято"),
    ]
    for body, msg in cases:
        r = await client.post("/v1/auth/register", json=body)
        assert r.status_code == 400 and r.json() == {"code": "validation", "message": msg}, (body, r.text)


async def test_login_by_email_or_username_case_insensitive(client, register):
    u = await register("Boris")
    for ident in ("boris", "BORIS@EXAMPLE.COM", " Boris "):
        r = await client.post("/v1/auth/login", json={"identifier": ident, "password": u.password})
        assert r.status_code == 200 and set(r.json()) == {"session"}, r.text


async def test_wrong_password_is_401_and_logged(client, register):
    u = await register()
    r = await client.post("/v1/auth/login", json={"identifier": u.username, "password": "nope-nope"})
    assert r.status_code == 401 and r.json()["code"] == "unauthorized"
    r = await client.post("/v1/auth/login", json={"identifier": "ghost", "password": "nope-nope"})
    assert r.status_code == 401  # unknown user looks the same
    kinds = [e["kind"] for e in (await u.req("GET", "/v1/audit")).json()]
    assert "loginFailed" in kinds


async def test_bruteforce_is_rate_limited(client, register):
    u = await register()
    for _ in range(10):
        await client.post("/v1/auth/login", json={"identifier": u.username, "password": "bad-guess!"})
    r = await client.post("/v1/auth/login", json={"identifier": u.username, "password": u.password})
    assert r.status_code == 429 and r.json()["retry_after_seconds"] > 0 and "retry-after" in r.headers


@pytest.fixture
def auth_time(monkeypatch):
    """Shiftable clock for the auth router (refresh grace window)."""
    class T:
        offset = timedelta(0)

        def advance(self, seconds):
            self.offset += timedelta(seconds=seconds)
    t = T()
    real = datetime.now
    monkeypatch.setattr("app.routers.auth.utcnow", lambda: real(UTC).replace(microsecond=0) + t.offset)
    return t


async def test_refresh_rotates_and_detects_reuse(client, register, auth_time, settings):
    u = await register()
    old = u.session
    r = await client.post("/v1/auth/refresh", json={"refresh_token": old["refresh_token"]})
    assert r.status_code == 200
    new = r.json()
    assert new["refresh_token"] != old["refresh_token"] and new["access_token"] != old["access_token"]
    assert (await client.get("/v1/account", headers=bearer(old["access_token"]))).status_code == 401
    assert (await client.get("/v1/account", headers=bearer(new["access_token"]))).status_code == 200
    # The old refresh token comes back long after rotation (stolen copy): the whole session dies.
    auth_time.advance(settings.refresh_retry_grace_seconds + 1)
    assert (await client.post("/v1/auth/refresh", json={"refresh_token": old["refresh_token"]})).status_code == 401
    assert (await client.get("/v1/account", headers=bearer(new["access_token"]))).status_code == 401


async def test_refresh_retry_after_lost_response_is_not_theft(client, register, auth_time, settings):
    """B-09: the app never saw the reply to the first refresh and sends the same token again."""
    u = await register()
    old = u.session
    first = (await client.post("/v1/auth/refresh", json={"refresh_token": old["refresh_token"]})).json()  # lost
    auth_time.advance(5)
    retry = await client.post("/v1/auth/refresh", json={"refresh_token": old["refresh_token"]})
    assert retry.status_code == 200
    second = retry.json()
    assert second["refresh_token"] not in (old["refresh_token"], first["refresh_token"])
    assert (await client.get("/v1/account", headers=bearer(second["access_token"]))).status_code == 200
    # The tokens from the lost reply are dead, but their reuse is not treated as an attack on the session.
    assert (await client.post("/v1/auth/refresh", json={"refresh_token": first["refresh_token"]})).status_code == 401
    assert (await client.get("/v1/account", headers=bearer(second["access_token"]))).status_code == 200
    # The grace window is measured from the original rotation, retries do not extend it.
    auth_time.advance(settings.refresh_retry_grace_seconds)
    assert (await client.post("/v1/auth/refresh", json={"refresh_token": old["refresh_token"]})).status_code == 401
    assert (await client.get("/v1/account", headers=bearer(second["access_token"]))).status_code == 401
    assert (await client.post("/v1/auth/refresh", json={"refresh_token": second["refresh_token"]})).status_code == 401


async def test_strangers_failed_logins_do_not_lock_the_owner_out(client, register):
    """B-04: the strict limit is per (account, IP): failing from another address leaves the owner's IP alone."""
    import httpx

    from app.main import create_app
    u = await register()
    stranger = httpx.AsyncClient(transport=httpx.ASGITransport(app=create_app(), client=("203.0.113.9", 5555)),
                                 base_url="http://test")
    async with stranger:
        for _ in range(10):
            await stranger.post("/v1/auth/login", json={"identifier": u.username, "password": "bad-guess!"})
        locked = await stranger.post("/v1/auth/login", json={"identifier": u.username, "password": u.password})
        assert locked.status_code == 429  # the stranger's own address is locked
    ok = await client.post("/v1/auth/login", json={"identifier": u.username, "password": u.password})
    assert ok.status_code == 200 and "session" in ok.json()


async def test_guessing_spread_over_many_ips_hits_the_account_cap(client, register, monkeypatch):
    import httpx

    from app.main import create_app
    from app.routers import auth as auth_router
    monkeypatch.setattr(auth_router, "LOGIN_FAILS_ANY_IP", 6)
    u = await register()
    app = create_app()
    for i in range(6):  # each address stays well under its own limit
        async with httpx.AsyncClient(transport=httpx.ASGITransport(app=app, client=(f"198.51.100.{i}", 1)),
                                     base_url="http://test") as c:
            assert (await c.post("/v1/auth/login", json={"identifier": u.username, "password": "no-no-no!"})
                    ).status_code == 401
    r = await client.post("/v1/auth/login", json={"identifier": u.username, "password": u.password})
    assert r.status_code == 429


async def test_expired_access_token_is_401(client, register, settings):
    settings.access_token_ttl_seconds = -1
    u = await register()
    assert (await u.req("GET", "/v1/account")).status_code == 401


async def test_logout_and_sessions(client, register):
    u = await register(**{"User-Agent": "loKEY/12 CFNetwork/1568.100.1 Darwin/24.0.0"})
    r = await client.post("/v1/auth/login", json={"identifier": u.username, "password": u.password},
                          headers={"User-Agent": "python-httpx/0.28"})
    second = r.json()["session"]["access_token"]
    sessions = (await u.req("GET", "/v1/account/sessions")).json()
    assert len(sessions) == 2 and sum(s["is_current"] for s in sessions) == 1
    me = next(s for s in sessions if s["is_current"])
    assert (me["device_name"], me["platform"], me["app_version"]) == ("iPhone", "ios", "12")

    other = next(s for s in sessions if not s["is_current"])
    assert (await u.req("DELETE", f"/v1/account/sessions/{other['id']}")).status_code == 204
    assert (await client.get("/v1/account", headers=bearer(second))).status_code == 401
    assert (await u.req("DELETE", "/v1/account/sessions/nope")).status_code == 404

    assert (await u.req("POST", "/v1/auth/logout")).status_code == 204
    assert (await u.req("GET", "/v1/account")).status_code == 401


async def test_revoke_others_keeps_current(client, register):
    u = await register()
    other = (await client.post("/v1/auth/login", json={"identifier": u.username, "password": u.password})).json()
    assert (await u.req("POST", "/v1/account/sessions/revoke-others")).status_code == 204
    assert (await client.get("/v1/account", headers=bearer(other["session"]["access_token"]))).status_code == 401
    assert (await u.req("GET", "/v1/account")).status_code == 200


def _totp_from(uri: str) -> pyotp.TOTP:
    return pyotp.TOTP(parse_qs(urlparse(uri).query)["secret"][0])


class _Clock:
    """Frozen time for the TOTP code (one 30 s step per tick), so codes never straddle a real step boundary."""

    def __init__(self):
        self.t = datetime(2030, 1, 1, 0, 0, 0, tzinfo=UTC)

    def now(self):
        return self.t

    def tick(self, seconds: int = 30):
        self.t += timedelta(seconds=seconds)


@pytest.fixture
def clock(monkeypatch):
    c = _Clock()
    monkeypatch.setattr("app.services.mfa.utcnow", c.now)
    return c


async def _setup_mfa(u):
    r = await u.req("PUT", "/v1/account/mfa", json={"enabled": True, "method": "authenticator"})
    assert r.status_code == 200, r.text
    return _totp_from(r.json()["otpauth_uri"])


async def _enable_mfa(u, clock):
    """Both steps: PUT /mfa (pending secret) and POST /mfa/confirm with a valid code."""
    totp = await _setup_mfa(u)
    r = await u.req("POST", "/v1/account/mfa/confirm", json={"code": totp.at(clock.t)})
    assert r.status_code == 200 and r.json()["mfa_enabled"] is True, r.text
    return totp


async def test_mfa_full_flow(client, register, clock):
    u = await register()
    assert (await u.req("PUT", "/v1/account/mfa", json={"enabled": True, "method": "sms"})).status_code == 400
    r = await u.req("PUT", "/v1/account/mfa", json={"enabled": True, "method": "authenticator"})
    assert r.status_code == 200 and r.json()["method"] == "authenticator"
    assert r.json()["otpauth_uri"].startswith("otpauth://totp/loKEY:")
    totp = _totp_from(r.json()["otpauth_uri"])

    # Pending: the secret exists but MFA is not on until a code from it is confirmed.
    assert (await u.req("GET", "/v1/account")).json()["mfa_enabled"] is False
    login = {"identifier": u.username, "password": u.password}
    assert set((await client.post("/v1/auth/login", json=login)).json()) == {"session"}
    wrong = await u.req("POST", "/v1/account/mfa/confirm", json={"code": "000000"})
    assert wrong.status_code == 400
    assert (await u.req("GET", "/v1/account")).json()["mfa_enabled"] is False
    ok = await u.req("POST", "/v1/account/mfa/confirm", json={"code": totp.at(clock.t)})
    assert ok.status_code == 200 and ok.json()["mfa_enabled"] is True
    assert (await u.req("GET", "/v1/account")).json()["mfa_enabled"] is True
    assert (await u.req("PUT", "/v1/account/mfa", json={"enabled": True})).status_code == 409  # no silent re-key

    clock.tick()
    ch = (await client.post("/v1/auth/login", json=login)).json()
    assert set(ch) == {"mfa_challenge_id"}
    bad = await client.post("/v1/auth/mfa/verify", json={"challenge_id": ch["mfa_challenge_id"], "code": "000000"})
    assert bad.status_code == 401 and bad.json()["code"] == "mfa_invalid"
    code = totp.at(clock.t)
    ok = await client.post("/v1/auth/mfa/verify", json={"challenge_id": ch["mfa_challenge_id"], "code": code})
    assert ok.status_code == 200 and ok.json()["account"]["mfa_enabled"] is True
    # The challenge is single-use, and the same code can't be replayed on a new challenge.
    again = await client.post("/v1/auth/mfa/verify", json={"challenge_id": ch["mfa_challenge_id"], "code": code})
    assert again.status_code == 401 and again.json()["code"] == "unauthorized"
    ch2 = (await client.post("/v1/auth/login", json=login)).json()["mfa_challenge_id"]
    replay = await client.post("/v1/auth/mfa/verify", json={"challenge_id": ch2, "code": code})
    assert replay.json()["code"] == "mfa_invalid"

    # Disabling needs a fresh valid code: the access token alone is not enough.
    no_code = await u.req("PUT", "/v1/account/mfa", json={"enabled": False, "method": "authenticator"})
    assert no_code.status_code == 400
    bad_code = await u.req("PUT", "/v1/account/mfa", json={"enabled": False, "code": "000000"})
    assert bad_code.status_code == 400
    assert (await u.req("GET", "/v1/account")).json()["mfa_enabled"] is True
    clock.tick()
    off = {"enabled": False, "method": "authenticator", "code": totp.at(clock.t)}
    r = await u.req("PUT", "/v1/account/mfa", json=off)
    assert r.status_code == 204 and r.content == b""
    assert set((await client.post("/v1/auth/login", json=login)).json()) == {"session"}
    kinds = [e["kind"] for e in (await u.req("GET", "/v1/audit")).json()]
    assert kinds.count("mfaChanged") == 2  # confirm + disable


async def test_mfa_confirm_without_setup_is_refused(register):
    u = await register()
    r = await u.req("POST", "/v1/account/mfa/confirm", json={"code": "123456"})
    assert r.status_code == 400
    assert (await u.req("GET", "/v1/account")).json()["mfa_enabled"] is False


async def test_pending_setup_can_be_cancelled_without_code(register):
    u = await register()
    await _setup_mfa(u)
    r = await u.req("PUT", "/v1/account/mfa", json={"enabled": False})
    assert r.status_code == 204
    assert [e["kind"] for e in (await u.req("GET", "/v1/audit")).json()].count("mfaChanged") == 0


async def test_mfa_challenge_dies_after_5_wrong_codes(client, register, clock):
    u = await register()
    await _enable_mfa(u, clock)
    ch = (await client.post("/v1/auth/login", json={"identifier": u.username, "password": u.password})).json()
    for _ in range(5):
        await client.post("/v1/auth/mfa/verify", json={"challenge_id": ch["mfa_challenge_id"], "code": "111111"})
    r = await client.post("/v1/auth/mfa/verify", json={"challenge_id": ch["mfa_challenge_id"], "code": "111111"})
    assert r.status_code == 401 and r.json()["code"] == "unauthorized"


async def test_mfa_failures_are_limited_per_user_across_challenges(client, register, clock):
    """B-03: fresh challenges (each with its own 5 tries) must not give unlimited guesses."""
    u = await register()
    totp = await _enable_mfa(u, clock)
    clock.tick()
    login = {"identifier": u.username, "password": u.password}
    spare = (await client.post("/v1/auth/login", json=login)).json()["mfa_challenge_id"]
    guesses = 0
    while guesses < mfa_service.MFA_FAILS:
        ch = (await client.post("/v1/auth/login", json=login)).json()["mfa_challenge_id"]
        for _ in range(5):
            r = await client.post("/v1/auth/mfa/verify", json={"challenge_id": ch, "code": "111111"})
            assert r.status_code == 401
            guesses += 1
    # Locked: no new challenge even with the right password, and a correct code on an old challenge is refused.
    r = await client.post("/v1/auth/login", json=login)
    assert r.status_code == 429 and r.json()["code"] == "rate_limited"
    r = await client.post("/v1/auth/mfa/verify", json={"challenge_id": spare, "code": totp.at(clock.t)})
    assert r.status_code == 429
    # The same lock covers disabling MFA with a stolen access token.
    r = await u.req("PUT", "/v1/account/mfa", json={"enabled": False, "code": totp.at(clock.t)})
    assert r.status_code == 429
    limiter.clear()  # the window passed
    ok = await client.post("/v1/auth/login", json=login)
    assert set(ok.json()) == {"mfa_challenge_id"}


async def test_mfa_legacy_one_step_switch(client, register, settings):
    """Dev/test only switch for an app that does not send codes yet (Docs/MFA_CONFIRMATION.md)."""
    settings.mfa_legacy_one_step = True
    u = await register()
    await _setup_mfa(u)
    assert (await u.req("GET", "/v1/account")).json()["mfa_enabled"] is True
    r = await u.req("PUT", "/v1/account/mfa", json={"enabled": False, "method": "authenticator"})
    assert r.status_code == 204


async def test_backup_email_set_and_clear(register):
    u = await register()
    r = await u.req("PATCH", "/v1/account", json={"backup_email": "spare@example.com"})
    assert r.json()["backup_email"] == "spare@example.com"
    assert (await u.req("PATCH", "/v1/account", json={})).json()["backup_email"] == "spare@example.com"
    assert (await u.req("PATCH", "/v1/account", json={"backup_email": None})).json()["backup_email"] is None
    assert (await u.req("PATCH", "/v1/account", json={"backup_email": "nope"})).status_code == 400


async def test_password_reset_never_reveals_accounts(client, register):
    u = await register()
    for email in (u.email, "nobody@example.com"):
        assert (await client.post("/v1/auth/password-reset", json={"email": email})).status_code == 204


async def test_bearer_required_everywhere(client):
    for method, path in [("GET", "/v1/cases"), ("POST", "/v1/auth/logout"), ("GET", "/v1/backups"),
                         ("GET", "/v1/chat/messages"), ("POST", "/v1/security-events")]:
        r = await client.request(method, path, headers={"Authorization": "Basic abc"})
        assert r.status_code == 401 and r.json()["code"] == "unauthorized", path


async def test_password_reset_flow(client, register, caplog):
    import logging
    import re
    caplog.set_level(logging.WARNING, logger="lokey.mail")
    u = await register()
    email = (await u.req("GET", "/v1/account")).json()["email"]
    assert (await client.post("/v1/auth/password-reset", json={"email": "nobody@example.com"})).status_code == 204
    assert (await client.post("/v1/auth/password-reset", json={"email": email})).status_code == 204
    code = re.search(r"Ваш код: (\d{6})", caplog.text).group(1)
    bad = {"email": email, "code": "000000" if code != "000000" else "111111", "new_password": "newpassword1"}
    assert (await client.post("/v1/auth/password-reset/confirm", json=bad)).status_code == 400
    ok = {"email": email, "code": code, "new_password": "newpassword1"}
    assert (await client.post("/v1/auth/password-reset/confirm", json=ok)).status_code == 204
    assert (await client.post("/v1/auth/password-reset/confirm", json=ok)).status_code == 400  # one-time
    assert (await u.req("GET", "/v1/account")).status_code == 401  # old sessions revoked
    r = await client.post("/v1/auth/login", json={"identifier": email, "password": "newpassword1"})
    assert r.status_code == 200
