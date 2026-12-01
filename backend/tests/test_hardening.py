"""AUDIT_03 B-01 (body limit incl. chunked) and B-07 (fail-closed config). Self-contained: no database needed."""
import re

import httpx
import pytest
from fastapi import FastAPI, Request
from pydantic import ValidationError

from app.core.bodylimit import BodyLimitMiddleware
from app.core.config import Settings

LIMIT = 1000
_STREAM = re.compile(r"^/stream$")


def _app() -> FastAPI:
    app = FastAPI()

    @app.post("/echo")
    async def echo(request: Request):
        return {"n": len(await request.body())}

    @app.put("/stream")
    async def stream(request: Request):
        return {"n": len(await request.body())}

    @app.post("/stream")
    async def stream_post(request: Request):  # same path, other method: must NOT be exempt
        return {"n": len(await request.body())}

    app.add_middleware(BodyLimitMiddleware, max_bytes=LIMIT, exempt_method="PUT", exempt_path=_STREAM)
    return app


@pytest.fixture
async def c():
    async with httpx.AsyncClient(transport=httpx.ASGITransport(app=_app()), base_url="http://t") as client:
        yield client


async def test_small_body_passes(c):
    r = await c.post("/echo", content=b"x" * LIMIT)
    assert r.status_code == 200 and r.json() == {"n": LIMIT}


async def test_content_length_over_limit_is_413(c):
    r = await c.post("/echo", content=b"x" * (LIMIT + 1))
    assert r.status_code == 413 and r.json()["code"] == "validation"


async def test_chunked_body_over_limit_is_413(c):
    """No Content-Length header (chunked): the old header-only check let this through."""
    async def body():
        for _ in range(10):
            yield b"x" * 200  # 2000 bytes in total

    req = c.build_request("POST", "/echo", content=body())
    assert "content-length" not in req.headers and req.headers["transfer-encoding"] == "chunked"
    r = await c.send(req)
    assert r.status_code == 413 and r.json()["code"] == "validation"


async def test_chunked_body_within_limit_passes(c):
    async def body():
        for _ in range(4):
            yield b"x" * 200

    r = await c.post("/echo", content=body())
    assert r.status_code == 200 and r.json() == {"n": 800}


async def test_exempt_route_only_for_its_method(c):
    big = b"x" * (LIMIT * 5)
    assert (await c.put("/stream", content=big)).status_code == 200
    assert (await c.post("/stream", content=big)).status_code == 413


# ───────── B-07: configuration ─────────

def _settings(**kw) -> Settings:
    base = dict(database_url="postgresql+asyncpg://u:p@h/db", secret_key="k" * 40, _env_file=None)
    return Settings(**{**base, **kw})


def test_env_defaults_to_prod_and_closed(monkeypatch):
    monkeypatch.delenv("LOKEY_ENV", raising=False)
    monkeypatch.delenv("LOKEY_ALLOW_TEST_PURCHASES", raising=False)
    s = _settings()
    assert s.env == "prod" and not s.is_dev and s.allow_test_purchases is False


@pytest.mark.parametrize("bad", ["production", "Prod", "staging", ""])
def test_unknown_env_is_rejected(bad, monkeypatch):
    monkeypatch.delenv("LOKEY_ENV", raising=False)
    with pytest.raises(ValidationError):
        _settings(env=bad)


@pytest.mark.parametrize("env", ["dev", "test"])
def test_test_purchases_default_on_only_in_dev_and_test(env):
    assert _settings(env=env).allow_test_purchases is True


def test_test_purchases_cannot_be_forced_on_in_prod():
    with pytest.raises(ValidationError):
        _settings(env="prod", allow_test_purchases=True)


def test_test_purchases_can_be_switched_off_in_dev():
    assert _settings(env="dev", allow_test_purchases=False).allow_test_purchases is False


def test_mfa_legacy_switch_refused_in_prod_allowed_in_dev():
    with pytest.raises(ValidationError):
        _settings(env="prod", mfa_legacy_one_step=True)
    assert _settings(env="dev", mfa_legacy_one_step=True).mfa_legacy_one_step is True
    assert _settings(env="dev").mfa_legacy_one_step is False
