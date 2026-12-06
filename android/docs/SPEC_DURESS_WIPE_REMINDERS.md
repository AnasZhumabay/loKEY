# Duress, wipe, reminders (iOS Core/Security, Core/Reminders, Features/Privacy/PanicSettingsView.swift, Features/Reminders/RemindersView.swift)

## Duress PIN («PIN-приманка»)
- 6 ASCII digits; reject all-same, ascending-by-1 (123456), descending-by-1 (654321): errors «PIN — ровно 6 цифр», «Слишком простой PIN. Выберите другой»;
  set: pin == repeat else «PIN не совпадают».
- Store only {salt(16 random), rounds=150_000, hash=PBKDF2-HMAC-SHA256(utf8(pin), salt, rounds, 32)} in SecureStore "duress.pin"; constant-time compare.
- Entered ONLY in the case-unlock key field: if input without "-" is exactly 6 valid digits → enterDuress(pin); on match → decoy; on no match → treat as a normal
  key attempt (counts as a failed key, same as iOS). After decoy success: success animation, then open first unlocked decoy case (else pop to root).
- Decoy (memory only, nothing persisted, real data never decrypted): cases «Рецепты» (home, standard: notes «Борщ», «Шарлотка», «Плов»), «Рабочее» (work,
  standard: notes «План на неделю», «Список встреч», PDF «Черновик отчёта»), all unlocked, created 20/29/38 days ago, updated 2/6/10 days ago; any well-formed
  key or 6-digit PIN opens a decoy case; edits in memory; synthetic audit (caseUnlocked/caseCreated, device «Этот телефон»).
  Hidden in decoy: real cases/keys/cache, chats (reset, unread 0), reminders (suspended), shared invites/backups (unavailable/empty), settings duress/wipe no-op
  (duressEnabled=false, wipe off). Nothing visible changes (no banner). Persist flag "decoy.state"="active" so restart returns to decoy; logout in decoy sets
  "exited" (restoreSession → null); a real password login clears it. Sign-out in decoy does NOT wipe real data.
- Security event POST /v1/security-events {kind: caseWiped|duressUnlock|tooManyAttempts|backupCreated|backupRestored, case_id?, at, device_name?} fire-and-forget.

## Wipe policy
- WipePolicy{enabled, maxAttempts 3…10} (off = false,5), global, SecureStore "wipe.policy". Attempts per case "case.attempts.<id>" {failures, lockedUntil} survive restart.
- Decision after each wrong key (lockEvery = 5): if enabled && failures ≥ max → WIPE; else if enabled: failures % 5 == 0 → LOCK else wrong(max - failures);
  disabled: failures ≥ 5 → LOCK else wrong(5 - failures). LOCK = 300 s + event tooManyAttempts. Reset failures on successful unlock; on lock expiry reset only if !enabled.
- WIPE: delete local case secret (biometric), reset counter, drop in-memory key/header/name/file index; event caseWiped; error localKeyWiped
  «Ключ этого кейса удалён с устройства. Кейс можно открыть ключом-файлом или по 12 словам». Server copy & 12-word recovery stay.
- Unlock screen «wiped» state: «Ключ стёрт с этого телефона» + recovery + «К списку кейсов»; caption when enabled:
  «Включено экстренное стирание: после N неверных попыток ключ этого кейса удалится с телефона.»

## PanicSettingsScreen — port PanicSettingsView.swift verbatim (DoubleBottomHero on top; cards PIN-приманка / Экстренное стирание ключа (stepper 3…10, confirm
dialog) / «Что эти режимы не умеют» bullets); «iPhone» → «телефона».

## Reminders
- DocumentReminder{id, fileId?, caseId?, caseName, fileName, kind(6: «Паспорт», «Удостоверение личности», «Водительские права», «Страховка», «Банковская карта»,
  «Другой документ»), expiresOn(date), source auto|manual, notifyDaysBefore [30,7,1], enabled}; daysLeft by calendar days.
- Stored locally only, AES-GCM encrypted file (device key), AAD "lokey.reminders.v1"; cleared on normal sign-out; suspended in decoy.
- scan(): only unlocked cases; text = name\nnote\nocr; ExpiryDateParser port (keywords «действителен до», «срок действия», "valid until", "expiry" within 45 chars
  before the date; negatives «выдан», «рожден»; range today-1y … today+30y; YYYY-MM-DD and DD.MM.YY(YY); latest match); ids "auto-<fileId>"; never overwrite manual.
- Notifications: 09:00 local on (expiry - n) for each n in notifyDaysBefore if future, max 60, id prefix "lokey.reminder."; title «loKEY», body
  «Срок документа истекает, откройте loKEY» (no names). Android: POST_NOTIFICATIONS runtime permission (API 33+), AlarmManager (inexact setAndAllowWhileIdle)
  + BroadcastReceiver posting the notification; reschedule on app start, changes, BOOT_COMPLETED.
- RemindersScreen — port RemindersView.swift verbatim incl. edit sheet («Новый срок»/«Изменить срок», chips 30/14/7/3/1) and footer
  «Напоминания хранятся только на этом телефоне в зашифрованном виде. В уведомлении нет названий документов.»
