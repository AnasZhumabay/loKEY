# loKEY crypto spec (must be byte-exact with iOS)

Source of truth: ~/Desktop/loKEY-iOS/loKEY/Core/Crypto/{CryptoService,KeyFormat,RecoveryWords,KeyStore}.swift,
Core/Repository/VaultRepositoryImpl.swift. Test vectors produced by the real iOS code: app/src/test/resources/ios_vectors.json
(generator: docs/ios_vectors_generator.swift). Android unit tests MUST reproduce every vector.

## AES-256-GCM (everything)
- Combined blob = nonce(12) || ciphertext || tag(16). No magic, no version byte. Overhead 28 bytes.
- Random 12-byte nonce. **No AAD anywhere** (empty AAD). Do not "improve" this.

## Case secret / case key
- Secret: 20 random bytes.
- caseKey = HKDF-SHA256(ikm = secret, salt = empty (RFC5869 zero-length salt => HMAC key of 32 zero bytes), info = UTF8("lokey.case.v1"), L = 32).
- keyCheck = lowercase hex SHA-256( UTF8("lokey.check") || caseKey(32) ). Stored in CaseHeader.key_check.

## Key string
- Crockford Base32 alphabet "0123456789ABCDEFGHJKMNPQRSTVWXYZ", MSB-first 5-bit packing of the 20-byte secret -> 32 chars,
  8 groups of 4 joined by "-". Uppercase. No checksum.
- Parse: uppercase, strip whitespace and "-", map O->0, I->1, L->1, require exactly 32 chars, decode to 20 bytes; else invalidKeyFormat.

## .key file
- JSON, sorted keys, no pretty print: {"case":"<caseID>","key":"<formatted key>","v":1}. Parse requires v==1.
- Filename: "loKEY-" + slug + ".key"; slug: keep Unicode letters/digits (Cyrillic kept), every other char -> "-"; empty -> "key".
  Vector: name "Мои документы 2026!" -> "loKEY-Мои-документы-2026-.key".
- caseID = random UUID, lowercase string.

## 12-word recovery phrase
- Wordlist: 256 Russian words, exactly as docs/ios_RecoveryWords.swift (copy the list verbatim, same order).
- Generate: 12 independent random bytes, each -> word[index]. Words do NOT encode the secret; they are a password.
- Normalize: split on whitespace, NFC, lowercase, "ё"->"е", NFC; join with single space; UTF-8 => PBKDF2 password.

## Wrapped secret (CaseRecordDTO.recovery_wrapped_key, server-side)
- Layout: salt(16) || rounds(UInt32 big-endian) || AES-GCM(KEK, secret) => 68 bytes.
- KEK = PBKDF2-HMAC-SHA256(password = normalized phrase, salt, rounds, 32 bytes), used directly as AES key.
- New wraps use 600_000 rounds (tests may use fewer). Unwrap: require count > 48 and rounds in 1_000...5_000_000, use stored rounds.

## Sealed case header (CaseRecordDTO.sealed_header)
- AES-GCM with the per-ACCOUNT vault key (32 random bytes kept only on the device, never sent to the server;
  iOS keychain name "vault.key.<accountID>"; Android: Android Keystore-wrapped / EncryptedSharedPreferences, same naming).
- Plaintext JSON (snake_case, sorted keys): {"favorite":bool,"icon":"<CaseIcon>","key_check":"hex","level":"standard|sensitive|critical","name":"..."}.
- If the header cannot be opened (case created on another device): show name "Кейс с другого устройства", icon key, level standard;
  unlocking such a case fails with "Кейс создан на другом устройстве" (same as iOS).

## Files
- content blob = AES-GCM(caseKey, plaintext); ciphertext_sha256 = lowercase hex SHA-256(blob).
- sealed_metadata = AES-GCM(caseKey, JSON FileMetadata) with keys sorted, snake_case, nil fields omitted:
  {"content_sha256","favorite","kind","name","note"?,"ocr_text"?,"offline","plain_bytes"}.
- Read order: sha256(blob) == ciphertext_sha256 -> open -> sha256(plain) == content_sha256, else integrityFailed.
- Versions use the same case key. Moving files re-seals content+metadata with the target case key.
- Decrypted content lives only in memory (never write plaintext to disk / cache / prefs).

## Unlock attempts
- Wrong key -> attempts counter per case; after 5 wrong attempts lock the case for 5 minutes (iOS maxAttempts / lockoutSeconds in
  VaultRepositoryImpl). Wrong .key file of another case -> invalidKeyFormat without counting. Audit "unlockFailed".
