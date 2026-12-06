# Domain layer, repository and mock mode (mirror of iOS Domain/*.swift, Core/Backend/MockBackend.swift, App/AppStore.swift)

## Domain models (Kotlin data classes / enums)
- CaseIcon: document, wallet, health, home, travel, work, photo, key (titles: Документы, Финансы, Здоровье, Дом, Поездки, Работа, Фото, Ключи)
- FileKind: pdf, jpg, heic, png, video, note, password, card, other
- SecurityLevel: standard, sensitive, critical (title STANDARD/SENSITIVE/CRITICAL; tint muted/purple/warn)
- CaseHeader(name, icon, level, favorite, keyCheck); FileMetadata(name, kind, plainBytes, note?, favorite, offline, contentSha256, ocrText?)
- VaultCase(id, name, icon, level, favorite, fileCount, bytes, isUnlocked, updatedAt, isRecoverable)
- VaultFile(id, caseID, name, kind, bytes, note?, favorite, offline, createdAt, deletedAt?)
- StorageUsage(usedBytes, limitBytes, perCase[CaseStorage(caseID,name,level,bytes)]) + fraction (0..1), freeBytes
- AuditEvent(id, kind, caseName?, deviceName, at)
- NewCaseResult(vaultCase, keyString, keyFileName, keyFileData, recoveryWords[12]); ExportedKey(keyString, fileName, fileData)
- UnlockMethod: Biometrics | KeyString(s) | KeyFile(bytes); UnlockStatus(attemptsLeft, lockedUntil?)
- UploadProgress(stage: encrypting|uploading|verifying|done, fraction)
- LoginOutcome: SignedIn(account) | MfaRequired(challengeId)
- VaultError (sealed, each with Russian `message` — copy texts from iOS Domain/Models.swift): wrongKey(attemptsLeft), invalidKeyFormat,
  lockedOut(until), notUnlocked, integrityFailed(fileID), quotaExceeded(limitBytes), notAuthenticated, mfaInvalid, recoveryFailed,
  biometricsFailed, localKeyWiped, validation(String), network, server(String). Map from API errors like VaultError.from(APIError).
- DeviceSession, FileVersion(id, name, kind, bytes, createdAt, isCurrent), StoragePlan, PlanSubscription, MFAKind, MFASetup, FileSearchHit.

## VaultRepository (phase 1 methods; all suspend)
restoreSession, register, login, verifyMFA, requestPasswordReset, confirmPasswordReset, logout,
updateBackupEmail, setMFA, storageUsage, auditLog(limit),
listCases, createCase(name, icon, level), updateCase(id, name?, icon?, level?, favorite?), unlockStatus(caseID), unlockCase(id, method),
recoverCase(id, words), lockCase(id), lockAll(), exportKey(caseID), purgeCase(id),
listFiles(caseID), favoriteFiles(), addFile(caseID, name, kind, data, note?, ocrText?, progress), openFile(id), updateFile(id, name?, note?, favorite?, offline?),
moveFiles(ids, toCaseID), trashFiles(ids), listTrash(), restoreFile(id), purgeFile(id),
listVersions(fileID), replaceFileContent(fileID, data, progress), openVersion(fileID, versionID), restoreVersion(fileID, versionID),
listSessions(), revokeSession(id), revokeOtherSessions(), plans(), subscription(), purchase(planID), cancelSubscription(),
searchAll(query), searchSkippedLockedCount().
Later phases (do NOT implement now): duress, wipe policy, backup, shared cases, chat, offline snapshot cache.

## Mock backend (BuildConfig.USE_MOCKS)
- In-memory; latency 120–350 ms per call; state lost on relaunch.
- login: identifier non-empty and password ≥ 6 chars else validation "Введите логин и пароль (от 6 символов)"; password "wrong-password" -> unauthorized
  + loginFailed audit; unknown identifier auto-creates account (contains "@" -> email, else "<name>@demo.lokey"; username = part before "@");
  identifier containing "mfa" -> MFA challenge; MFA code must be "123456" else mfaInvalid.
- register: valid email, username ≥ 3, password ≥ 8, unique email.
- password reset: confirm with code "123456", new password ≥ 8, else "Неверный или просроченный код".
- setMFA: authenticator returns otpauth URI with secret JBSWY3DPEHPK3PXP issuer loKEY.
- sessions: seed "iPad Pro", "Safari · MacBook" + current "Этот телефон".
- plans: free 5 GB $0; plus_10_month 10 GB 499; pro_25_month 25 GB 999; max_120_month 120 GB 4999 (USD minor units).
- Storage limit 5 GB; quotaExceeded over limit; upload sha/size mismatch -> integrityFailed; revision mismatch -> conflict; trash auto-purge after 30 days.
- Audit: login, logout, loginFailed, mfaChanged, fileAdded, fileTrashed, fileRestored (+ caseUnlocked/unlockFailed from repository).
- Demo data (seed on first demo login, like iOS DEMO_DATA.md — read ~/Desktop/loKEY-iOS/Docs/DEMO_DATA.md for the 4 cases, their keys and files).
- Debug launch: an intent extra / build flag "demoLogin" that signs in as demo user automatically (like iOS -lokeyDemoLogin).

## App state (AppStore equivalent, a single ViewModel/state holder)
- phase: launching | onboarding | signedOut | signedIn; account; cases; storage; toast(text, isError); secondsUntilAutoLock.
- Prefs: autoLockMinutes (default 15; options 0,1,5,15), biometricsEnabled (true), language, appearance (system|light|dark), keysSaved.
- noteActivity() on every user action inside an open case; tick() every second: no open cases or minutes==0 -> null; else
  minutes*60 - elapsed; last 5 s soft haptic; at 0 -> lockAll(). Background: minutes==0 -> lock immediately; on resume lock if away ≥ minutes.
- unlock(caseID, method) -> repo.unlockCase, haptic, noteActivity, refreshCases. lockAll increments lockWave and plays staggered haptics.
- refreshCases loads cases + storage (errors ignored), then tick.
