package com.anasjumabay.lokey.core.mock

import com.anasjumabay.lokey.core.api.APIError
import com.anasjumabay.lokey.core.api.AccountDTO
import com.anasjumabay.lokey.core.api.AuditEventDTO
import com.anasjumabay.lokey.core.api.CaseRecordDTO
import com.anasjumabay.lokey.core.api.CaseUsageDTO
import com.anasjumabay.lokey.core.api.FileRecordDTO
import com.anasjumabay.lokey.core.api.FileVersionDTO
import com.anasjumabay.lokey.core.api.LoginRequest
import com.anasjumabay.lokey.core.api.LoginResponse
import com.anasjumabay.lokey.core.api.MFAMethod
import com.anasjumabay.lokey.core.api.MFASetupDTO
import com.anasjumabay.lokey.core.api.MFAVerifyRequest
import com.anasjumabay.lokey.core.api.PlanDTO
import com.anasjumabay.lokey.core.api.PlanPeriod
import com.anasjumabay.lokey.core.api.PurchaseRequest
import com.anasjumabay.lokey.core.api.RegisterRequest
import com.anasjumabay.lokey.core.api.ReplaceFileRequest
import com.anasjumabay.lokey.core.api.SessionDTO
import com.anasjumabay.lokey.core.api.SessionInfoDTO
import com.anasjumabay.lokey.core.api.StorageUsageDTO
import com.anasjumabay.lokey.core.api.SubscriptionDTO
import com.anasjumabay.lokey.core.api.SubscriptionStatus
import com.anasjumabay.lokey.core.chat.ChatCrypto
import com.anasjumabay.lokey.core.chat.ChatEnvelopeDTO
import com.anasjumabay.lokey.core.chat.ChatIdentity
import com.anasjumabay.lokey.core.chat.ChatInviteCodec
import com.anasjumabay.lokey.core.chat.ChatPayload
import com.anasjumabay.lokey.core.chat.ChatSessionState
import com.anasjumabay.lokey.core.chat.ChatUserDTO
import com.anasjumabay.lokey.core.crypto.CryptoService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.anasjumabay.lokey.core.net.BackendServices
import com.anasjumabay.lokey.domain.AuditKind
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * In-memory бэкенд для моков и тестов (зеркало iOS MockBackend). Состояние теряется при перезапуске.
 * @param latencyMs задержка каждого вызова; null — без задержки (тесты).
 */
class MockBackend(
    private val latencyMs: LongRange? = 120L..350L,
    private val clock: () -> Instant = { Instant.now() },
    initialLimitBytes: Long = 5_000_000_000L,
) : BackendServices {

    private class Vault {
        val cases = ArrayList<CaseRecordDTO>()
        val files = ArrayList<FileRecordDTO>()
        val blobs = HashMap<String, ByteArray>()
        val audit = ArrayList<AuditEventDTO>()          // новые первыми
        val versions = HashMap<String, MutableList<FileVersionDTO>>()
        val versionBlobs = HashMap<String, ByteArray>()
        var sessions = ArrayList<SessionInfoDTO>()
        var subscription = SubscriptionDTO("free", SubscriptionStatus.Active, null)
    }

    private val lock = Mutex()
    private val accounts = LinkedHashMap<String, AccountDTO>()
    private var session: SessionDTO? = null
    private val challenges = HashMap<String, String>()
    private val vaults = HashMap<String, Vault>()
    @Volatile private var limit: Long = initialLimitBytes

    /** Отключается на время посева демо-данных. */
    @Volatile var latencyEnabled: Boolean = true

    // region Служебное
    private suspend fun pause() {
        val r = latencyMs ?: return
        if (!latencyEnabled || r.last <= 0) return
        delay(r.random())
    }

    private suspend fun <T> op(block: () -> T): T { pause(); return lock.withLock { block() } }

    private fun uid(): String = session?.account?.id ?: throw APIError.Unauthorized
    private fun vault(): Pair<String, Vault> { val id = uid(); return id to vaults.getOrPut(id) { Vault() } }
    private fun newId() = UUID.randomUUID().toString().lowercase()

    private fun log(v: Vault, kind: AuditKind, caseId: String?) {
        v.audit.add(0, AuditEventDTO(newId(), kind, caseId, "Этот телефон", "192.168.1.x", clock()))
    }

    private fun makeSession(a: AccountDTO): SessionDTO {
        val s = SessionDTO("mock-access-" + newId(), "mock-refresh-" + newId(), clock().plusSeconds(3600), a)
        session = s
        val v = vaults.getOrPut(a.id) { Vault() }
        v.sessions.removeAll { it.isCurrent }
        val now = clock()
        if (v.sessions.isEmpty()) {
            v.sessions.add(SessionInfoDTO("mock-s-ipad", "iPad Pro", "ios", "0.1.0", "Алматы, KZ", now.minusSeconds(86400 * 9), now.minusSeconds(3600 * 5), false))
            v.sessions.add(SessionInfoDTO("mock-s-web", "Safari · MacBook", "web", null, "Астана, KZ", now.minusSeconds(86400 * 30), now.minusSeconds(86400 * 2), false))
        }
        v.sessions.add(0, SessionInfoDTO("cur-" + s.accessToken.takeLast(8), "Этот телефон", "android", "0.1.0", null, now, now, true))
        plans.firstOrNull { it.id == v.subscription.planId }?.let { limit = it.storageBytes }
        return s
    }

    private fun validEmail(e: String): Boolean {
        val p = e.split("@")
        return p.size == 2 && p[0].isNotEmpty() && p[1].contains(".") && !p[1].startsWith(".") && !p[1].endsWith(".") && !e.contains(" ")
    }

    private fun decorate(c: CaseRecordDTO, v: Vault): CaseRecordDTO {
        val fs = v.files.filter { it.caseId == c.id }
        return c.copy(fileCount = fs.count { it.deletedAt == null }, storageBytes = fs.sumOf { it.ciphertextSize })
    }

    /** Версии занимают место. */
    private fun used(v: Vault): Long = v.files.sumOf { it.ciphertextSize } + v.versions.values.sumOf { l -> l.sumOf { it.ciphertextSize } }
    // endregion

    // region Auth
    override suspend fun register(r: RegisterRequest): SessionDTO = op {
        if (!validEmail(r.email)) throw APIError.Validation("Введите корректный email")
        if (r.username.trim().length < 3) throw APIError.Validation("Имя пользователя — минимум 3 символа")
        if (r.password.length < 8) throw APIError.Validation("Пароль — минимум 8 символов")
        if (accounts.values.any { it.email.lowercase() == r.email.lowercase() }) throw APIError.Validation("Этот email уже зарегистрирован")
        val a = AccountDTO(newId(), r.email, r.username, null, false, clock())
        accounts[a.id] = a
        makeSession(a)
    }

    override suspend fun login(r: LoginRequest): LoginResponse = op {
        val ident = r.identifier.trim()
        if (ident.isEmpty() || r.password.length < 6) throw APIError.Validation("Введите логин и пароль (от 6 символов)")
        val acct = accounts.values.firstOrNull { it.email.lowercase() == ident.lowercase() || it.username.lowercase() == ident.lowercase() }
            ?: AccountDTO(
                newId(), if (ident.contains("@")) ident.lowercase() else "${ident.lowercase()}@demo.lokey",
                ident.split("@")[0], null, ident.lowercase().contains("mfa"), clock(),
            ).also { accounts[it.id] = it }
        if (r.password == "wrong-password") {
            log(vaults.getOrPut(acct.id) { Vault() }, AuditKind.LoginFailed, null)
            throw APIError.Unauthorized
        }
        if (ident.lowercase().contains("mfa")) {
            val ch = newId(); challenges[ch] = acct.id
            return@op LoginResponse(null, ch)
        }
        log(vaults.getOrPut(acct.id) { Vault() }, AuditKind.Login, null)
        LoginResponse(makeSession(acct), null)
    }

    override suspend fun verifyMFA(r: MFAVerifyRequest): SessionDTO = op {
        val id = challenges[r.challengeId]
        val a = id?.let { accounts[it] } ?: throw APIError.Unauthorized
        if (r.code != "123456") throw APIError.MfaInvalid
        challenges.remove(r.challengeId)
        log(vaults.getOrPut(a.id) { Vault() }, AuditKind.Login, null)
        makeSession(a)
    }

    override suspend fun restoreSession(): SessionDTO? = session

    override suspend fun logout() = op {
        val (_, v) = vault()
        log(v, AuditKind.Logout, null)
        session = null
    }

    override suspend fun requestPasswordReset(email: String) = op {
        if (!validEmail(email)) throw APIError.Validation("Введите корректный email")
    }

    override suspend fun confirmPasswordReset(email: String, code: String, newPassword: String) = op {
        if (code != "123456" || newPassword.length < 8) throw APIError.Validation("Неверный или просроченный код")
    }
    // endregion

    // region Account
    override suspend fun me(): AccountDTO = op { val id = uid(); accounts[id] ?: session!!.account }

    override suspend fun updateBackupEmail(email: String?): AccountDTO = op {
        val id = uid()
        val mail = email?.trim()
        if (!mail.isNullOrEmpty() && !validEmail(mail)) throw APIError.Validation("Введите корректный email")
        val a = (accounts[id] ?: session!!.account).copy(backupEmail = if (mail.isNullOrEmpty()) null else mail)
        accounts[id] = a; session = session?.copy(account = a)
        a
    }

    override suspend fun setMFA(enabled: Boolean, method: MFAMethod): MFASetupDTO? = op {
        val id = uid()
        val a = (accounts[id] ?: session!!.account).copy(mfaEnabled = enabled)
        accounts[id] = a; session = session?.copy(account = a)
        log(vaults.getOrPut(id) { Vault() }, AuditKind.MfaChanged, null)
        if (!enabled) null
        else MFASetupDTO(
            method,
            if (method == MFAMethod.Authenticator) "otpauth://totp/loKEY:${a.email}?secret=JBSWY3DPEHPK3PXP&issuer=loKEY" else null,
        )
    }

    override suspend fun storageUsage(): StorageUsageDTO = op {
        val (_, v) = vault()
        StorageUsageDTO(used(v), limit, v.cases.map { c -> CaseUsageDTO(c.id, v.files.filter { it.caseId == c.id }.sumOf { it.ciphertextSize }) })
    }

    override suspend fun listSessions(): List<SessionInfoDTO> = op { vault().second.sessions.sortedByDescending { it.lastActiveAt } }

    override suspend fun revokeSession(id: String) = op {
        val (_, v) = vault()
        val s = v.sessions.firstOrNull { it.id == id } ?: throw APIError.NotFound
        if (s.isCurrent) throw APIError.Validation("Текущий сеанс завершается выходом из аккаунта")
        v.sessions.removeAll { it.id == id }
        Unit
    }

    override suspend fun revokeOtherSessions() = op { vault().second.sessions.removeAll { !it.isCurrent }; Unit }
    // endregion

    // region Cases
    override suspend fun listCases(): List<CaseRecordDTO> = op { val (_, v) = vault(); v.cases.map { decorate(it, v) } }

    override suspend fun createCase(r: CaseRecordDTO): CaseRecordDTO = op {
        val (_, v) = vault()
        v.cases.firstOrNull { it.id == r.id }?.let { return@op decorate(it, v) }
        val now = clock()
        val c = r.copy(revision = 1, createdAt = now, updatedAt = now, deletedAt = null)
        v.cases.add(c)
        decorate(c, v)
    }

    override suspend fun updateCase(r: CaseRecordDTO, expectedRevision: Int): CaseRecordDTO = op {
        val (_, v) = vault()
        val i = v.cases.indexOfFirst { it.id == r.id }
        if (i < 0) throw APIError.NotFound
        if (v.cases[i].revision != expectedRevision) throw APIError.Conflict
        v.cases[i] = v.cases[i].copy(
            sealedHeader = r.sealedHeader, recoveryWrappedKey = r.recoveryWrappedKey,
            revision = v.cases[i].revision + 1, updatedAt = clock(),
        )
        decorate(v.cases[i], v)
    }

    override suspend fun purgeCase(id: String) = op {
        val (_, v) = vault()
        if (v.cases.none { it.id == id }) throw APIError.NotFound
        v.files.filter { it.caseId == id }.forEach { f ->
            v.blobs.remove(f.id)
            v.versions.remove(f.id)?.forEach { v.versionBlobs.remove(it.id) }
        }
        v.files.removeAll { it.caseId == id }
        v.cases.removeAll { it.id == id }
        Unit
    }
    // endregion

    // region Files
    override suspend fun listFiles(caseId: String): List<FileRecordDTO> = op {
        val (_, v) = vault()
        if (v.cases.none { it.id == caseId }) throw APIError.NotFound
        v.files.filter { it.caseId == caseId && it.deletedAt == null }
    }

    override suspend fun listTrash(): List<FileRecordDTO> = op {
        val (_, v) = vault()
        val cutoff = clock().minusSeconds(TRASH_RETENTION_DAYS * 86_400L)
        val expired = v.files.filter { f -> f.deletedAt?.isBefore(cutoff) == true }.map { it.id }.toSet()
        if (expired.isNotEmpty()) {
            expired.forEach { id ->
                v.blobs.remove(id)
                v.versions.remove(id)?.forEach { v.versionBlobs.remove(it.id) }
            }
            v.files.removeAll { it.id in expired }
        }
        v.files.filter { it.deletedAt != null }
    }

    override suspend fun createFile(r: FileRecordDTO): FileRecordDTO = op {
        val (_, v) = vault()
        v.files.firstOrNull { it.id == r.id }?.let { return@op it }
        if (v.cases.none { it.id == r.caseId }) throw APIError.NotFound
        if (r.ciphertextSize < 0) throw APIError.Validation("Некорректный размер")
        if (used(v) + r.ciphertextSize > limit) throw APIError.QuotaExceeded(limit)
        val now = clock()
        val f = r.copy(revision = 1, createdAt = now, updatedAt = now, deletedAt = null)
        v.files.add(f)
        log(v, AuditKind.FileAdded, f.caseId)
        f
    }

    override suspend fun updateFile(r: FileRecordDTO, expectedRevision: Int): FileRecordDTO = op {
        val (_, v) = vault()
        val i = v.files.indexOfFirst { it.id == r.id }
        if (i < 0) throw APIError.NotFound
        if (v.files[i].revision != expectedRevision) throw APIError.Conflict
        v.files[i] = v.files[i].copy(sealedMetadata = r.sealedMetadata, revision = v.files[i].revision + 1, updatedAt = clock())
        v.files[i]
    }

    override suspend fun uploadCiphertext(fileId: String, data: ByteArray, sha256: String, progress: (Double) -> Unit) {
        pause()
        lock.withLock {
            val (_, v) = vault()
            val f = v.files.firstOrNull { it.id == fileId } ?: throw APIError.NotFound
            progress(0.3); progress(0.7)
            val actual = CryptoService.sha256Hex(data)
            if (actual != sha256 || sha256 != f.ciphertextSha256 || data.size.toLong() != f.ciphertextSize) throw APIError.IntegrityFailed
            v.blobs[fileId] = data.copyOf()
            progress(1.0)
        }
    }

    override suspend fun downloadCiphertext(fileId: String): ByteArray = op {
        val (_, v) = vault()
        if (v.files.none { it.id == fileId }) throw APIError.NotFound
        (v.blobs[fileId] ?: throw APIError.NotFound).copyOf()
    }

    override suspend fun softDelete(id: String) = op {
        val (_, v) = vault()
        val i = v.files.indexOfFirst { it.id == id }
        if (i < 0) throw APIError.NotFound
        if (v.files[i].deletedAt == null) {
            val now = clock()
            v.files[i] = v.files[i].copy(deletedAt = now, revision = v.files[i].revision + 1, updatedAt = now)
            log(v, AuditKind.FileTrashed, v.files[i].caseId)
        }
        Unit
    }

    override suspend fun restoreFile(id: String): FileRecordDTO = op {
        val (_, v) = vault()
        val i = v.files.indexOfFirst { it.id == id }
        if (i < 0) throw APIError.NotFound
        if (v.files[i].deletedAt != null) {
            v.files[i] = v.files[i].copy(deletedAt = null, revision = v.files[i].revision + 1, updatedAt = clock())
            log(v, AuditKind.FileRestored, v.files[i].caseId)
        }
        v.files[i]
    }

    override suspend fun purgeFile(id: String) = op {
        val (_, v) = vault()
        if (v.files.none { it.id == id }) throw APIError.NotFound
        v.files.removeAll { it.id == id }
        v.blobs.remove(id)
        v.versions.remove(id)?.forEach { v.versionBlobs.remove(it.id) }
        Unit
    }

    override suspend fun listVersions(fileId: String): List<FileVersionDTO> = op {
        val (_, v) = vault()
        if (v.files.none { it.id == fileId }) throw APIError.NotFound
        v.versions[fileId]?.toList() ?: emptyList()
    }

    override suspend fun replaceContent(fileId: String, r: ReplaceFileRequest): FileRecordDTO = op {
        val (_, v) = vault()
        val i = v.files.indexOfFirst { it.id == fileId }
        if (i < 0) throw APIError.NotFound
        if (v.files[i].revision != r.expectedRevision) throw APIError.Conflict
        if (used(v) - v.files[i].ciphertextSize + r.ciphertextSize > limit) throw APIError.QuotaExceeded(limit)
        val old = v.files[i]
        val ver = FileVersionDTO(newId(), fileId, old.sealedMetadata, old.ciphertextSize, old.ciphertextSha256, old.updatedAt)
        v.versions.getOrPut(fileId) { ArrayList() }.add(0, ver)
        v.blobs[fileId]?.let { v.versionBlobs[ver.id] = it }
        v.files[i] = old.copy(
            sealedMetadata = r.sealedMetadata, ciphertextSize = r.ciphertextSize, ciphertextSha256 = r.ciphertextSha256,
            revision = old.revision + 1, updatedAt = clock(),
        )
        v.blobs.remove(fileId)   // ждём uploadCiphertext
        v.files[i]
    }

    override suspend fun downloadVersionCiphertext(versionId: String): ByteArray = op {
        val (_, v) = vault()
        (v.versionBlobs[versionId] ?: throw APIError.NotFound).copyOf()
    }

    override suspend fun restoreVersion(fileId: String, versionId: String): FileRecordDTO = op {
        val (_, v) = vault()
        val i = v.files.indexOfFirst { it.id == fileId }
        val list = v.versions[fileId]
        val vi = list?.indexOfFirst { it.id == versionId } ?: -1
        val vBlob = v.versionBlobs[versionId]
        if (i < 0 || list == null || vi < 0 || vBlob == null) throw APIError.NotFound
        val chosen = list[vi]
        val cur = v.files[i]
        // текущая и выбранная версия меняются местами
        list[vi] = FileVersionDTO(versionId, fileId, cur.sealedMetadata, cur.ciphertextSize, cur.ciphertextSha256, cur.updatedAt)
        v.blobs[fileId]?.let { v.versionBlobs[versionId] = it } ?: v.versionBlobs.remove(versionId)
        v.files[i] = cur.copy(
            sealedMetadata = chosen.sealedMetadata, ciphertextSize = chosen.ciphertextSize, ciphertextSha256 = chosen.ciphertextSha256,
            revision = cur.revision + 1, updatedAt = clock(),
        )
        v.blobs[fileId] = vBlob
        v.files[i]
    }
    // endregion

    // region Billing
    override suspend fun plans(): List<PlanDTO> = plans

    override suspend fun subscription(): SubscriptionDTO = op { vault().second.subscription }

    override suspend fun purchase(r: PurchaseRequest): SubscriptionDTO = op {
        val (_, v) = vault()
        val plan = plans.firstOrNull { it.id == r.planId } ?: throw APIError.Validation("Неизвестный тариф")
        val renews = when (plan.period) {
            PlanPeriod.Free -> null
            PlanPeriod.Month -> clock().atZone(ZoneOffset.UTC).plusMonths(1).toInstant()
            PlanPeriod.Year -> clock().atZone(ZoneOffset.UTC).plusYears(1).toInstant()
        }
        v.subscription = SubscriptionDTO(plan.id, SubscriptionStatus.Active, renews)
        limit = plan.storageBytes
        v.subscription
    }

    override suspend fun cancelSubscription(): SubscriptionDTO = op {
        val (_, v) = vault()
        v.subscription = v.subscription.copy(status = if (v.subscription.planId == "free") SubscriptionStatus.Active else SubscriptionStatus.Cancelled)
        v.subscription
    }
    // endregion

    // region Audit
    override suspend fun auditList(limit: Int): List<AuditEventDTO> = op { vault().second.audit.take(maxOf(0, limit)) }
    override suspend fun auditRecord(kind: AuditKind, caseId: String?) = op { log(vault().second, kind, caseId) }
    // endregion

    // region Chat (почта в памяти + демо-собеседница «Алиса», которая по-настоящему расшифровывает и отвечает)
    private val chatUsers = HashMap<String, ChatUserDTO>()
    private val mailbox = HashMap<String, MutableList<ChatEnvelopeDTO>>()
    private val chatSeen = HashSet<Triple<String, String, String>>()
    private val botKey: ChatIdentity = ChatCrypto.generateIdentity()
    private val botSessions = HashMap<String, ChatSessionState>()
    private var botReplyIndex = 0
    private val botScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Задержка ответа бота, мс (тесты могут уменьшить). */
    @Volatile var botDelayMs: Long = 1400L

    init {
        chatUsers[BOT_ID] = ChatUserDTO(BOT_ID, BOT_USERNAME, botKey.publicKey)
    }

    private fun chatMe(): AccountDTO = session?.account ?: throw APIError.Unauthorized

    override suspend fun chatRegisterIdentity(publicKey: ByteArray): ChatUserDTO = op {
        val a = chatMe()
        if (publicKey.size != 32) throw APIError.Validation("Некорректный ключ")
        val old = chatUsers[a.id]
        if (old != null && !old.identityKey.contentEquals(publicKey)) throw APIError.Conflict
        ChatUserDTO(a.id, a.username, publicKey.copyOf()).also { chatUsers[a.id] = it }
    }

    override suspend fun chatResetIdentity(publicKey: ByteArray): ChatUserDTO = op {
        val a = chatMe()
        if (publicKey.size != 32) throw APIError.Validation("Некорректный ключ")
        val old = chatUsers[a.id]
        if (old != null && !old.identityKey.contentEquals(publicKey)) mailbox.remove(a.id)
        ChatUserDTO(a.id, a.username, publicKey.copyOf()).also { chatUsers[a.id] = it }
    }

    override suspend fun chatFindUser(id: String): ChatUserDTO = op {
        chatMe()
        chatUsers[id] ?: throw APIError.NotFound
    }

    override suspend fun chatSend(envelope: ChatEnvelopeDTO) {
        pause()
        lock.withLock {
            val a = chatMe()
            if (envelope.senderId != a.id) throw APIError.Forbidden
            if (envelope.ciphertext.isEmpty() || envelope.ciphertext.size > 8_000_000) throw APIError.Validation("Некорректное сообщение")
            if (!chatUsers.containsKey(envelope.recipientId)) throw APIError.NotFound
            if (!chatSeen.add(Triple(envelope.senderId, envelope.recipientId, envelope.id))) return@withLock
            if (envelope.recipientId == BOT_ID) {
                val delayMs = botDelayMs
                botScope.launch { delay(delayMs); botReply(envelope) }
            } else {
                val cap = clock().plus(30, ChronoUnit.DAYS)
                val exp = envelope.expiresAt?.let { if (it.isAfter(cap)) cap else it } ?: cap
                mailbox.getOrPut(envelope.recipientId) { ArrayList() }.add(envelope.copy(expiresAt = exp))
            }
        }
    }

    override suspend fun chatFetch(limit: Int): List<ChatEnvelopeDTO> = op {
        val a = chatMe()
        val now = clock()
        (mailbox[a.id] ?: emptyList<ChatEnvelopeDTO>())
            .filter { it.expiresAt == null || it.expiresAt.isAfter(now) }
            .sortedBy { it.sentAt }
            .take(limit.coerceIn(1, 500))
    }

    override suspend fun chatAck(ids: List<String>) = op {
        val a = chatMe()
        val set = ids.toSet()
        mailbox[a.id]?.removeAll { it.id in set }
        Unit
    }

    override suspend fun chatDemoInvite(): String? =
        ChatInviteCodec.encode(BOT_ID, BOT_USERNAME, botKey.publicKey)

    private suspend fun botReply(e: ChatEnvelopeDTO) = lock.withLock {
        val user = chatUsers[e.senderId] ?: return@withLock
        val state = botSessions[user.id] ?: try {
            ChatCrypto.makeSession(botKey, user.identityKey)
        } catch (_: Exception) { return@withLock }
        // бот действительно расшифровывает входящее: если шифрование сломано, ответа не будет
        val plainIn = try { ChatCrypto.open(e.ciphertext, state, user.id, BOT_ID) } catch (_: Exception) { botSessions[user.id] = state; return@withLock }
        botSessions[user.id] = state
        // служебные действия (правка, удаление, реакция, тема, таймер) бот расшифровывает, но не отвечает на них
        val incoming = try { ChatPayload.fromBytes(plainIn) } catch (_: Exception) { return@withLock }
        if (incoming.k != null) return@withLock
        fun push(p: ChatPayload) {
            val cipher = ChatCrypto.seal(p.toBytes(), state, BOT_ID, user.id)
            mailbox.getOrPut(user.id) { ArrayList() }.add(
                ChatEnvelopeDTO(newId(), BOT_ID, user.id, ChatCrypto.VERSION, cipher, clock(), clock().plus(30, ChronoUnit.DAYS)),
            )
        }
        // каждое второе сообщение пользователя бот «лайкает»
        if (botReplyIndex % 2 == 0) push(ChatPayload(k = "react", r = e.id, e = "\u2764\uFE0F"))
        val reply = if (incoming.s != null) ChatPayload(t = "", s = "heart")
        else ChatPayload(t = BOT_REPLIES[botReplyIndex % BOT_REPLIES.size])
        botReplyIndex++
        push(reply)
        botSessions[user.id] = state
    }
    // endregion

    // region Тестовые рычаги
    /** Испортить сохранённый шифртекст файла. */
    suspend fun tamper(fileId: String) = lock.withLock {
        for (v in vaults.values) v.blobs[fileId]?.let { d ->
            if (d.isNotEmpty()) { val c = d.copyOf(); c[c.size / 2] = (c[c.size / 2].toInt() xor 0xFF).toByte(); v.blobs[fileId] = c }
        }
    }

    suspend fun setLimit(bytes: Long) = lock.withLock { limit = bytes }

    /** Сдвинуть время удаления файла в прошлое (проверка срока хранения корзины). */
    suspend fun backdate(fileId: String, days: Int) = lock.withLock {
        for (v in vaults.values) {
            val i = v.files.indexOfFirst { it.id == fileId }
            if (i >= 0) v.files[i] = v.files[i].copy(deletedAt = clock().minus(days.toLong(), ChronoUnit.DAYS))
        }
    }
    // endregion

    companion object {
        const val TRASH_RETENTION_DAYS = 30
        const val BOT_ID = "bot-alisa"
        const val BOT_USERNAME = "alisa_demo"
        val BOT_REPLIES = listOf(
            "Привет! Я демо-собеседница loKEY. Всё, что ты пишешь, шифруется на твоём телефоне.",
            "Сервер видит только набор байтов. Прочитать сообщение могу только я, потому что у меня есть общий ключ с тобой.",
            "Хочешь проверить, что нас никто не подслушивает? Открой «Код безопасности» в меню чата и сверь цифры со мной.",
            "Можешь включить исчезающие сообщения: тогда они удалятся у обоих через выбранное время.",
            "Файлы из кейсов тоже можно отправлять прямо отсюда. Они шифруются тем же ключом.",
        )
        val plans = listOf(
            PlanDTO("free", "Бесплатный", 5_000_000_000L, 0, "USD", PlanPeriod.Free),
            PlanDTO("plus_10_month", "Плюс", 10_000_000_000L, 499, "USD", PlanPeriod.Month),
            PlanDTO("pro_25_month", "Про", 25_000_000_000L, 999, "USD", PlanPeriod.Month),
            PlanDTO("max_120_month", "Макс", 120_000_000_000L, 4999, "USD", PlanPeriod.Month),
        )
    }
}
