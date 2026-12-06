package com.anasjumabay.lokey.core.chat

import com.anasjumabay.lokey.core.api.APIError
import com.anasjumabay.lokey.core.api.Base64Serializer
import com.anasjumabay.lokey.core.net.BackendServices
import com.anasjumabay.lokey.core.secure.SecureStore
import com.anasjumabay.lokey.domain.ChatAttachment
import com.anasjumabay.lokey.domain.ChatContact
import com.anasjumabay.lokey.domain.ChatDisappearPreset
import com.anasjumabay.lokey.domain.ChatError
import com.anasjumabay.lokey.domain.ChatInvite
import com.anasjumabay.lokey.domain.ChatMessage
import com.anasjumabay.lokey.domain.ChatMessageState
import com.anasjumabay.lokey.domain.ChatReaction
import com.anasjumabay.lokey.domain.ChatReply
import com.anasjumabay.lokey.domain.ChatRepository
import com.anasjumabay.lokey.domain.ChatSendOptions
import com.anasjumabay.lokey.domain.ChatSystemLine
import com.anasjumabay.lokey.domain.ChatThread
import com.anasjumabay.lokey.domain.ChatVerifyOutcome
import com.anasjumabay.lokey.domain.VaultError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Репозиторий чата (аналог iOS ChatRepositoryImpl). Изменения состояния — под [lock]; чтения (threads/messages/…) без блокировки
 * читают неизменяемые снимки. Расшифрованная история лежит только в памяти; на диск уходит зашифрованным ключом устройства.
 * @param persist true — личность и сессии в [keys] (живой режим); false — только в памяти (моки).
 */
class ChatRepositoryImpl(
    private val api: BackendServices,
    private val keys: SecureStore,
    private val persist: Boolean = true,
    historyStore: ChatHistoryStore? = null,
    private val clock: () -> Instant = { Instant.now() },
) : ChatRepository {

    @Serializable
    private class StoredContact(
        val id: String, val username: String, val name: String,
        @Serializable(with = Base64Serializer::class) val publicKey: ByteArray,
        val verified: Boolean = false, val disappear: Double? = null, val theme: String? = null, val pinned: Boolean = false,
    ) {
        fun copy(verified: Boolean = this.verified, disappear: Double? = this.disappear, theme: String? = this.theme, pinned: Boolean = this.pinned) =
            StoredContact(id, username, name, publicKey, verified, disappear, theme, pinned)
    }

    @Serializable private class Persisted(val contacts: List<StoredContact> = emptyList(), val sessions: Map<String, ChatSessionState> = emptyMap())
    @Serializable private class IdentityBlob(
        @Serializable(with = Base64Serializer::class) val p: ByteArray,
        @Serializable(with = Base64Serializer::class) val u: ByteArray,
    )
    @Serializable private class HistoryBlob(val v: Int = 1, val messages: List<ChatMessage> = emptyList())

    @OptIn(ExperimentalSerializationApi::class)
    private val local = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

    private val lock = Mutex()
    private var historyStore: ChatHistoryStore? = historyStore
    @Volatile private var myID: String? = null
    @Volatile private var myName = ""
    @Volatile private var identity: ChatIdentity? = null
    private val contacts = ConcurrentHashMap<String, StoredContact>()
    private val sessions = HashMap<String, ChatSessionState>()
    private val history = ConcurrentHashMap<String, List<ChatMessage>>()
    private val unread = ConcurrentHashMap<String, Int>()
    private val seen = HashSet<String>()
    private val dirty = LinkedHashSet<String>()
    /** Уже зашифрованные конверты, которые не ушли: повторяем ИХ ЖЕ (новый ключ не тратим). */
    private val pending = LinkedHashMap<String, ChatEnvelopeDTO>()
    private val attSaved = HashMap<String, MutableSet<String>>()
    private fun attName(messageId: String) = "att.$messageId"

    private suspend fun persistPending() {
        val store = historyStore ?: return
        val acc = myID ?: return
        try {
            if (pending.isEmpty()) store.deleteBlob(acc, "pending")
            else store.putBlob(acc, "pending", local.encodeToString(ListSerializer(ChatEnvelopeDTO.serializer()), pending.values.toList()).toByteArray(Charsets.UTF_8))
        } catch (e: CancellationException) { throw e } catch (_: Exception) { }
    }

    private fun permanent(e: Throwable): Boolean = e is APIError.Validation || e is APIError.Forbidden || e is APIError.NotFound ||
        e is APIError.Conflict || e is APIError.IntegrityFailed || e is APIError.QuotaExceeded

    /** Тяжёлая работа (JSON, AES-GCM, base64, SecureStore) — вне главного потока, под общей блокировкой. */
    private suspend fun <T> guarded(f: suspend () -> T): T = withContext(Dispatchers.Default) { lock.withLock { f() } }

    // region Настройка
    override suspend fun configure(accountID: String, username: String, historyStore: ChatHistoryStore?) = guarded {
        if (myID == accountID && identity != null) {
            if (historyStore != null && this.historyStore == null) { this.historyStore = historyStore; loadHistory() }
            return@guarded
        }
        if (historyStore != null) this.historyStore = historyStore
        myID = accountID; myName = username
        val name = "chat.identity.$accountID"
        if (persist) {
            val raw = keys.read(name)
            if (raw != null) {
                val blob = try { local.decodeFromString(IdentityBlob.serializer(), String(raw, Charsets.UTF_8)) } catch (_: Exception) { null }
                if (blob != null) identity = ChatIdentity(blob.p, blob.u)
                else if (raw.size == 32) identity = ChatCrypto.identityFromPrivate(raw)
                else { myID = null; throw ChatError.NotReady }
            } else {
                val k = ChatCrypto.generateIdentity()
                if (!keys.writeDurable(name, local.encodeToString(IdentityBlob.serializer(), IdentityBlob(k.privateKey, k.publicKey)).toByteArray(Charsets.UTF_8))) { myID = null; throw ChatError.NotReady }
                identity = k
            }
            keys.read("chat.state.$accountID")?.let { d ->
                try {
                    val p = local.decodeFromString(Persisted.serializer(), String(d, Charsets.UTF_8))
                    p.contacts.forEach { contacts[it.id] = it }
                    sessions.putAll(p.sessions)
                } catch (_: Exception) { /* повреждённое состояние: начинаем с чистого листа */ }
            }
        } else {
            identity = ChatCrypto.generateIdentity()
        }
        val pub = identity!!.publicKey
        try {
            try {
                api.chatRegisterIdentity(pub)
            } catch (e: APIError.Conflict) {
                // На сервере другой ключ (переустановка/новое устройство): сервер разрешает смену только сразу после входа.
                mapped { api.chatResetIdentity(pub) }
            }
        } catch (e: Throwable) {
            myID = null; identity = null; contacts.clear(); sessions.clear()
            if (e is ChatError || e is CancellationException) throw e
            throw toChatError(e)
        }
        loadHistory()
    }

    private suspend fun loadHistory() {
        val store = historyStore ?: return
        val acc = myID ?: return
        val blobs = try { store.load(acc) } catch (_: Exception) { return }
        val now = clock()
        for ((cid, data) in blobs) {
            if (!contacts.containsKey(cid)) continue
            val b = try { local.decodeFromString(HistoryBlob.serializer(), String(data, Charsets.UTF_8)) } catch (_: Exception) { continue }
            val msgs = b.messages.filter { (it.expiresAt ?: Instant.MAX) > now }
                .map { if (it.state == ChatMessageState.Sending) it.copy(state = ChatMessageState.Failed) else it }
                .map { m ->
                    val a = m.attachment
                    if (a != null && a.data == null) {
                        val d = try { store.getBlob(acc, attName(m.id)) } catch (_: Exception) { null }
                        m.copy(attachment = ChatAttachment(a.name, a.bytes, d))
                    } else m
                }
            attSaved[cid] = msgs.filter { it.attachment != null }.map { it.id }.toMutableSet()
            history[cid] = msgs
            if (msgs.size != b.messages.size) dirty.add(cid)
        }
        try {
            store.getBlob(acc, "pending")?.let { d ->
                local.decodeFromString(ListSerializer(ChatEnvelopeDTO.serializer()), String(d, Charsets.UTF_8)).forEach { pending[it.id] = it }
            }
        } catch (_: Exception) { }
        flush()
    }

    private suspend fun persistHistory(cids: Set<String>) { dirty.addAll(cids); flush() }

    private suspend fun flush() {
        val store = historyStore
        val acc = myID
        if (store == null || acc == null) { dirty.clear(); return }
        while (dirty.isNotEmpty()) {
            val cid = dirty.first(); dirty.remove(cid)
            val msgs = history[cid].orEmpty()
            try {
                // вложения — отдельными зашифрованными файлами; в блобе истории только метаданные
                val saved = attSaved.getOrPut(cid) { HashSet() }
                val present = HashSet<String>()
                for (m in msgs) {
                    val a = m.attachment ?: continue
                    present.add(m.id)
                    if (a.data != null && m.id !in saved) { store.putBlob(acc, attName(m.id), a.data); saved.add(m.id) }
                }
                for (gone in saved.filter { it !in present }) { store.deleteBlob(acc, attName(gone)); saved.remove(gone) }
                val slim = msgs.map { m -> m.attachment?.let { a -> m.copy(attachment = ChatAttachment(a.name, a.bytes, null)) } ?: m }
                if (msgs.isEmpty()) store.delete(acc, cid)
                else store.save(acc, cid, local.encodeToString(HistoryBlob.serializer(), HistoryBlob(messages = slim)).toByteArray(Charsets.UTF_8))
            } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
    }

    override suspend fun reset() = guarded {
        myID = null; identity = null; contacts.clear(); sessions.clear(); history.clear(); unread.clear(); seen.clear(); dirty.clear(); pending.clear(); attSaved.clear()
    }

    /** false — состояние не сохранилось (тогда отправлять нельзя: ключ уже потрачен). */
    private fun save(): Boolean {
        if (!persist) return true
        val id = myID ?: return true
        return try {
            val p = Persisted(contacts.values.toList(), HashMap(sessions))
            keys.writeDurable("chat.state.$id", local.encodeToString(Persisted.serializer(), p).toByteArray(Charsets.UTF_8))
        } catch (_: Exception) { false }
    }

    private fun toChatError(e: Throwable): ChatError = when (e) {
        is ChatError -> e
        is APIError -> ChatError.Server(VaultError.from(e).message)
        else -> ChatError.Server("Не удалось связаться с сервером")
    }

    private suspend fun <T> mapped(op: suspend () -> T): T = try { op() } catch (e: CancellationException) { throw e } catch (e: Exception) { throw toChatError(e) }

    private fun ready(): Pair<String, ChatIdentity> {
        val id = myID; val k = identity
        if (id == null || k == null) throw ChatError.NotReady
        return id to k
    }

    private fun domain(c: StoredContact): ChatContact = ChatContact(
        c.id, c.username, c.name, ChatCrypto.safetyNumber(identity?.publicKey ?: ByteArray(0), c.publicKey),
        c.verified, c.disappear, c.theme, c.pinned,
    )

    private fun newSession(peer: ByteArray): ChatSessionState {
        val id = identity ?: throw ChatError.NotReady
        return try { ChatCrypto.makeSession(id, peer) } catch (_: ChatCryptoException) { throw ChatError.InvalidInvite }
    }

    private fun setHistory(cid: String, f: (List<ChatMessage>) -> List<ChatMessage>) { history[cid] = f(history[cid].orEmpty()) }
    private fun updateMsg(cid: String, id: String, f: (ChatMessage) -> ChatMessage) =
        setHistory(cid) { l -> l.map { if (it.id == id) f(it) else it } }
    // endregion

    // region Исчезающие
    override suspend fun expireDue(now: Instant): Int = guarded { expireLocked(now) }

    /** Для чтений: чистим, только если репозиторий не занят (не ждём сеть отправки). */
    private suspend fun expireIfIdle() {
        if (lock.tryLock()) try { withContext(Dispatchers.Default) { expireLocked(clock()) } } finally { lock.unlock() }
    }

    private suspend fun expireLocked(now: Instant): Int {
        var removed = 0
        val touched = HashSet<String>()
        for (cid in history.keys.toList()) {
            val before = history[cid].orEmpty()
            val after = before.filter { (it.expiresAt ?: Instant.MAX) > now }
            if (after.size != before.size) { history[cid] = after; removed += before.size - after.size; touched.add(cid) }
        }
        if (touched.isNotEmpty()) persistHistory(touched)
        return removed
    }

    private fun live(l: List<ChatMessage>?): List<ChatMessage> { val now = clock(); return l.orEmpty().filter { (it.expiresAt ?: Instant.MAX) > now } }

    override suspend fun messageShown(ids: List<String>, contactID: String) = guarded {
        val now = clock()
        var changed = false
        val set = ids.toSet()
        setHistory(contactID) { l ->
            l.map { m ->
                val t = m.ttl
                if (m.id in set && !m.fromMe && m.expiresAt == null && t != null) { changed = true; m.copy(expiresAt = now.plusMillis((t * 1000).toLong())) } else m
            }
        }
        if (changed) persistHistory(setOf(contactID))
    }

    private fun appendSystem(line: ChatSystemLine.Disappear, fromMe: Boolean, cid: String) {
        val s = line.seconds
        val text = if (s == null) "Исчезающие сообщения: выкл" else "Исчезающие сообщения: " + ChatDisappearPreset.title(s)
        setHistory(cid) { it + ChatMessage(newId(), cid, fromMe, text, null, clock(), ChatMessageState.Sent, system = line) }
    }
    // endregion

    // region Проверка по QR
    override suspend fun verificationQR(contactID: String): String? {
        val c = contacts[contactID] ?: return null
        val me = myID ?: return null
        return ChatVerifyCodec.encode(me, contactID, domain(c).safetyNumber)
    }

    override suspend fun verify(scanned: String, contactID: String): ChatVerifyOutcome = guarded {
        val c = contacts[contactID]; val me = myID
        val parsed = ChatVerifyCodec.decode(scanned)
        if (c == null || me == null || parsed == null) return@guarded ChatVerifyOutcome.Invalid
        when (ChatVerifyCodec.compare(parsed, me, contactID, domain(c).safetyNumber)) {
            ChatVerifyCodec.Result.match -> { contacts[contactID] = c.copy(verified = true); save(); ChatVerifyOutcome.Match }
            ChatVerifyCodec.Result.mismatch -> { contacts[contactID] = c.copy(verified = false); save(); ChatVerifyOutcome.Mismatch }
            ChatVerifyCodec.Result.wrongContact -> ChatVerifyOutcome.WrongContact
        }
    }
    // endregion

    // region Контакты
    override suspend fun myInvite(): ChatInvite {
        val (id, k) = ready()
        return ChatInvite(id, myName, k.publicKey, ChatInviteCodec.encode(id, myName, k.publicKey))
    }

    override suspend fun demoInvite(): String? = try { api.chatDemoInvite() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    override suspend fun addContact(invite: String): ChatContact = guarded {
        val (me, _) = ready()
        val inv = ChatInviteCodec.decode(invite) ?: throw ChatError.InvalidInvite
        if (inv.id == me) throw ChatError.SelfInvite
        contacts[inv.id]?.let { existing ->
            // Контакт мог появиться автоматически (по ключу от сервера). QR очный: сверяем ключ и подтверждаем.
            if (!existing.publicKey.contentEquals(inv.key)) throw ChatError.Server("Ключ в приглашении не совпал с ключом контакта. Возможна подмена, не доверяйте этому чату.")
            val upd = existing.copy(verified = true); contacts[inv.id] = upd; save()
            return@guarded domain(upd)
        }
        val server = mapped { api.chatFindUser(inv.id) }
        if (!server.identityKey.contentEquals(inv.key)) throw ChatError.Server("Ключ в приглашении не совпал с серверным. Контакт не добавлен.")
        val state = newSession(inv.key)
        val c = StoredContact(inv.id, server.username, server.username, inv.key)
        contacts[c.id] = c; sessions[c.id] = state; save()
        domain(c)
    }

    override suspend fun contact(id: String): ChatContact? = contacts[id]?.let { domain(it) }

    override suspend fun threads(): List<ChatThread> {
        expireIfIdle()
        return contacts.values.map { c -> ChatThread(domain(c), live(history[c.id]).lastOrNull(), unread[c.id] ?: 0) }
            .sortedWith(
                compareByDescending<ChatThread> { it.contact.pinned }
                    .thenByDescending { it.last?.at ?: Instant.MIN },
            )
    }

    override suspend fun messages(contactID: String): List<ChatMessage> { expireIfIdle(); return live(history[contactID]) }
    override suspend fun unreadTotal(): Int = unread.values.sum()
    override suspend fun markRead(contactID: String) { unread[contactID] = 0 }
    // endregion

    // region Отправка
    private fun newId() = UUID.randomUUID().toString().lowercase()

    private fun snippet(m: ChatMessage): String = when {
        m.deleted -> "Сообщение удалено"
        m.sticker != null -> "Стикер"
        m.attachment != null -> "📎 " + m.attachment.name
        else -> m.text.take(80)
    }

    private fun counterOf(c: ByteArray): Int = ByteBuffer.wrap(c, 0, 4).int

    /** Шифрует и кладёт на сервер. Ключ расходуется до отправки, поэтому состояние сохраняем сразу. */
    private suspend fun deliver(payload: ChatPayload, id: String, cid: String, at: Instant): Pair<Int, Int> {
        val (me, _) = ready()
        val state = sessions[cid] ?: throw ChatError.UnknownContact
        val cipher = try { ChatCrypto.seal(payload.toBytes(), state, me, cid) } catch (_: Exception) { throw ChatError.Server("Не удалось зашифровать сообщение") }
        if (!save()) throw ChatError.NotReady
        val env = ChatEnvelopeDTO(id, me, cid, ChatCrypto.VERSION, cipher, at, at.plus(30, ChronoUnit.DAYS))
        try { api.chatSend(env) } catch (e: CancellationException) { pending[id] = env; persistPending(); throw e }
        catch (e: Exception) {
            if (permanent(e)) throw toChatError(e)
            pending[id] = env; persistPending(); throw toChatError(e)     // повторим ТОТ ЖЕ конверт позже
        }
        return counterOf(cipher) to cipher.size
    }

    override suspend fun send(
        text: String, attachment: ChatAttachment?, sticker: String?, replyTo: String?, options: ChatSendOptions, to: String,
    ): ChatMessage = guarded {
        ready()
        val c = contacts[to]
        if (c == null || sessions[to] == null) throw ChatError.UnknownContact
        if (attachment != null && (attachment.bytes > ChatAttachment.MAX_BYTES || (attachment.data?.size ?: 0) > ChatAttachment.MAX_BYTES)) throw ChatError.TooLarge
        val now = clock()
        val id = newId()
        val ttl = ChatDisappearPreset.clamp(if (options.overridesTTL) options.ttl else c.disappear)
        val reply = replyTo?.let { rid -> history[to]?.firstOrNull { it.id == rid }?.let { ChatReply(rid, snippet(it), it.fromMe) } }
        val payload = ChatPayload(
            t = text, ttl = ttl, an = attachment?.name, ad = attachment?.data, s = sticker,
            rp = reply?.id, rt = reply?.text, nf = if (options.noForward) true else null,
        )
        var msg = ChatMessage(
            id, to, true, text, attachment?.let { ChatAttachment(it.name, it.bytes, it.data) }, now, ChatMessageState.Sending,
            expiresAt = ttl?.let { now.plusMillis((it * 1000).toLong()) }, sticker = sticker, reply = reply, ttl = ttl, noForward = options.noForward,
        )
        setHistory(to) { it + msg }
        try {
            val (counter, bytes) = deliver(payload, id, to, now)
            msg = msg.copy(counter = counter, cipherBytes = bytes, state = ChatMessageState.Sent)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            updateMsg(to, id) { it.copy(state = ChatMessageState.Failed) }
            persistHistory(setOf(to))
            throw e
        }
        updateMsg(to, id) { msg }
        persistHistory(setOf(to))
        msg
    }

    private suspend fun control(
        kind: String, target: String?, text: String = "", emoji: String? = null, theme: String? = null, ttl: Double? = null, cid: String,
    ) {
        val id = newId()
        // конверт уже в очереди повторной отправки -> действие применяем локально без ошибки
        try { deliver(ChatPayload(t = text, ttl = ttl, k = kind, r = target, e = emoji, th = theme), id, cid, clock()) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { if (!pending.containsKey(id)) throw e }
    }

    override suspend fun edit(messageID: String, text: String, contactID: String) = guarded {
        val m = history[contactID]?.firstOrNull { it.id == messageID }
        if (m == null || !m.fromMe || m.deleted || m.sticker != null || m.attachment != null) throw ChatError.UnknownContact
        if (clock().epochSecond - m.at.epochSecond > 15 * 60) throw ChatError.CannotEdit
        val t = text.trim()
        if (t.isEmpty()) return@guarded
        control("edit", messageID, text = t, cid = contactID)
        updateMsg(contactID, messageID) { it.copy(text = t, edited = true) }
        persistHistory(setOf(contactID))
    }

    private fun tombstone(m: ChatMessage) =
        m.copy(deleted = true, text = "", attachment = null, sticker = null, reactions = emptyList(), reply = null)

    override suspend fun delete(messageID: String, forEveryone: Boolean, contactID: String) = guarded {
        val m = history[contactID]?.firstOrNull { it.id == messageID } ?: return@guarded
        if (forEveryone && m.fromMe) {
            control("del", messageID, cid = contactID)
            updateMsg(contactID, messageID) { tombstone(it) }
        } else {
            setHistory(contactID) { l -> l.filter { it.id != messageID } }
        }
        persistHistory(setOf(contactID))
    }

    override suspend fun react(messageID: String, emoji: String?, contactID: String) = guarded {
        val m = history[contactID]?.firstOrNull { it.id == messageID } ?: return@guarded
        if (m.deleted) return@guarded
        control("react", messageID, emoji = emoji ?: "", cid = contactID)
        updateMsg(contactID, messageID) { x ->
            x.copy(reactions = x.reactions.filter { !it.fromMe } + listOfNotNull(emoji?.takeIf { it.isNotEmpty() }?.let { ChatReaction(it, true) }))
        }
        persistHistory(setOf(contactID))
    }

    override suspend fun setTheme(id: String?, contactID: String) = guarded {
        val c = contacts[contactID] ?: return@guarded
        contacts[contactID] = c.copy(theme = id); save()
        try { control("theme", null, theme = id ?: "", cid = contactID) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
    }

    override suspend fun setPinned(pinned: Boolean, contactID: String) = guarded {
        contacts[contactID]?.let { contacts[contactID] = it.copy(pinned = pinned); save() }
        Unit
    }
    // endregion

    // region Приём
    override suspend fun sync(): Int = guarded {
        val me = try { ready().first } catch (_: ChatError) { return@guarded 0 }
        val touched = HashSet<String>()
        // повторная отправка конвертов, которые не дошли (тот же шифртекст, тот же id)
        var pendingChanged = false
        for ((id, env) in pending.entries.toList()) {
            try {
                api.chatSend(env)
                pending.remove(id); pendingChanged = true
                updateMsg(env.recipientId, id) { it.copy(state = ChatMessageState.Sent) }
                touched.add(env.recipientId)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (permanent(e)) {      // 4xx (кроме 408/429): повторять бессмысленно
                    pending.remove(id); pendingChanged = true
                    updateMsg(env.recipientId, id) { it.copy(state = ChatMessageState.Failed) }
                    touched.add(env.recipientId)
                }
            }
        }
        if (pendingChanged) persistPending()
        val envs = try { api.chatFetch(100) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
        if (envs.isEmpty()) { if (touched.isNotEmpty()) persistHistory(touched); return@guarded 0 }
        val acked = ArrayList<String>()
        var added = 0
        for (e in envs.sortedBy { it.sentAt }) {
            // постоянные отказы подтверждаем (иначе зациклимся), временные (сеть) — оставляем на сервере
            if (e.recipientId != me || e.version != ChatCrypto.VERSION || e.id in seen) { acked.add(e.id); continue }
            if (!contacts.containsKey(e.senderId)) {
                val u = try { api.chatFindUser(e.senderId) }
                catch (ex: CancellationException) { throw ex }
                catch (ex: APIError) { if (ex == APIError.NotFound) acked.add(e.id); continue }
                catch (_: Exception) { continue }
                val st = try { newSession(u.identityKey) } catch (_: Exception) { acked.add(e.id); continue }
                contacts[u.id] = StoredContact(u.id, u.username, u.username, u.identityKey)
                sessions[u.id] = st
            }
            val state = sessions[e.senderId]
            if (state == null) { acked.add(e.id); continue }
            val p = try { ChatPayload.fromBytes(ChatCrypto.open(e.ciphertext, state, e.senderId, me)) }
            catch (ex: CancellationException) { throw ex }
            catch (_: Exception) { seen.add(e.id); acked.add(e.id); continue }
            seen.add(e.id); acked.add(e.id)
            val sid = e.senderId
            touched.add(sid)
            when (p.k) {
                "edit" -> setHistory(sid) { l -> l.map { if (it.id == p.r && !it.fromMe && !it.deleted) it.copy(text = p.t, edited = true) else it } }
                "del" -> setHistory(sid) { l -> l.map { if (it.id == p.r && !it.fromMe) tombstone(it) else it } }
                "react" -> setHistory(sid) { l ->
                    l.map {
                        if (it.id == p.r && !it.deleted) it.copy(reactions = it.reactions.filter { r -> r.fromMe } +
                            listOfNotNull(p.e?.takeIf { em -> em.isNotEmpty() }?.let { em -> ChatReaction(em, false) }))
                        else it
                    }
                }
                "theme" -> p.th?.let { th -> contacts[sid]?.let { c -> contacts[sid] = c.copy(theme = th.ifEmpty { null }) } }
                "ttl" -> {
                    val v = ChatDisappearPreset.clamp(p.ttl)
                    val c = contacts[sid]
                    if (c != null && c.disappear != v) {
                        contacts[sid] = c.copy(disappear = v)
                        appendSystem(ChatSystemLine.Disappear(v), false, sid)
                    }
                }
                else -> {
                    val att = p.an?.let { ChatAttachment(it, p.ad?.size ?: 0, p.ad) }
                    val reply = p.rp?.let { rid ->
                        history[sid]?.firstOrNull { it.id == rid }?.let { ChatReply(rid, snippet(it), it.fromMe) } ?: ChatReply(rid, p.rt ?: "", false)
                    }
                    setHistory(sid) {
                        it + ChatMessage(
                            e.id, sid, false, p.t, att, e.sentAt, ChatMessageState.Sent, expiresAt = null,   // таймер стартует при первом показе
                            sticker = p.s, reply = reply, counter = counterOf(e.ciphertext), cipherBytes = e.ciphertext.size,
                            ttl = ChatDisappearPreset.clamp(p.ttl), noForward = p.nf ?: false,
                        )
                    }
                    unread.merge(sid, 1, Int::plus)
                    added++
                }
            }
        }
        // состояние храповика должно быть сохранено ДО ack; если не сохранилось — не подтверждаем (сообщение придёт снова)
        val saved = save()
        persistHistory(touched)
        if (saved && acked.isNotEmpty()) try { api.chatAck(acked) } catch (ex: CancellationException) { throw ex } catch (_: Exception) { }
        added
    }
    // endregion

    // region Настройки чата
    override suspend fun setDisappear(seconds: Double?, contactID: String) = guarded {
        val c = contacts[contactID] ?: return@guarded
        val v = ChatDisappearPreset.clamp(seconds)
        if (c.disappear == v) return@guarded
        contacts[contactID] = c.copy(disappear = v); save()
        appendSystem(ChatSystemLine.Disappear(v), true, contactID)
        try { control("ttl", null, ttl = v ?: 0.0, cid = contactID) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        persistHistory(setOf(contactID))
    }

    override suspend fun markVerified(contactID: String, verified: Boolean) = guarded {
        contacts[contactID]?.let { contacts[contactID] = it.copy(verified = verified); save() }
        Unit
    }

    override suspend fun clearHistory(contactID: String) = guarded {
        history[contactID] = emptyList(); unread[contactID] = 0; persistHistory(setOf(contactID))
    }

    override suspend fun removeContact(id: String) = guarded {
        contacts.remove(id); sessions.remove(id); history.remove(id); unread.remove(id); save()
        persistHistory(setOf(id))
    }
    // endregion
}
