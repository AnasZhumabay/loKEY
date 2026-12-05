"""/v1/chat — the "post office": identity keys and an encrypted mailbox per user.

The server sees only who → whom, when and size; `ciphertext` is never parsed.
"""
from datetime import timedelta

from fastapi import APIRouter, Query, Request, Response
from sqlalchemy import delete, func, select
from sqlalchemy.dialects.postgresql import insert

from app.core.config import get_settings
from app.core.errors import Conflict, Forbidden, NotFound, RateLimited, ValidationFailed
from app.core.ratelimit import limiter
from app.deps import DB, CurrentAuth
from app.models import ChatMessage, User
from app.routers.account import _require_code, _require_password
from app.schemas.dto import AckRequest, ChatEnvelopeDTO, ChatUserDTO, IdentityRequest, ResetIdentityRequest
from app.schemas.types import utcnow
from app.services import audit

router = APIRouter(prefix="/v1/chat", tags=["chat"])

SENDS_PER_MINUTE = 120


def chat_user(u: User) -> ChatUserDTO:
    return ChatUserDTO(id=u.id, username=u.username, identity_key=u.chat_identity_key)


@router.put("/identity", response_model=ChatUserDTO)
async def register_identity(body: IdentityRequest, auth: CurrentAuth, request: Request, db: DB):
    """Publish the X25519 public key. Same key again = OK. A *different* key is refused:
    silently swapping keys would let the server (or a thief) impersonate the user."""
    if len(body.public_key) != 32:
        raise ValidationFailed("Публичный ключ должен быть ровно 32 байта")
    user = await db.get(User, auth.user.id, with_for_update=True)
    if user.chat_identity_key is None:
        user.chat_identity_key = body.public_key
        audit.record_request(db, auth, request, "chatKeyRegistered")
        await db.commit()
    elif user.chat_identity_key != body.public_key:
        audit.record_request(db, auth, request, "chatKeySwapRefused")  # worth a trail: stolen token or a reinstall
        await db.commit()
        raise Conflict("Ключ чата уже зарегистрирован для этого аккаунта")
    return chat_user(user)


RESET_FRESH_LOGIN = timedelta(minutes=10)
RESETS_PER_HOUR = 3


@router.put("/identity/reset", response_model=ChatUserDTO)
async def reset_identity_fresh_login(body: IdentityRequest, request: Request, auth: CurrentAuth, db: DB):
    """Replace the chat key after a reinstall / new device (contract 1.4.0, additive).

    Allowed only for a session created in the last 10 minutes, i.e. right after a full login
    (password + MFA if enabled). A stolen long-lived token can't swap the key. Mail addressed to
    the old key can't be decrypted any more, so it is dropped. Contacts notice the new key through
    the safety number."""
    if len(body.public_key) != 32:
        raise ValidationFailed("Публичный ключ должен быть ровно 32 байта")
    if utcnow() - auth.session.created_at > RESET_FRESH_LOGIN:
        raise Forbidden("Для смены ключа чата войдите в аккаунт заново")
    limiter.check(f"chat-reset:{auth.user.id}", RESETS_PER_HOUR, 3600)
    user = await db.get(User, auth.user.id, with_for_update=True)
    if user.chat_identity_key != body.public_key:
        user.chat_identity_key = body.public_key
        await db.execute(delete(ChatMessage).where(ChatMessage.recipient_id == user.id))
        audit.record_request(db, auth, request, "chatKeyReset")
        limiter.add(f"chat-reset:{auth.user.id}")
    await db.commit()
    return chat_user(user)


@router.post("/identity/reset", response_model=ChatUserDTO)
async def reset_identity(body: ResetIdentityRequest, request: Request, auth: CurrentAuth, db: DB):
    """P3: replace the chat identity key (after a reinstall, when the old private key is gone).

    A plain PUT with another key stays refused (409): a stolen token must not be able to swap the key. A reset needs
    the account password and, with MFA on, a fresh TOTP code. Contacts see the changed key at their next
    `GET /chat/users/{id}` (the app pins keys, so a change makes the contact "unverified" there). Messages still
    waiting in this user's mailbox were encrypted for the old key and can never be opened any more: they are dropped.
    """
    if len(body.public_key) != 32:
        raise ValidationFailed("Публичный ключ должен быть ровно 32 байта")
    limiter.check(f"chat-reset:{auth.user.id}", RESETS_PER_HOUR, 3600)  # counts only real changes (below)
    user = await db.get(User, auth.user.id, with_for_update=True)
    await _require_password(db, auth, request, user, body.password)
    if user.mfa_enabled:
        await _require_code(db, auth, request, user, body.code)
    if user.chat_identity_key is None:
        raise ValidationFailed("Ключ чата ещё не зарегистрирован: используйте PUT /v1/chat/identity")
    if user.chat_identity_key != body.public_key:
        user.chat_identity_key = body.public_key
        await db.execute(delete(ChatMessage).where(ChatMessage.recipient_id == user.id))
        audit.record_request(db, auth, request, "chatKeyReset")
        limiter.add(f"chat-reset:{auth.user.id}")
    await db.commit()
    return chat_user(user)


@router.get("/users/{user_id}", response_model=ChatUserDTO)
async def find_user(user_id: str, auth: CurrentAuth, db: DB):
    u = await db.get(User, user_id)
    if u is None or u.chat_identity_key is None:
        raise NotFound()
    return chat_user(u)


async def check_mailbox_room(db, sender_id: str, recipient_id: str, id: str, size: int, now) -> None:
    """Refuse a message that would overfill the recipient's mailbox (AUDIT_03 B-05).

    Two caps over live (unexpired, un-acked) rows: the whole mailbox, and what one sender may have
    waiting there, so a single sender can't crowd everybody else out. A repeat of an already stored
    message (idempotent retry) is always fine. Concurrent sends can overshoot by a few messages.
    """
    s = get_settings()
    dup = (await db.execute(select(ChatMessage.seq).where(
        ChatMessage.sender_id == sender_id, ChatMessage.recipient_id == recipient_id, ChatMessage.id == id
    ))).first()
    if dup is not None:
        return
    live = (ChatMessage.recipient_id == recipient_id, ChatMessage.expires_at > now)
    count_bytes = (func.count(), func.coalesce(func.sum(func.length(ChatMessage.ciphertext)), 0))
    total_n, total_b = (await db.execute(select(*count_bytes).where(*live))).one()
    own_n, own_b = (await db.execute(select(*count_bytes).where(*live, ChatMessage.sender_id == sender_id))).one()
    if (total_n + 1 > s.chat_mailbox_max_messages or total_b + size > s.chat_mailbox_max_bytes
            or own_n + 1 > s.chat_sender_max_messages or own_b + size > s.chat_sender_max_bytes):
        raise RateLimited(3600, "Почтовый ящик получателя переполнен, попробуйте позже")


async def enqueue(db, *, id: str, sender_id: str, recipient_id: str, version: int, ciphertext: bytes,
                  sent_at, expires_at) -> None:
    """Insert one mailbox row; a repeat of (sender, recipient, id) is silently ignored (idempotent send)."""
    s = get_settings()
    now = utcnow()
    await check_mailbox_room(db, sender_id, recipient_id, id, len(ciphertext), now)
    max_exp = now + timedelta(days=s.chat_ttl_days)
    exp = min(expires_at, max_exp) if expires_at else max_exp
    await db.execute(insert(ChatMessage).values(
        id=id, sender_id=sender_id, recipient_id=recipient_id, version=version, ciphertext=ciphertext,
        sent_at=sent_at, expires_at=exp, received_at=now,
    ).on_conflict_do_nothing(constraint="ux_chat_dedup"))


def check_ciphertext(ct: bytes) -> None:
    if not ct:
        raise ValidationFailed("Пустое сообщение")
    if len(ct) > get_settings().chat_max_ciphertext_bytes:
        raise ValidationFailed("Сообщение слишком большое")


@router.post("/messages", status_code=204)
async def send(env: ChatEnvelopeDTO, auth: CurrentAuth, db: DB):
    if env.sender_id != auth.user.id:
        raise Forbidden()
    check_ciphertext(env.ciphertext)
    if await db.get(User, env.recipient_id) is None:
        raise NotFound("Получатель не найден")
    limiter.hit(f"chat-send:{auth.user.id}", SENDS_PER_MINUTE, 60)
    await enqueue(db, id=env.id, sender_id=env.sender_id, recipient_id=env.recipient_id, version=env.version,
                  ciphertext=env.ciphertext, sent_at=env.sent_at, expires_at=env.expires_at)
    await db.commit()
    return Response(status_code=204)


@router.get("/messages", response_model=list[ChatEnvelopeDTO])
async def fetch(auth: CurrentAuth, db: DB, limit: int = Query(100, ge=1, le=500)):
    """Oldest first; nothing is deleted until ack.

    The reply is also capped by bytes (`chat_fetch_max_bytes`, at least one message), so 500 large
    messages can't be loaded into memory at once; the app just fetches again after acking (B-05).
    """
    mine = (ChatMessage.recipient_id == auth.user.id, ChatMessage.expires_at > utcnow())
    sizes = (await db.execute(select(ChatMessage.seq, func.length(ChatMessage.ciphertext)).where(*mine)
                              .order_by(ChatMessage.seq).limit(limit))).all()
    cap, taken, seqs = get_settings().chat_fetch_max_bytes, 0, []
    for seq, size in sizes:
        if seqs and taken + size > cap:
            break
        seqs.append(seq)
        taken += size
    if not seqs:
        return []
    rows = await db.execute(select(ChatMessage).where(*mine, ChatMessage.seq.in_(seqs)).order_by(ChatMessage.seq))
    return [ChatEnvelopeDTO(id=m.id, sender_id=m.sender_id, recipient_id=m.recipient_id, version=m.version,
                            ciphertext=m.ciphertext, sent_at=m.sent_at, expires_at=m.expires_at)
            for m in rows.scalars()]


@router.post("/messages/ack", status_code=204)
async def acknowledge(body: AckRequest, auth: CurrentAuth, db: DB):
    """Deletes only from the caller's own mailbox, so ids of other people's messages are ignored."""
    if body.ids:
        await db.execute(delete(ChatMessage).where(ChatMessage.recipient_id == auth.user.id,
                                                   ChatMessage.id.in_(body.ids)))
        await db.commit()
    return Response(status_code=204)
