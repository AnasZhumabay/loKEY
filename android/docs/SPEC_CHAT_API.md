# loKEY chat API, domain, mock (from iOS Contract/*, Domain/Chat.swift, Core/Backend/MockChat.swift, backend/app/routers/chat.py)

## Endpoints (Bearer; snake_case; base64; ISO-8601 whole seconds)
| Method/path | Request | Response | Notes |
|---|---|---|---|
| PUT /v1/chat/identity | {public_key} (32 bytes b64) | ChatUserDTO {id, username, identity_key} | 400 len≠32; 409 different key already registered; same key idempotent |
| PUT /v1/chat/identity/reset | {public_key} | ChatUserDTO | 403 if session older than 10 min; key change drops mailbox |
| GET /v1/chat/users/{user_id} | — | ChatUserDTO | 404 unknown / no identity key (invite lookup) |
| POST /v1/chat/messages | ChatEnvelopeDTO {id, sender_id, recipient_id, version, ciphertext(b64), sent_at, expires_at?} | 204 | 403 sender≠caller; 400 empty / > 8,000,000 bytes; 404 unknown recipient; 120/min; idempotent on (sender, recipient, id); expires_at capped now+30d |
| GET /v1/chat/messages?limit= | — | [ChatEnvelopeDTO] | default 100 (1..500), oldest first, only expires_at > now, not deleted by fetch |
| POST /v1/chat/messages/ack | {ids:[...]} | 204 | deletes caller's rows; unknown ids ignored |
Sync: fetch → decrypt → apply → ack processed ids. At-least-once; dedupe by message id.
Envelope ciphertext layout: [UInt32 big-endian counter][AES-GCM combined]. (Details: SPEC_CHAT_CRYPTO.md)
Groups: not implemented (stub throws notImplemented) — skip on Android.

## Domain (Domain/Chat.swift)
- ChatContact(id, username, name, safetyNumber, verified, disappearAfter: seconds?, theme: String?, pinned)
- ChatMessageState: sending | sent | failed
- ChatAttachment(name, bytes, data?) — max 5 MB (ChatError.tooLarge)
- ChatReaction(emoji, fromMe); ChatReply(id, text, fromMe); ChatSystemLine: disappear(seconds?)
- ChatDisappearPreset: «Выкл»(null), «30 сек»(30), «5 мин»(300), «1 час»(3600), «1 день»(86400), «1 неделя»(604800); max 31 days; clamp: min 1 s, ≤31 d, null for ≤0/non-finite
- ChatSendOptions(overridesTTL, ttl, noForward) + chatDefault, ttl(x, noForward)
- ChatVerifyOutcome: match | mismatch | wrongContact | invalid
- ChatMessage(id, contactID, fromMe, text, attachment?, at, state, expiresAt?, sticker?, reply?, reactions[], edited, deleted, counter?, cipherBytes, ttl?, noForward, system?); canForward = !noForward && !deleted && system==null
- ChatThread(contact, last?, unread); ChatInvite(userID, username, publicKey, string "lokey://add?...")
- ChatError (Russian messages, copy from iOS): notReady, invalidInvite, selfInvite, alreadyAdded, unknownContact, tooLarge, cannotEdit, notImplemented, server(text)

## ChatRepository
configure(accountID, username, historyStore?) — prepare keys, publish identity; reset(); myInvite(); demoInvite() (mock only);
addContact(invite); threads(); contact(id); messages(contactID); sync(): Int; markRead(contactID);
send(text, attachment?, sticker?, replyTo?, options, to); edit(messageID, text, contactID) (own text ≤15 min);
delete(messageID, forEveryone, contactID); react(messageID, emoji?, contactID); setTheme; setPinned; setDisappear(seconds?);
markVerified; clearHistory; removeContact; unreadTotal; expireDue(now): Int; messageShown(ids, contactID) (starts incoming TTL);
verificationQR(contactID) → "lokey://verify?a=&b=&h="; verify(scanned, contactID) → ChatVerifyOutcome.

## Mock chat
- Demo bot id "bot-alisa", username "alisa_demo", display name «Алиса», identity key generated per launch; added via demoInvite().
- Any message to the bot → reply after 1400 ms (bot really decrypts; control payloads with k != null are not answered).
- On even reply index the bot first sends a reaction {k:"react", r:<user msg id>, e:"❤️"}.
- Sticker in → reply sticker "heart" with empty text. Otherwise replies[replyIndex % 5]:
  0 «Привет! Я демо-собеседница loKEY. Всё, что ты пишешь, шифруется на твоём телефоне.»
  1 «Сервер видит только набор байтов. Прочитать сообщение могу только я, потому что у меня есть общий ключ с тобой.»
  2 «Хочешь проверить, что нас никто не подслушивает? Открой «Код безопасности» в меню чата и сверь цифры со мной.»
  3 «Можешь включить исчезающие сообщения: тогда они удалятся у обоих через выбранное время.»
  4 «Файлы из кейсов тоже можно отправлять прямо отсюда. Они шифруются тем же ключом.»
- Mock should be wire-faithful where cheap (409 on different key, dedupe by (sender, recipient, id), filter expired).
