"""Server setup: CORS for the web app, DB URL from the plain POSTGRES_* variables."""
from app.core.config import Settings

WEB = "https://app.lo-key.org"
SECRET = "x" * 40


async def test_cors_preflight_for_web_app(client):
    r = await client.options("/v1/auth/login", headers={
        "Origin": WEB, "Access-Control-Request-Method": "POST",
        "Access-Control-Request-Headers": "authorization, content-type, x-device-name",
    })
    assert r.status_code == 200
    assert r.headers["access-control-allow-origin"] == WEB
    assert "access-control-allow-credentials" not in r.headers


async def test_cors_on_normal_and_error_replies(client):
    r = await client.get("/health", headers={"Origin": WEB})
    assert r.headers["access-control-allow-origin"] == WEB
    r = await client.get("/v1/account", headers={"Origin": WEB})  # 401 still readable by the site
    assert r.status_code == 401 and r.headers["access-control-allow-origin"] == WEB
    assert "retry-after" in r.headers["access-control-expose-headers"].lower()


async def test_cors_refuses_other_origins(client):
    r = await client.get("/health", headers={"Origin": "https://evil.example"})
    assert "access-control-allow-origin" not in r.headers


def test_database_url_from_postgres_vars(monkeypatch):
    monkeypatch.delenv("LOKEY_DATABASE_URL", raising=False)
    s = Settings(_env_file=None, secret_key=SECRET, POSTGRES_PASSWORD="p@ss/word:1")
    assert s.database_url == "postgresql+asyncpg://lokey:p%40ss%2Fword%3A1@db:5432/lokey"


def test_database_url_explicit_wins(monkeypatch):
    monkeypatch.setenv("POSTGRES_PASSWORD", "ignored")
    s = Settings(_env_file=None, secret_key=SECRET, database_url="postgresql+asyncpg://u:p@h:1/d")
    assert s.database_url == "postgresql+asyncpg://u:p@h:1/d"


def test_no_database_settings_fails(monkeypatch):
    for k in ("LOKEY_DATABASE_URL", "POSTGRES_PASSWORD"):
        monkeypatch.delenv(k, raising=False)
    try:
        Settings(_env_file=None, secret_key=SECRET)
    except ValueError as e:
        assert "POSTGRES_PASSWORD" in str(e)
    else:
        raise AssertionError("expected a config error")


def test_migrations_have_one_head():
    """Merged branches can each add a migration; two heads make `alembic upgrade head` fail at container start."""
    from pathlib import Path

    from alembic.config import Config
    from alembic.script import ScriptDirectory
    root = Path(__file__).parent.parent
    cfg = Config(str(root / "alembic.ini"))
    cfg.set_main_option("script_location", str(root / "migrations"))
    assert len(ScriptDirectory.from_config(cfg).get_heads()) == 1
