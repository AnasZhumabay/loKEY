# loKEY chat crypto (byte-exact with iOS Core/Chat/ChatCrypto.swift, ChatPayload.swift). Vectors: app/src/test/resources/ios_chat_vectors.json

- Identity: X25519 (raw 32-byte private/public). Android: BouncyCastle X25519Agreement / X25519PrivateKeyParameters (works on minSdk 28).
  Stored per account: secure store key "chat.identity.<accountID>". Publish via PUT /v1/chat/identity {public_key b64}; on 409 → PUT /v1/chat/identity/reset.
- Session: secret = X25519(myPriv, theirPub); lo/hi = the two public keys sorted by UNSIGNED lexicographic byte compare;
  salt = SHA-256(lo||hi); okm = HKDF-SHA256(ikm=secret, salt, info=ASCII "lokey.chat.v1", L=64); first=okm[0..32), second=okm[32..64).
  iAmLow = myPub < theirPub (unsigned): sendKey = iAmLow ? first : second; recvKey = the other. sendIndex = recvIndex = 0, skipped = {}.
- Chain step: mk = HMAC-SHA256(key=ck, msg=[0x01]) (AES key); ck' = HMAC-SHA256(key=ck, msg=[0x02]).
- Seal: n = sendIndex; step; blob = UInt32BE(n) || AES-GCM-combined(mk, plain, AAD) with random 12-byte nonce; sendKey=ck', sendIndex=n+1.
  AAD = utf8(from) || 0x00 || utf8(to) || 0x00 || UInt32BE(n)   (from = sender account id, to = recipient account id)
- Open: n from first 4 bytes; if skipped[n] exists → decrypt with it and remove; else reject n < recvIndex (replay); reject n - recvIndex > 200;
  advance chain from recvIndex to n storing skipped mks; commit state ONLY after successful decrypt; if skipped.size > 400 drop lowest indices until 200 remain.
  Guard: data.size > 32.
- Envelope DTO: {id (lowercase UUID), sender_id, recipient_id, version: 1, ciphertext b64, sent_at, expires_at = sent_at + 30 days}. Other versions → ack & drop.
- Payload JSON (plain JSONEncoder, Swift property names; nil keys omitted; v always written=1, tolerate missing on decode):
  v Int, t String (always), ttl Double?, an String?, ad b64?, k String? (null | "edit" | "del" | "react" | "theme" | "ttl"), r String?, rp String?, rt String?,
  e String?, s String?, th String?, nf Bool? (written only when true). Unknown k → treat as normal message. ttl may be 30 or 30.0.
  edit: k=edit, r=target, t=new text. del-for-everyone: k=del, r=target (receiver applies only to peer's messages).
  react: k=react, r=target, e=emoji or "" to remove (receiver removes all peer reactions on target then adds). theme: k=theme, th=id or "".
  chat timer: k=ttl, ttl=seconds or 0 (off). Reply snippet rt: deleted «Сообщение удалено», sticker «Стикер», attachment «📎 »+name, else first 80 chars.
  Attachment max 5_000_000 bytes.
- Safety number: lo/hi sorted pubkeys; d1 = SHA-256(ASCII "lokey.safety.v1" || lo || hi); d2 = SHA-256(d1); digest = d1||d2;
  12 groups g: bytes[5g,5g+5) as big-endian integer % 100000, "%05d"; separator "\n" after g%4==3 (except last), else " ".
- Invite: "lokey://add?id=<pct-encoded id>&u=<pct-encoded username>&k=<base64url-no-pad pubkey>" (URLComponents encoding; see vector invite_cyr).
  Decode: trim; scheme lokey, host add, non-empty id, u present, k → exactly 32 bytes.
- Verify QR: "lokey://verify?a=<myID>&b=<theirID>&h=<b64url-no-pad SHA-256(utf8("lokey.verify.v1|") || digitsOnly(safetyNumber))>".
  Compare: a == theirID && b == myID else wrongContact; h equal → match else mismatch; unparsable → invalid.
- Sync/ack: resend pending first; fetch limit 100 sorted by sent_at; ack permanent failures (not for me, wrong version, already seen, unknown sender
  404, session creation fail, decrypt/decode fail); do NOT ack transient (network, other lookup errors); unknown sender → create contact from server
  identity_key with verified=false. Persist ratchet state BEFORE ack.
- History (local only, no iOS byte-compat needed): AES-GCM with a device key, AAD "lokey.history|<accountId>", files under noBackupFilesDir, deleted on wipe.
