# loKEY phase-1 HTTP API (from iOS LiveBackend.swift / APIModels.swift / Docs/BACKEND_CONTRACT.md)

## Encoding
- JSON keys snake_case both ways. Enum values = raw names: AuditKind camelCase ("caseUnlocked","loginFailed"...),
  MFAMethod "authenticator|sms", SecurityLevel "standard|sensitive|critical", PlanPeriod "free|month|year",
  SubscriptionStatus "active|cancelled|expired".
- Dates ISO-8601 UTC whole seconds ("2025-01-15T10:30:00Z"); tolerate fractional seconds when parsing.
- Binary (sealed_header, recovery_wrapped_key, sealed_metadata) = standard base64 with padding.
- Nil optionals omitted, except PATCH /v1/account always sends "backup_email": null to clear.
- Empty body `{}` with application/json for restore/restoreVersion/cancel/revoke-others; trash/logout send no body.
- Unknown AuditKind values in /v1/audit are skipped silently.

## Auth
- `Authorization: Bearer <access>` on all but register/login/mfa-verify/refresh/password-reset(+confirm).
- 401 (code != mfa_invalid) -> single-flight POST /v1/auth/refresh {"refresh_token"} -> SessionDTO saved -> replay once.
  Refresh refused (401/403/mfa_invalid) -> clear session, unauthorized. Network/5xx -> keep session, rethrow.
- restoreSession: expires_at > now -> reuse; else refresh. Timeout 30s. One retry on transport error.
- Tokens stored encrypted on device (EncryptedSharedPreferences / Keystore).

## Endpoints
| M | Path | Req | Resp |
|---|---|---|---|
| POST | /v1/auth/register | {email,username,password} | SessionDTO |
| POST | /v1/auth/login | {identifier,password} | {session?, mfa_challenge_id?} |
| POST | /v1/auth/mfa/verify | {challenge_id,code} | SessionDTO |
| POST | /v1/auth/refresh | {refresh_token} | SessionDTO |
| POST | /v1/auth/logout | — | — |
| POST | /v1/auth/password-reset | {email} | — |
| POST | /v1/auth/password-reset/confirm | {email,code,new_password} | — |
| GET | /v1/account | — | AccountDTO |
| PATCH | /v1/account | {backup_email: string|null} | AccountDTO |
| PUT | /v1/account/mfa | {enabled,method} | MFASetupDTO or empty |
| GET | /v1/account/storage | — | StorageUsageDTO |
| GET | /v1/account/sessions | — | [SessionInfoDTO] |
| DELETE | /v1/account/sessions/{id} | — | — |
| POST | /v1/account/sessions/revoke-others | {} | — |
| GET | /v1/cases | — | [CaseRecordDTO] |
| POST | /v1/cases | CaseRecordDTO | CaseRecordDTO |
| PUT | /v1/cases/{id} (If-Match: <revision int>) | CaseRecordDTO | CaseRecordDTO |
| DELETE | /v1/cases/{id} | — | — |
| GET | /v1/cases/{caseId}/files | — | [FileRecordDTO] |
| GET | /v1/trash/files | — | [FileRecordDTO] |
| POST | /v1/files | FileRecordDTO | FileRecordDTO |
| PUT | /v1/files/{id} (If-Match) | FileRecordDTO | FileRecordDTO |
| PUT | /v1/files/{id}/blob | raw bytes, Content-Type application/octet-stream, X-Content-SHA256: <hex> | — |
| GET | /v1/files/{id}/blob (Accept octet-stream) | — | bytes |
| POST | /v1/files/{id}/trash | — | — |
| POST | /v1/files/{id}/restore | {} | FileRecordDTO |
| DELETE | /v1/files/{id} | — | — |
| GET | /v1/files/{id}/versions | — | [FileVersionDTO] |
| POST | /v1/files/{id}/versions | {sealed_metadata,ciphertext_size,ciphertext_sha256,expected_revision} | FileRecordDTO |
| GET | /v1/file-versions/{vid}/blob | — | bytes |
| POST | /v1/files/{id}/versions/{vid}/restore | {} | FileRecordDTO |
| GET | /v1/billing/plans | — | [PlanDTO] |
| GET | /v1/billing/subscription | — | SubscriptionDTO |
| POST | /v1/billing/purchase | {plan_id, apple_transaction?} | SubscriptionDTO |
| POST | /v1/billing/cancel | {} | SubscriptionDTO |
| GET | /v1/audit?limit=N | — | [AuditEventDTO] |
| POST | /v1/audit | {kind, case_id?} | — |

Upload flow for a new file: POST /v1/files (record) -> PUT /blob. Replace content: POST /versions -> PUT /blob.

## DTOs
- AccountDTO: id, email, username, backup_email?, mfa_enabled, created_at
- SessionDTO: access_token, refresh_token, expires_at, account
- MFASetupDTO: method, otpauth_uri?
- CaseRecordDTO: id, sealed_header(b64), recovery_wrapped_key?(b64), file_count, storage_bytes, revision, created_at, updated_at, deleted_at?
- FileRecordDTO: id, case_id, sealed_metadata(b64), ciphertext_size, ciphertext_sha256, revision, created_at, updated_at, deleted_at?
- StorageUsageDTO: used_bytes, limit_bytes, per_case[{case_id, bytes}]
- SessionInfoDTO: id, device_name, platform, app_version?, approx_location?, created_at, last_active_at, is_current
- FileVersionDTO: id, file_id, sealed_metadata, ciphertext_size, ciphertext_sha256, created_at
- PlanDTO: id, title, storage_bytes, price_minor, currency, period
- SubscriptionDTO: plan_id, status, renews_at?
- AuditEventDTO: id, kind, case_id?, device_name, ip_hint?, at
- AuditKind: login, logout, loginFailed, caseCreated, caseUnlocked, caseLocked, unlockFailed, caseDeleted, fileAdded, fileTrashed, fileRestored, keyRecovered, mfaChanged

## Errors
Envelope {code, message, retry_after_seconds?, limit_bytes?}.
400 validation(message) · 401 unauthorized · 401 mfa_invalid · 403 forbidden · 404 not_found · 409 conflict ·
413 quota_exceeded(limit_bytes) · 422 integrity_failed · 429 rate_limited(retry_after_seconds ?? 60) · other server(message).
Without a valid envelope map by status the same way (400 -> validation(""), other -> server("")).
