package com.anasjumabay.lokey.core.repo

import com.anasjumabay.lokey.core.api.APIError
import com.anasjumabay.lokey.core.api.AccountDTO
import com.anasjumabay.lokey.core.api.CaseHeader
import com.anasjumabay.lokey.core.api.CaseRecordDTO
import com.anasjumabay.lokey.core.api.FileMetadata
import com.anasjumabay.lokey.core.api.FileRecordDTO
import com.anasjumabay.lokey.core.api.FileVersionDTO
import com.anasjumabay.lokey.core.api.LKJson
import com.anasjumabay.lokey.core.api.LoginRequest
import com.anasjumabay.lokey.core.api.MFAMethod
import com.anasjumabay.lokey.core.api.MFAVerifyRequest
import com.anasjumabay.lokey.core.api.PlanPeriod
import com.anasjumabay.lokey.core.api.PurchaseRequest
import com.anasjumabay.lokey.core.api.RegisterRequest
import com.anasjumabay.lokey.core.api.ReplaceFileRequest
import com.anasjumabay.lokey.core.api.SubscriptionDTO
import com.anasjumabay.lokey.core.api.SubscriptionStatus
import com.anasjumabay.lokey.core.crypto.CryptoService
import com.anasjumabay.lokey.core.crypto.KeyFormat
import com.anasjumabay.lokey.core.crypto.RecoveryWords
import com.anasjumabay.lokey.core.mock.DemoContent
import com.anasjumabay.lokey.core.mock.MockBackend
import com.anasjumabay.lokey.core.net.BackendServices
import com.anasjumabay.lokey.core.secure.SecureStore
import com.anasjumabay.lokey.core.security.DecoyVault
import com.anasjumabay.lokey.core.security.DuressPIN
import com.anasjumabay.lokey.core.security.DuressPINStore
import com.anasjumabay.lokey.core.security.SecurityEventDTO
import com.anasjumabay.lokey.core.security.SecurityEventKind
import com.anasjumabay.lokey.core.security.SecurityEventSink
import com.anasjumabay.lokey.domain.AuditEvent
import com.anasjumabay.lokey.domain.AuditKind
import com.anasjumabay.lokey.domain.CaseIcon
import com.anasjumabay.lokey.domain.CaseStorage
import com.anasjumabay.lokey.domain.DeviceSession
import com.anasjumabay.lokey.domain.ExportedKey
import com.anasjumabay.lokey.domain.FileKind
import com.anasjumabay.lokey.domain.FileSearchHit
import com.anasjumabay.lokey.domain.FileVersion
import com.anasjumabay.lokey.domain.LoginOutcome
import com.anasjumabay.lokey.domain.MFAKind
import com.anasjumabay.lokey.domain.MFASetup
import com.anasjumabay.lokey.domain.NewCaseResult
import com.anasjumabay.lokey.domain.PlanPeriodKind
import com.anasjumabay.lokey.domain.PlanSubscription
import com.anasjumabay.lokey.domain.SecurityLevel
import com.anasjumabay.lokey.domain.StoragePlan
import com.anasjumabay.lokey.domain.StorageUsage
import com.anasjumabay.lokey.domain.SubscriptionState
import com.anasjumabay.lokey.domain.UnlockMethod
import com.anasjumabay.lokey.domain.UnlockStatus
import com.anasjumabay.lokey.domain.UploadProgress
import com.anasjumabay.lokey.domain.VaultCase
import com.anasjumabay.lokey.domain.VaultError
import com.anasjumabay.lokey.domain.VaultFile
import com.anasjumabay.lokey.domain.VaultRepository
import com.anasjumabay.lokey.domain.WipePolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Репозиторий phase 1 (зеркало iOS VaultRepositoryImpl). Расшифрованные ключи и данные — только в памяти.
 *
 * @param kdfRounds null — 600 000 раундов PBKDF2; в тестах можно уменьшить.
 * @param seedDemo после входа создать 4 демо-кейса (только с MockBackend).
 */
class VaultRepositoryImpl(
    private val api: BackendServices,
    private val store: SecureStore,
    private val seedDemo: Boolean = false,
    private val kdfRounds: Int? = null,
    private val now: () -> Instant = { Instant.now() },
    /** POST /v1/security-events; null (моки) — события не отправляются. */
    private val securityEvents: SecurityEventSink? = null,
    private val duressRounds: Int = DuressPIN.DEFAULT_ROUNDS,
) : VaultRepository {

    companion object {
        const val MAX_ATTEMPTS = 5
        const val LOCKOUT_SECONDS = 300L
        const val DEMO_KEY_FINANCE = "7F3K-QX92-LM8D-A41Z-H6TP-2WRC-9VBN-E05J"
        const val DEMO_KEY_HEALTH = "4M9R-TD7X-Q2HB-8CNA-5WZ1-K3PE-V6YF-J0GD"
        const val DEMO_KDF_ROUNDS = 20_000
        private const val DECOY_FLAG = "decoy.state"
        private const val DECOY_PROFILE = "decoy.profile"
    }

    private var accountID: String? = null
    private val unlocked = ConcurrentHashMap<String, ByteArray>()
    private val records = ConcurrentHashMap<String, CaseRecordDTO>()
    private val headers = ConcurrentHashMap<String, CaseHeader>()
    private val names = ConcurrentHashMap<String, CaseHeader>()      // переживает purge — для журнала
    private val fileIndex = ConcurrentHashMap<String, FileRecordDTO>()
    private val tracker = AttemptTracker(store)
    private val wipeStore = WipePolicyStore(store)
    private val duressStore = DuressPINStore(store, duressRounds)
    @Volatile private var decoy: DecoyVault? = null
    private var seeded = false
    private var kdfOverride: Int? = kdfRounds
    private val bg = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // region Утилиты
    private suspend fun <T> mapped(op: suspend () -> T): T = try {
        op()
    } catch (e: APIError) {
        throw VaultError.from(e, now())
    } catch (e: VaultError) {
        throw e
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw VaultError.Server("Внутренняя ошибка")
    }

    private suspend fun <T> cpu(op: () -> T): T = withContext(Dispatchers.Default) { op() }
    private fun newID() = UUID.randomUUID().toString().lowercase()
    private fun headerBytes(h: CaseHeader) = h.toSortedJson().toByteArray(Charsets.UTF_8)
    private fun metaBytes(m: FileMetadata) = m.toSortedJson().toByteArray(Charsets.UTF_8)

    private suspend fun vaultKey(): ByteArray {
        if (accountID == null) accountID = mapped { api.me().id }
        val id = accountID ?: throw VaultError.NotAuthenticated
        return try { store.vaultKey(id) } catch (e: Exception) { throw VaultError.Server("Не удалось получить доступ к защищённому хранилищу") }
    }

    private suspend fun header(r: CaseRecordDTO): CaseHeader? {
        val vk = vaultKey()
        return try {
            CaseHeader.fromJson(String(CryptoService.open(r.sealedHeader, vk), Charsets.UTF_8))
        } catch (e: Exception) { null }
    }

    private fun vaultCase(r: CaseRecordDTO, h: CaseHeader?) = VaultCase(
        id = r.id, name = h?.name ?: "Кейс с другого устройства", icon = h?.icon ?: CaseIcon.Key,
        level = h?.level ?: SecurityLevel.Standard, favorite = h?.favorite ?: false, fileCount = r.fileCount,
        bytes = r.storageBytes, isUnlocked = unlocked.containsKey(r.id), updatedAt = r.updatedAt,
        isRecoverable = r.recoveryWrappedKey != null,
    )

    private suspend fun refreshRecords(): List<CaseRecordDTO> {
        val list = mapped { api.listCases() }
        for (r in list) {
            records[r.id] = r
            header(r)?.let { headers[r.id] = it; names[r.id] = it }
        }
        return list
    }

    private suspend fun record(id: String, fresh: Boolean = false): CaseRecordDTO {
        if (!fresh) records[id]?.let { return it }
        refreshRecords()
        return records[id] ?: throw VaultError.Server("Кейс не найден")
    }

    private fun key(caseID: String): ByteArray = unlocked[caseID] ?: throw VaultError.NotUnlocked

    private suspend fun fireAudit(kind: AuditKind, caseID: String?) { try { api.auditRecord(kind, caseID) } catch (_: Exception) {} }

    private fun fireAuditDetached(items: List<Pair<AuditKind, String?>>) {
        bg.launch { for ((k, c) in items) try { api.auditRecord(k, c) } catch (_: Exception) {} }
    }

    /** Fire-and-forget: ошибки сети не влияют на защиту. */
    private fun reportEvent(kind: SecurityEventKind, caseID: String?) {
        val sink = securityEvents ?: return
        val at = now()
        bg.launch { try { sink.send(SecurityEventDTO(kind.raw, caseID, at, null)) } catch (_: Exception) {} }
    }

    /** "active" — после перезапуска сразу поднимаем приманку; "exited" — из приманки вышли, реальную сессию не восстанавливаем до настоящего входа. */
    private fun decoyFlag(): String? = store.read(DECOY_FLAG)?.toString(Charsets.UTF_8)
    private fun setDecoyFlag(v: String?) { if (v != null) store.writeDurable(DECOY_FLAG, v.toByteArray(Charsets.UTF_8)) else store.delete(DECOY_FLAG) }
    private fun clearDecoy() { decoy = null; setDecoyFlag(null); store.delete(DECOY_PROFILE) }
    /** Копия публичного профиля (имя/email) на время приманки — чтобы офлайн-перезапуск не показывал «@me». */
    private fun saveDecoyProfile(a: AccountDTO) =
        store.writeDurable(DECOY_PROFILE, LKJson.encodeToString(AccountDTO.serializer(), a).toByteArray(Charsets.UTF_8))
    private fun cachedDecoyProfile(): AccountDTO? = store.read(DECOY_PROFILE)?.let {
        runCatching { LKJson.decodeFromString(AccountDTO.serializer(), String(it, Charsets.UTF_8)) }.getOrNull()
    }
    override val isDecoy: Boolean get() = decoy != null
    // endregion

    // region Сессия
    override suspend fun restoreSession(): AccountDTO? {
        when (decoyFlag()) {
            "active" -> {
                if (decoy == null) decoy = DecoyVault(now())
                // Настоящий профиль (только имя/email, без ключей и данных): иначе «@me» без почты выдаёт приманку.
                val real = try { api.restoreSession()?.account } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
                return real?.also { saveDecoyProfile(it) } ?: cachedDecoyProfile() ?: AccountDTO("decoy", "", "me", null, false, now())
            }
            "exited" -> return null
        }
        val a = try { api.restoreSession()?.account } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        accountID = a?.id
        return a
    }

    override suspend fun register(email: String, username: String, password: String): AccountDTO {
        val s = mapped { api.register(RegisterRequest(email, username, password)) }
        clearDecoy()
        accountID = s.account.id
        seedIfNeeded()
        return s.account
    }

    override suspend fun login(identifier: String, password: String): LoginOutcome {
        val r = mapped { api.login(LoginRequest(identifier, password)) }
        r.session?.let { s ->
            clearDecoy()
            accountID = s.account.id
            seedIfNeeded()
            return LoginOutcome.SignedIn(s.account)
        }
        r.mfaChallengeId?.let { return LoginOutcome.MfaRequired(it) }
        throw VaultError.Server("Пустой ответ сервера")
    }

    override suspend fun verifyMFA(challengeId: String, code: String): AccountDTO {
        val s = mapped { api.verifyMFA(MFAVerifyRequest(challengeId, code)) }
        clearDecoy()
        accountID = s.account.id
        seedIfNeeded()
        return s.account
    }

    override suspend fun requestPasswordReset(email: String) { mapped { api.requestPasswordReset(email) } }

    override suspend fun confirmPasswordReset(email: String, code: String, newPassword: String) {
        mapped { api.confirmPasswordReset(email, code, newPassword) }
    }

    override suspend fun logout() {
        // Счётчики неверных попыток НЕ сбрасываем: иначе выход и вход обнуляли бы защиту от перебора.
        unlocked.clear(); records.clear(); headers.clear(); fileIndex.clear()
        if (decoy != null) {
            // Из приманки просто выходим: настоящая сессия и данные не тронуты, но без настоящего входа не открываются.
            decoy = null; accountID = null; seeded = false
            setDecoyFlag("exited"); store.delete(DECOY_PROFILE)
            return
        }
        accountID = null
        seeded = false
        mapped { api.logout() }
    }
    // endregion

    // region Аккаунт
    override suspend fun updateBackupEmail(email: String?): AccountDTO {
        if (decoy != null) return mapped { api.me() }   // настоящий аккаунт в приманке не меняем
        return mapped { api.updateBackupEmail(email) }
    }

    override suspend fun setMFA(enabled: Boolean, method: MFAKind): MFASetup? {
        if (decoy != null) return null
        val m = if (method == MFAKind.Sms) MFAMethod.Sms else MFAMethod.Authenticator
        val d = mapped { api.setMFA(enabled, m) } ?: return null
        return MFASetup(if (d.method == MFAMethod.Sms) MFAKind.Sms else MFAKind.Authenticator, d.otpauthUri)
    }

    override suspend fun storageUsage(): StorageUsage {
        decoy?.let { d ->
            // Лимит тарифа берём настоящий, чтобы шапка «из N ГБ» не отличалась от обычного режима.
            val limit = try { api.storageUsage().limitBytes } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            return d.storageUsage(limit)
        }
        val u = mapped { api.storageUsage() }
        if (u.perCase.any { names[it.caseId] == null }) try { refreshRecords() } catch (_: Exception) {}
        return StorageUsage(u.usedBytes, u.limitBytes, u.perCase.map {
            CaseStorage(it.caseId, names[it.caseId]?.name ?: "Кейс", names[it.caseId]?.level ?: SecurityLevel.Standard, it.bytes)
        })
    }

    override suspend fun auditLog(limit: Int): List<AuditEvent> {
        decoy?.let { return it.auditLog(limit) }
        val list = mapped { api.auditList(limit) }
        if (list.any { it.caseId != null && names[it.caseId] == null }) try { refreshRecords() } catch (_: Exception) {}
        return list.map { AuditEvent(it.id, it.kind, it.caseId?.let { c -> names[c]?.name }, it.deviceName, it.at) }
    }
    // endregion

    // region Кейсы
    override suspend fun listCases(): List<VaultCase> {
        decoy?.let { return it.listCases() }
        val list = refreshRecords()
        val ids = list.map { it.id }.toSet()
        unlocked.keys.filter { it !in ids }.forEach { unlocked.remove(it) }
        return list.map { vaultCase(it, headers[it.id]) }
    }

    override suspend fun createCase(name: String, icon: CaseIcon, level: SecurityLevel): NewCaseResult {
        decoy?.let { return it.createCase(name, icon, level) }
        return makeCase(name, icon, level, null)
    }

    private suspend fun makeCase(name: String, icon: CaseIcon, level: SecurityLevel, secretIn: ByteArray?): NewCaseResult {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) throw VaultError.Validation("Введите название кейса")
        val vk = vaultKey()
        val id = newID()
        val secret = secretIn ?: KeyFormat.generateSecret()
        val ck = CryptoService.caseKey(secret)
        val words = RecoveryWords.generate()
        val h = CaseHeader(trimmed, icon, level, false, CryptoService.keyCheck(ck))
        val rounds = kdfOverride ?: CryptoService.DEFAULT_ROUNDS
        val wrapped = cpu { CryptoService.wrapSecret(secret, words, rounds) }
        val now0 = now()
        val rec = CaseRecordDTO(id, CryptoService.seal(headerBytes(h), vk), wrapped, 0, 0, 0, now0, now0, null)
        val created = mapped { api.createCase(rec) }
        store.putCaseSecret(id, secret)   // false — биометрия для кейса недоступна, это не ошибка
        unlocked[id] = ck; records[id] = created; headers[id] = h; names[id] = h
        fireAudit(AuditKind.CaseCreated, id)
        return NewCaseResult(
            vaultCase(created, h), KeyFormat.format(secret), KeyFormat.keyFileName(trimmed),
            KeyFormat.keyFileData(id, secret), words,
        )
    }

    override suspend fun updateCase(id: String, name: String?, icon: CaseIcon?, level: SecurityLevel?, favorite: Boolean?): VaultCase {
        decoy?.let { return it.updateCase(id, name, icon, level, favorite) }
        var rec = record(id, fresh = true)
        var h = headers[id] ?: throw VaultError.Server("Кейс создан на другом устройстве")
        if (name != null) {
            val t = name.trim()
            if (t.isEmpty()) throw VaultError.Validation("Введите название кейса")
            h = h.copy(name = t)
        }
        if (icon != null) h = h.copy(icon = icon)
        if (level != null) h = h.copy(level = level)
        if (favorite != null) h = h.copy(favorite = favorite)
        val expected = rec.revision
        rec = rec.copy(sealedHeader = CryptoService.seal(headerBytes(h), vaultKey()))
        val updated = mapped { api.updateCase(rec, expected) }
        records[id] = updated; headers[id] = h; names[id] = h
        return vaultCase(updated, h)
    }

    override suspend fun unlockStatus(caseID: String): UnlockStatus {
        if (decoy != null) return UnlockStatus(MAX_ATTEMPTS, null)
        val wipe = wipeStore.load()
        var st = tracker.state(caseID)
        val until = st.lockedUntilMs
        if (until != null) {
            if (until > now().toEpochMilli()) return UnlockStatus(0, Instant.ofEpochMilli(until))
            tracker.setLockedUntil(caseID, null)
            // Со стиранием счётчик живёт до успешного открытия, иначе N > 5 недостижимо.
            if (!wipe.enabled) tracker.reset(caseID)
            st = tracker.state(caseID)
        }
        val left = if (wipe.enabled) wipe.clamped.maxAttempts - st.failures else MAX_ATTEMPTS - st.failures
        return UnlockStatus(maxOf(0, left), null)
    }

    override suspend fun unlockCase(id: String, method: UnlockMethod) {
        // В приманке любой формально верный способ открывает кейс: «ошибка» выдала бы подмену.
        decoy?.let { d ->
            if (method is UnlockMethod.KeyString && runCatching { KeyFormat.parse(method.value) }.isFailure &&
                !DuressPIN.isFormatValid(method.value)
            ) throw VaultError.InvalidKeyFormat
            d.unlock(id); return
        }
        val wipe = wipeStore.load()
        tracker.state(id).lockedUntilMs?.let { u ->
            if (u > now().toEpochMilli()) throw VaultError.LockedOut(Instant.ofEpochMilli(u))
            tracker.setLockedUntil(id, null)
            if (!wipe.enabled) tracker.reset(id)
        }
        val rec = record(id)
        val h = headers[id] ?: header(rec) ?: throw VaultError.Server("Кейс создан на другом устройстве")
        val secret: ByteArray = when (method) {
            UnlockMethod.Biometrics -> store.getCaseSecret(id, "Открыть кейс loKEY") ?: throw VaultError.BiometricsFailed
            is UnlockMethod.KeyString -> KeyFormat.parse(method.value)
            is UnlockMethod.KeyFile -> {
                val f = KeyFormat.parseKeyFile(method.data)
                // Ключ-файл другого кейса — не попытка подбора: просто отказ, счётчик не трогаем.
                if (f.caseID != id) throw VaultError.InvalidKeyFormat
                f.secret
            }
        }
        val ck = CryptoService.caseKey(secret)
        if (CryptoService.keyCheck(ck) != h.keyCheck) {
            val n = tracker.recordFailure(id).failures
            fireAudit(AuditKind.UnlockFailed, id)
            when (val dec = AttemptDecision.after(n, wipe, MAX_ATTEMPTS)) {
                AttemptDecision.Wipe -> {
                    wipeLocal(id)
                    reportEvent(SecurityEventKind.CaseWiped, id)
                    throw VaultError.LocalKeyWiped
                }
                AttemptDecision.Lock -> {
                    val until = now().plusSeconds(LOCKOUT_SECONDS)
                    tracker.setLockedUntil(id, until.toEpochMilli())
                    reportEvent(SecurityEventKind.TooManyAttempts, id)
                    throw VaultError.LockedOut(until)
                }
                is AttemptDecision.Wrong -> throw VaultError.WrongKey(dec.attemptsLeft)
            }
        }
        tracker.reset(id)
        unlocked[id] = ck
        // Секрет для биометрии пересохраняется при каждом успешном открытии ключом (после смены биометрии ключ Keystore мог стать недействительным).
        if (method !is UnlockMethod.Biometrics) store.putCaseSecret(id, secret)
        fireAudit(AuditKind.CaseUnlocked, id)
    }

    /** Стирает ЛОКАЛЬНЫЕ следы кейса: секрет биометрии, ключ/заголовок/индекс файлов в памяти. Копия на сервере и 12 слов остаются. */
    private fun wipeLocal(id: String) {
        store.removeCaseSecret(id)
        tracker.reset(id)
        unlocked.remove(id); headers.remove(id); names.remove(id)
        fileIndex.entries.removeAll { it.value.caseId == id }
    }

    override suspend fun recoverCase(id: String, words: List<String>) {
        decoy?.let { it.unlock(id); return }
        val rec = record(id, fresh = true)
        // Фраза проверяется самим AES-GCM в unwrapSecret. Заголовок может быть недоступен на новом устройстве — это не мешает.
        val wrapped = rec.recoveryWrappedKey ?: throw VaultError.RecoveryFailed
        val secret = try { cpu { CryptoService.unwrapSecret(wrapped, words) } } catch (e: Exception) { throw VaultError.RecoveryFailed }
        if (secret.size != KeyFormat.SECRET_LENGTH) throw VaultError.RecoveryFailed
        val ck = CryptoService.caseKey(secret)
        val known = headers[id]
        if (known != null && CryptoService.keyCheck(ck) != known.keyCheck) throw VaultError.RecoveryFailed
        unlocked[id] = ck
        if (known == null) {
            // Заводим заголовок на этом устройстве (имя временное), чтобы кейс потом открывался и ключом, и биометрией.
            val fresh = CaseHeader("Восстановленный кейс", CaseIcon.Key, SecurityLevel.Standard, false, CryptoService.keyCheck(ck))
            try {
                val r = record(id, fresh = true)
                val sealed = CryptoService.seal(headerBytes(fresh), vaultKey())
                val updated = mapped { api.updateCase(r.copy(sealedHeader = sealed), r.revision) }
                records[id] = updated; headers[id] = fresh; names[id] = fresh
            } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        }
        tracker.reset(id)
        store.putCaseSecret(id, secret)
        fireAudit(AuditKind.KeyRecovered, id)
    }

    override suspend fun lockCase(id: String) {
        decoy?.let { it.lock(id); return }
        if (unlocked.remove(id) == null) return
        fireAuditDetached(listOf(AuditKind.CaseLocked to id))
    }

    override suspend fun lockAll() {
        decoy?.let { it.lockAll(); return }
        val ids = unlocked.keys.toList()
        unlocked.clear()
        fireAuditDetached(ids.map { AuditKind.CaseLocked to it })
    }

    override suspend fun exportKey(caseID: String): ExportedKey {
        decoy?.let { return it.exportKey(caseID) }
        key(caseID)
        val s = try { store.getCaseSecret(caseID, "Показать ключ кейса", quick = true) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            ?: throw VaultError.Server("Ключ недоступен на этом устройстве")
        val name = names[caseID]?.name ?: "key"
        return ExportedKey(KeyFormat.format(s), KeyFormat.keyFileName(name), KeyFormat.keyFileData(caseID, s))
    }

    override suspend fun purgeCase(id: String) {
        decoy?.let { it.purge(id); return }
        mapped { api.purgeCase(id) }
        unlocked.remove(id); records.remove(id); headers.remove(id)
        fileIndex.entries.removeAll { it.value.caseId == id }
        store.removeCaseSecret(id)
        tracker.reset(id)
        fireAudit(AuditKind.CaseDeleted, id)
    }
    // endregion

    // region Файлы
    private fun metadata(r: FileRecordDTO, k: ByteArray): FileMetadata = try {
        FileMetadata.fromJson(String(CryptoService.open(r.sealedMetadata, k), Charsets.UTF_8))
    } catch (e: Exception) { throw VaultError.IntegrityFailed(r.id) }

    private fun vaultFile(r: FileRecordDTO, m: FileMetadata?) = VaultFile(
        id = r.id, caseID = r.caseId, name = m?.name ?: "Зашифрованный файл", kind = m?.kind ?: FileKind.Other,
        bytes = m?.plainBytes ?: r.ciphertextSize, note = m?.note, favorite = m?.favorite ?: false,
        offline = m?.offline ?: false, createdAt = r.createdAt, deletedAt = r.deletedAt, ocr = m?.ocrText,
    )

    private fun decodeList(list: List<FileRecordDTO>, k: ByteArray?): List<VaultFile> = list.map { r ->
        fileIndex[r.id] = r
        vaultFile(r, k?.let { runCatching { metadata(r, it) }.getOrNull() })
    }

    override suspend fun listFiles(caseID: String): List<VaultFile> {
        decoy?.let { return it.listFiles(caseID) }
        val k = key(caseID)
        return decodeList(mapped { api.listFiles(caseID) }, k)
    }

    override suspend fun favoriteFiles(): List<VaultFile> {
        decoy?.let { return it.favoriteFiles() }
        val out = ArrayList<VaultFile>()
        for (id in unlocked.keys.sorted()) if (unlocked.containsKey(id)) out += listFiles(id).filter { it.favorite }
        return out
    }

    override suspend fun addFile(
        caseID: String, name: String, kind: FileKind, data: ByteArray, note: String?, ocrText: String?,
        progress: (UploadProgress) -> Unit,
    ): VaultFile {
        decoy?.let {
            progress(UploadProgress(UploadProgress.Stage.Encrypting, 1.0))
            val f = it.addFile(caseID, name, kind, data, note, ocrText)
            progress(UploadProgress(UploadProgress.Stage.Done, 1.0))
            return f
        }
        val k = key(caseID)
        progress(UploadProgress(UploadProgress.Stage.Encrypting, 0.0))
        val usage = mapped { api.storageUsage() }
        if (usage.usedBytes + data.size + CryptoService.SEAL_OVERHEAD > usage.limitBytes) throw VaultError.QuotaExceeded(usage.limitBytes)
        val contentSha = cpu { CryptoService.sha256Hex(data) }
        val meta = FileMetadata(name, kind, data.size.toLong(), note, false, false, contentSha, ocrText)
        val (blob, sha, sealedMeta) = cpu {
            val b = CryptoService.seal(data, k)
            Triple(b, CryptoService.sha256Hex(b), CryptoService.seal(metaBytes(meta), k))
        }
        val now0 = now()
        val rec = FileRecordDTO(newID(), caseID, sealedMeta, blob.size.toLong(), sha, 0, now0, now0, null)
        progress(UploadProgress(UploadProgress.Stage.Encrypting, 1.0))
        val created = mapped { api.createFile(rec) }
        progress(UploadProgress(UploadProgress.Stage.Uploading, 0.0))
        try {
            mapped { api.uploadCiphertext(created.id, blob, sha) { progress(UploadProgress(UploadProgress.Stage.Uploading, it)) } }
        } catch (e: Exception) {
            try { api.purgeFile(created.id) } catch (_: Exception) {}
            throw e
        }
        progress(UploadProgress(UploadProgress.Stage.Verifying, 0.5))
        if (created.ciphertextSha256 != sha) throw VaultError.Server("Не удалось проверить целостность при загрузке")
        progress(UploadProgress(UploadProgress.Stage.Verifying, 1.0))
        progress(UploadProgress(UploadProgress.Stage.Done, 1.0))
        fileIndex[created.id] = created
        return vaultFile(created, meta)
    }

    private suspend fun locate(id: String): FileRecordDTO {
        fileIndex[id]?.let { return it }
        for (c in refreshRecords()) mapped { api.listFiles(c.id) }.forEach { fileIndex[it.id] = it }
        mapped { api.listTrash() }.forEach { fileIndex[it.id] = it }
        return fileIndex[id] ?: throw VaultError.Server("Не найдено")
    }

    private suspend fun freshRecord(id: String): FileRecordDTO {
        var r = locate(id)
        val list = mapped { api.listFiles(r.caseId) }
        list.firstOrNull { it.id == id }?.let { r = it; fileIndex[id] = it }
        return r
    }

    /** Скачать, проверить хэши, расшифровать. Порядок: sha(blob) -> open -> sha(plain). */
    private suspend fun fetchPlain(r: FileRecordDTO): Pair<ByteArray, FileMetadata> {
        val k = key(r.caseId)
        val blob = mapped { api.downloadCiphertext(r.id) }
        return cpu {
            if (CryptoService.sha256Hex(blob) != r.ciphertextSha256) throw VaultError.IntegrityFailed(r.id)
            val plain = try { CryptoService.open(blob, k) } catch (e: Exception) { throw VaultError.IntegrityFailed(r.id) }
            val m = metadata(r, k)
            if (CryptoService.sha256Hex(plain) != m.contentSha256) throw VaultError.IntegrityFailed(r.id)
            plain to m
        }
    }

    override suspend fun openFile(id: String): ByteArray {
        decoy?.let { return it.openFile(id) }
        val r = locate(id)
        key(r.caseId)
        return fetchPlain(r).first
    }

    override suspend fun updateFile(id: String, name: String?, note: String?, favorite: Boolean?, offline: Boolean?): VaultFile {
        decoy?.let { return it.updateFile(id, name, note, favorite, offline) }
        var r = locate(id)
        val k = key(r.caseId)
        mapped { api.listFiles(r.caseId) }.firstOrNull { it.id == id }?.let { r = it }
        var m = metadata(r, k)
        if (name != null) m = m.copy(name = name)
        if (note != null) m = m.copy(note = note.ifEmpty { null })
        if (favorite != null) m = m.copy(favorite = favorite)
        if (offline != null) m = m.copy(offline = offline)
        val expected = r.revision
        r = r.copy(sealedMetadata = CryptoService.seal(metaBytes(m), k))
        val updated = mapped { api.updateFile(r, expected) }
        fileIndex[id] = updated
        return vaultFile(updated, m)
    }

    override suspend fun moveFiles(ids: List<String>, toCaseID: String) {
        decoy?.let { it.moveFiles(ids, toCaseID); return }
        val target = key(toCaseID)
        val recs = ArrayList<FileRecordDTO>()
        for (id in ids) {
            val r = locate(id)
            key(r.caseId)
            if (r.caseId != toCaseID) recs.add(r)
        }
        val usage = mapped { api.storageUsage() }
        if (usage.usedBytes + recs.sumOf { it.ciphertextSize } > usage.limitBytes) throw VaultError.QuotaExceeded(usage.limitBytes)
        for (r in recs) {
            val (plain, m) = fetchPlain(r)
            val (blob, sha, sealedMeta) = cpu {
                val b = CryptoService.seal(plain, target)
                Triple(b, CryptoService.sha256Hex(b), CryptoService.seal(metaBytes(m), target))
            }
            val now0 = now()
            val rec = FileRecordDTO(newID(), toCaseID, sealedMeta, blob.size.toLong(), sha, 0, now0, now0, null)
            val created = mapped { api.createFile(rec) }
            try {
                mapped { api.uploadCiphertext(created.id, blob, sha) {} }
            } catch (e: Exception) {
                try { api.purgeFile(created.id) } catch (_: Exception) {}
                throw e
            }
            fileIndex[created.id] = created
            mapped { api.softDelete(r.id) }
            fileIndex.remove(r.id)
        }
    }

    override suspend fun trashFiles(ids: List<String>) {
        decoy?.let { it.trashFiles(ids); return }
        for (id in ids) { mapped { api.softDelete(id) }; fileIndex.remove(id) }
    }

    override suspend fun listTrash(): List<VaultFile> =
        decoy?.listTrash() ?: mapped { api.listTrash() }.map { r ->
            fileIndex[r.id] = r
            vaultFile(r, unlocked[r.caseId]?.let { runCatching { metadata(r, it) }.getOrNull() })
        }

    override suspend fun restoreFile(id: String) {
        decoy?.let { it.restoreFile(id); return }
        fileIndex[id] = mapped { api.restoreFile(id) }
    }

    override suspend fun purgeFile(id: String) {
        decoy?.let { it.purgeFile(id); return }
        mapped { api.purgeFile(id) }
        fileIndex.remove(id)
    }
    // endregion

    // region Версии
    override suspend fun listVersions(fileID: String): List<FileVersion> {
        decoy?.let { return it.listVersions(fileID) }
        val r = freshRecord(fileID)
        val k = key(r.caseId)
        val cur = metadata(r, k)
        val out = arrayListOf(FileVersion("current", cur.name, cur.kind, cur.plainBytes, r.updatedAt, true))
        for (v in mapped { api.listVersions(fileID) }) {
            val m = runCatching { FileMetadata.fromJson(String(CryptoService.open(v.sealedMetadata, k), Charsets.UTF_8)) }.getOrNull()
            out.add(FileVersion(v.id, m?.name ?: "Версия", m?.kind ?: FileKind.Other, m?.plainBytes ?: v.ciphertextSize, v.createdAt, false))
        }
        return out
    }

    override suspend fun replaceFileContent(fileID: String, data: ByteArray, progress: (UploadProgress) -> Unit): VaultFile {
        decoy?.let {
            progress(UploadProgress(UploadProgress.Stage.Encrypting, 1.0))
            val f = it.replaceFileContent(fileID, data)
            progress(UploadProgress(UploadProgress.Stage.Done, 1.0))
            return f
        }
        val r = freshRecord(fileID)
        val k = key(r.caseId)
        progress(UploadProgress(UploadProgress.Stage.Encrypting, 0.0))
        val m0 = metadata(r, k)
        val (blob, sha, sealedMeta, m) = cpu {
            val mm = m0.copy(plainBytes = data.size.toLong(), contentSha256 = CryptoService.sha256Hex(data))
            val b = CryptoService.seal(data, k)
            Quad(b, CryptoService.sha256Hex(b), CryptoService.seal(metaBytes(mm), k), mm)
        }
        val req = ReplaceFileRequest(sealedMeta, blob.size.toLong(), sha, r.revision)
        progress(UploadProgress(UploadProgress.Stage.Encrypting, 1.0))
        val updated = mapped { api.replaceContent(fileID, req) }
        try {
            progress(UploadProgress(UploadProgress.Stage.Uploading, 0.0))
            mapped { api.uploadCiphertext(fileID, blob, sha) { progress(UploadProgress(UploadProgress.Stage.Uploading, it)) } }
        } catch (e: Exception) {
            // Откат: возвращаем прежнюю версию, чтобы у файла не осталось «пустого» содержимого.
            try {
                api.listVersions(fileID).firstOrNull()?.let { prev -> fileIndex[fileID] = api.restoreVersion(fileID, prev.id) }
            } catch (_: Exception) {}
            throw e
        }
        progress(UploadProgress(UploadProgress.Stage.Done, 1.0))
        fileIndex[fileID] = updated
        return vaultFile(updated, m)
    }

    override suspend fun openVersion(fileID: String, versionID: String): ByteArray {
        decoy?.let { return it.openVersion(fileID, versionID) }
        val r = freshRecord(fileID)
        val k = key(r.caseId)
        if (versionID == "current") return fetchPlain(r).first
        val v: FileVersionDTO = mapped { api.listVersions(fileID) }.firstOrNull { it.id == versionID }
            ?: throw VaultError.Server("Версия не найдена")
        val blob = mapped { api.downloadVersionCiphertext(versionID) }
        return cpu {
            if (CryptoService.sha256Hex(blob) != v.ciphertextSha256) throw VaultError.IntegrityFailed(fileID)
            val plain = try { CryptoService.open(blob, k) } catch (e: Exception) { throw VaultError.IntegrityFailed(fileID) }
            // Сервер задаёт ciphertextSha256 сам, поэтому сверяем ещё и хэш открытого содержимого из запечатанных метаданных версии.
            val meta = try { FileMetadata.fromJson(String(CryptoService.open(v.sealedMetadata, k), Charsets.UTF_8)) }
            catch (e: Exception) { throw VaultError.IntegrityFailed(fileID) }
            if (CryptoService.sha256Hex(plain) != meta.contentSha256) throw VaultError.IntegrityFailed(fileID)
            plain
        }
    }

    override suspend fun restoreVersion(fileID: String, versionID: String): VaultFile {
        decoy?.let { return it.restoreVersion(fileID, versionID) }
        val r = freshRecord(fileID)
        val k = key(r.caseId)
        val updated = mapped { api.restoreVersion(fileID, versionID) }
        fileIndex[fileID] = updated
        return vaultFile(updated, runCatching { metadata(updated, k) }.getOrNull())
    }
    // endregion

    // region Сеансы и тарифы
    override suspend fun listSessions(): List<DeviceSession> {
        if (decoy != null) {
            val t = now()
            return listOf(DeviceSession("local", "Этот телефон", "android", null, null, t.minusSeconds(86_400L * 12), t, true))
        }
        return mapped { api.listSessions() }.map {
            DeviceSession(it.id, it.deviceName, it.platform, it.appVersion, it.approxLocation, it.createdAt, it.lastActiveAt, it.isCurrent)
        }
    }

    override suspend fun revokeSession(id: String) { if (decoy != null) return; mapped { api.revokeSession(id) } }
    override suspend fun revokeOtherSessions() { if (decoy != null) return; mapped { api.revokeOtherSessions() } }

    private fun sub(d: SubscriptionDTO) = PlanSubscription(
        d.planId,
        when (d.status) { SubscriptionStatus.Active -> SubscriptionState.Active; SubscriptionStatus.Cancelled -> SubscriptionState.Cancelled; SubscriptionStatus.Expired -> SubscriptionState.Expired },
        d.renewsAt,
    )

    override suspend fun plans(): List<StoragePlan> = mapped { api.plans() }.map {
        StoragePlan(
            it.id, it.title, it.storageBytes, it.priceMinor, it.currency,
            when (it.period) { PlanPeriod.Free -> PlanPeriodKind.Free; PlanPeriod.Month -> PlanPeriodKind.Month; PlanPeriod.Year -> PlanPeriodKind.Year },
        )
    }

    override suspend fun subscription(): PlanSubscription = sub(mapped { api.subscription() })
    override suspend fun purchase(planID: String, transaction: String?): PlanSubscription {
        if (decoy != null) return subscription()
        return sub(mapped { api.purchase(PurchaseRequest(planID, transaction)) })
    }
    override suspend fun cancelSubscription(): PlanSubscription {
        if (decoy != null) return subscription()
        return sub(mapped { api.cancelSubscription() })
    }
    // endregion

    // region Безопасность
    override val duressEnabled: Boolean get() = decoy == null && duressStore.isSet

    override suspend fun setDuressPIN(pin: String?) {
        if (decoy != null) return   // в приманке настройки «под принуждением» не меняются
        if (pin != null) cpu { duressStore.save(pin) } else duressStore.clear()
    }

    override suspend fun unlockAppWithDuress(pin: String): Boolean {
        if (decoy != null) return DuressPIN.isFormatValid(pin)
        if (!cpu { duressStore.matches(pin) }) return false
        // Реальные ключи и данные из памяти убираем и не трогаем, пока приманка включена.
        unlocked.clear(); records.clear(); headers.clear(); names.clear(); fileIndex.clear()
        try { saveDecoyProfile(api.me()) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        decoy = DecoyVault(now())
        setDecoyFlag("active")
        reportEvent(SecurityEventKind.DuressUnlock, null)
        return true
    }

    override val wipePolicy: WipePolicy get() = if (decoy != null) WipePolicy.Off else wipeStore.load()

    override suspend fun setWipePolicy(policy: WipePolicy) {
        if (decoy != null) return
        wipeStore.save(policy)
    }
    // endregion

    // region Поиск
    override suspend fun searchAll(query: String): List<FileSearchHit> {
        decoy?.let { return it.search(query) }
        val sources = ArrayList<Pair<VaultCase, List<VaultFile>>>()
        for (id in unlocked.keys.sorted()) {
            val rec = records[id] ?: continue
            if (rec.deletedAt != null) continue
            val files = try { listFiles(id) } catch (e: CancellationException) { throw e } catch (_: Exception) { continue }
            sources.add(vaultCase(rec, headers[id]) to files)
        }
        return FileSearch.hits(query, sources)
    }

    override suspend fun searchSkippedLockedCount(): Int =
        if (decoy != null) 0 else records.values.count { it.deletedAt == null && !unlocked.containsKey(it.id) }
    // endregion

    // region Демо-данные
    private class DemoFile(val name: String, val kind: FileKind, val note: String? = null, val fav: Boolean = false, val offline: Boolean = false)
    private class DemoCase(val name: String, val icon: CaseIcon, val level: SecurityLevel, val key: String?, val stayOpen: Boolean, val files: List<DemoFile>)

    private suspend fun seedIfNeeded() {
        if (!seedDemo || seeded) return
        seeded = true
        val existing = try { api.listCases() } catch (e: CancellationException) { throw e } catch (_: Exception) { return }
        if (existing.isNotEmpty()) return
        val mock = api as? MockBackend
        mock?.latencyEnabled = false
        val savedKdf = kdfOverride
        kdfOverride = DEMO_KDF_ROUNDS
        try {
            val plan = listOf(
                DemoCase("Документы", CaseIcon.Document, SecurityLevel.Critical, null, true, listOf(
                    DemoFile("Паспорт", FileKind.Pdf, "Действует до 2031. Оригинал — в сейфе дома.", fav = true, offline = true),
                    DemoFile("ID-карта, лицевая сторона", FileKind.Jpg),
                    DemoFile("Договор аренды", FileKind.Pdf, "скан до ремонта"),
                    DemoFile("Свидетельство о рождении", FileKind.Pdf),
                    DemoFile("Водительское удостоверение", FileKind.Heic),
                    DemoFile("Полис ОМС", FileKind.Jpg, fav = true),
                )),
                DemoCase("Финансы", CaseIcon.Wallet, SecurityLevel.Sensitive, DEMO_KEY_FINANCE, false, listOf(
                    DemoFile("Выписка по счёту", FileKind.Pdf), DemoFile("Налоговая декларация", FileKind.Pdf), DemoFile("Чек на технику", FileKind.Jpg),
                )),
                DemoCase("Медицина", CaseIcon.Health, SecurityLevel.Sensitive, DEMO_KEY_HEALTH, false, listOf(
                    DemoFile("Результаты анализов", FileKind.Pdf), DemoFile("Рецепт", FileKind.Jpg),
                )),
                DemoCase("Семейный архив", CaseIcon.Home, SecurityLevel.Standard, null, true, listOf(
                    DemoFile("Фото с отпуска", FileKind.Jpg), DemoFile("Родословная", FileKind.Pdf),
                    DemoFile("Новый год 2024", FileKind.Jpg), DemoFile("Письмо бабушки", FileKind.Pdf),
                )),
            )
            for (c in plan) {
                val res = try { makeCase(c.name, c.icon, c.level, c.key?.let { KeyFormat.parse(it) }) }
                catch (e: CancellationException) { throw e } catch (_: Exception) { continue }
                val cid = res.vaultCase.id
                c.files.forEachIndexed { i, f ->
                    try {
                        val data = cpu { if (f.kind == FileKind.Pdf) DemoContent.pdf(f.name) else DemoContent.jpeg(f.name, DemoContent.tints[i % DemoContent.tints.size]) }
                        val vf = addFile(cid, f.name, f.kind, data, f.note, null) {}
                        if (f.fav || f.offline) updateFile(vf.id, favorite = f.fav, offline = f.offline)
                    } catch (e: CancellationException) { throw e } catch (_: Exception) {}
                }
                if (!c.stayOpen) unlocked.remove(cid)
            }
        } finally {
            mock?.latencyEnabled = true
            kdfOverride = savedKdf
        }
    }
    // endregion
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
