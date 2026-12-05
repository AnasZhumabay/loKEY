"""Settings come from environment variables prefixed with LOKEY_ (or a .env file)."""
from functools import lru_cache
from typing import Literal
from urllib.parse import quote

from pydantic import Field, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """No secret has a default: they come from the environment / .env only (see scripts/init-env.sh)."""
    model_config = SettingsConfigDict(env_prefix="LOKEY_", env_file=".env", extra="ignore")

    # Fail closed: no LOKEY_ENV means prod (no /docs, no test purchases); a typo like "production" is an error.
    env: Literal["dev", "test", "prod"] = "prod"
    # LOKEY_DATABASE_URL, contains the DB password. If it is not set, the URL is built from the plain
    # POSTGRES_* variables (the server's compose passes POSTGRES_PASSWORD, not a whole URL).
    database_url: str = ""
    postgres_user: str = Field("lokey", validation_alias="POSTGRES_USER")
    postgres_password: str | None = Field(None, validation_alias="POSTGRES_PASSWORD")
    postgres_db: str = Field("lokey", validation_alias="POSTGRES_DB")
    postgres_host: str = Field("db", validation_alias="POSTGRES_HOST")
    postgres_port: int = Field(5432, validation_alias="POSTGRES_PORT")

    # Browsers allowed to call the API (the web app is on its own domain). Comma separated
    # (LOKEY_CORS_ORIGINS); empty = no CORS. Native apps don't need it.
    cors_origins: str = "https://app.lo-key.org"

    # Server-side secret: encrypts TOTP secrets at rest. Random, 32+ chars, private.
    secret_key: str  # LOKEY_SECRET_KEY
    # Old keys, comma separated (LOKEY_SECRET_KEY_PREVIOUS). Sealed TOTP secrets made under them still open;
    # new ones always use secret_key. Drop a key from the list once nothing is sealed under it any more.
    secret_key_previous: str = ""

    # Tokens (opaque random strings, only their SHA-256 is stored)
    access_token_ttl_seconds: int = 3600  # contract: access token lives ~1 h
    refresh_token_ttl_days: int = 30
    mfa_challenge_ttl_seconds: int = 300
    # A just-rotated refresh token presented again within this time is treated as a retry after a lost
    # response (not theft). Longer = friendlier to bad networks, but a bigger window for a stolen token.
    refresh_retry_grace_seconds: int = 30
    # B-20: refresh extends a session by refresh_token_ttl_days every time, so an active session never ended.
    # After this many days from sign-in the session ends regardless and the user signs in again.
    session_max_age_days: int = 90

    # B-11: invitations. Waiting invitations addressed to one account, and members (not revoked) in one case.
    max_pending_invites_per_user: int = 20
    max_members_per_case: int = 50

    # Storage
    blob_dir: str = "./data/blobs"
    free_plan_bytes: int = 5_000_000_000  # 5 GB (decimal), same as the app's PlanDTO "free"
    max_versions_per_file: int = 20
    trash_retention_days: int = 30
    orphan_file_hours: int = 24  # file records whose blob never arrived

    # Chat
    chat_max_ciphertext_bytes: int = 8_000_000  # ~5 MB attachment + overhead (Docs/CHAT.md)
    chat_ttl_days: int = 30
    # Undelivered messages waiting in one mailbox: whole mailbox, and from a single sender.
    chat_mailbox_max_messages: int = 2000
    chat_mailbox_max_bytes: int = 400_000_000
    chat_sender_max_messages: int = 500
    chat_sender_max_bytes: int = 100_000_000
    chat_fetch_max_bytes: int = 32_000_000  # one GET /chat/messages reply

    # Background cleanup (trash, orphans, expired chat/sessions); 0 = disabled (e.g. run `python -m app.jobs` by cron)
    cleanup_interval_seconds: int = 3600

    # Email (password reset). Without smtp_host the code is only written to the server log in dev/test
    # and nothing is sent in prod.
    smtp_host: str | None = None
    smtp_port: int = 587
    smtp_user: str | None = None
    smtp_password: str | None = None  # secret: .env only
    smtp_from: str = "loKEY <no-reply@lo-key.org>"
    password_reset_ttl_minutes: int = 15

    # Requests
    max_json_body_bytes: int = 12_000_000

    # Billing: accept purchases without a verified App Store transaction (StoreKit isn't wired in the app yet)
    allow_test_purchases: bool | None = None  # default: True only in dev/test; refused in prod

    # Old one-step MFA (enable without confirming a code, disable without a code) for an app that does not
    # send `code` yet. dev/test only; refused in prod. See Docs/MFA_CONFIRMATION.md.
    mfa_legacy_one_step: bool = False

    @model_validator(mode="after")
    def _check(self) -> "Settings":
        if not self.database_url:
            if not self.postgres_password:
                raise ValueError("Set LOKEY_DATABASE_URL or POSTGRES_PASSWORD")
            self.database_url = (
                f"postgresql+asyncpg://{quote(self.postgres_user, safe='')}:{quote(self.postgres_password, safe='')}"
                f"@{self.postgres_host}:{self.postgres_port}/{quote(self.postgres_db, safe='')}"
            )
        if "[" in self.secret_key or "[" in self.database_url:
            raise ValueError("Replace the [PLACEHOLDER] values in .env (or run: sh scripts/init-env.sh)")
        if len(self.secret_key) < 32:
            raise ValueError("LOKEY_SECRET_KEY must be a random value of 32+ chars")
        if self.allow_test_purchases is None:
            self.allow_test_purchases = self.env in ("dev", "test")
        elif self.allow_test_purchases and self.env == "prod":
            raise ValueError("LOKEY_ALLOW_TEST_PURCHASES cannot be enabled when LOKEY_ENV=prod")
        if self.mfa_legacy_one_step and self.env == "prod":
            raise ValueError("LOKEY_MFA_LEGACY_ONE_STEP cannot be enabled when LOKEY_ENV=prod")
        return self

    @property
    def cors_origin_list(self) -> list[str]:
        return [o.strip().rstrip("/") for o in self.cors_origins.split(",") if o.strip()]

    @property
    def is_dev(self) -> bool:
        return self.env == "dev"


@lru_cache
def get_settings() -> Settings:
    return Settings()
