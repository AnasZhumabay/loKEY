# Encrypted backup (byte-exact with iOS Core/Backup/BackupArchive.swift, BackupServiceImpl.swift). Vector: ios_p3_vectors.json (backup_*)

Archive `.lokeybackup`:
- Header 27 bytes (also AAD prefix): "LKBK" | UInt16BE version=1 | kdf byte 1 (=PBKDF2-HMAC-SHA256) | UInt32BE rounds | salt(16).
  Parse: ≥27 bytes + magic else notABackup; version 0 → notABackup; >1 → unsupportedVersion(v); kdf≠1 → notABackup; rounds 1…10_000_000.
- key = PBKDF2-HMAC-SHA256(UTF-8(NFC(passphrase)), salt, rounds, 32). Writer rounds = 600_000 (tests may use fewer).
- Records until EOF: UInt32BE len (1…512 MiB) + AES-256-GCM combined (nonce12||ct||tag16); AAD = header(27) || UInt32BE(recordIndex).
  Record 0 = manifest JSON; records 1..N = file plaintexts in manifest.files order. Trailing garbage → warning only. Any GCM failure → wrongPassphraseOrCorrupted.
- Manifest (plain JSONEncoder, camelCase keys, ISO-8601 whole seconds; accept fractional):
  {formatVersion:1, createdAt, appVersion, device, cases:[{id,name,icon,level,favorite}],
   files:[{id,caseId,name,kind,note?,ocr?,favorite,plainBytes,sha256(hex of plaintext)}], skippedLockedCases:[names]}
- Content: only UNLOCKED cases, non-deleted files (plaintext via openFile); no keys/secrets/chats. No open case → nothingToBackUp. Decoy mode → unavailable/empty.
- Passphrase: create requires ≥10 characters (weakPassphrase «Фраза слишком короткая: нужно не менее 10 символов»); strength meter 0…4 = port of iOS
  Domain/SecurityRules.passphraseStrength (vectors: "a"→0, "Kot12345678"→2, "Очень длинная фраза 2026!"→4).
- Restore: every case created NEW with new key, name + " (из копии)" (icon, level kept; favorite not restored); file skipped if caseId unknown or plaintext sha256
  mismatch (warning «Контрольная сумма не сошлась: <name>»); report {cases, files, skipped, warnings + «Новые кейсы получили новые ключи: сохраните их заново»}.
- Destinations on Android: «Сервер» (API below), «Файл» (SAF CreateDocument / share), «Google Диск» not required — replace iOS «iCloud» with «На телефоне»
  (app-private folder filesDir/backups) to keep 3 options. File name loKEY-<yyyyMMdd-HHmmss>-<4 hex>.lokeybackup.
- Server API: GET /v1/backups → [BackupInfoDTO]; PUT /v1/backups/{id} octet-stream with headers X-LK-Info (JSON BackupInfoDTO snake_case, non-ASCII escaped \uXXXX)
  and X-LK-SHA256 (hex of whole archive); GET /v1/backups/{id}/blob; DELETE /v1/backups/{id}. Max 10 per user. BackupInfoDTO {id, created_at, size_bytes, sha256,
  device_name, app_version, format_version}.
- UI: port Features/Backup/BackupSettingsView.swift verbatim (strings in the iOS file; errors in Domain/Backup.swift).
