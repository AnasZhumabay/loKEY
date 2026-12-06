package com.anasjumabay.lokey.domain

import com.anasjumabay.lokey.core.api.APIError
import com.anasjumabay.lokey.core.api.AccountDTO
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.Instant

// Модели, которые видит UI. Уже РАСШИФРОВАНЫ на устройстве и никогда не уходят на сервер.

/** Сериализатор enum по "сырому" имени (wire-формат), независимо от naming strategy. */
abstract class RawEnumSerializer<E : Enum<E>>(
    serialName: String,
    private val values: Array<E>,
    private val rawOf: (E) -> String,
) : KSerializer<E> {
    override val descriptor = PrimitiveSerialDescriptor(serialName, PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: E) = encoder.encodeString(rawOf(value))
    override fun deserialize(decoder: Decoder): E {
        val s = decoder.decodeString()
        return values.firstOrNull { rawOf(it) == s } ?: throw SerializationException("Unknown ${descriptor.serialName}: $s")
    }
}

object CaseIconSerializer : RawEnumSerializer<CaseIcon>("CaseIcon", CaseIcon.entries.toTypedArray(), { it.raw })
object FileKindSerializer : RawEnumSerializer<FileKind>("FileKind", FileKind.entries.toTypedArray(), { it.raw })
object SecurityLevelSerializer : RawEnumSerializer<SecurityLevel>("SecurityLevel", SecurityLevel.entries.toTypedArray(), { it.raw })
object AuditKindSerializer : RawEnumSerializer<AuditKind>("AuditKind", AuditKind.entries.toTypedArray(), { it.raw })

@Serializable(with = CaseIconSerializer::class)
enum class CaseIcon(val raw: String, val title: String) {
    Document("document", "Документы"),
    Wallet("wallet", "Финансы"),
    Health("health", "Здоровье"),
    Home("home", "Дом"),
    Travel("travel", "Поездки"),
    Work("work", "Работа"),
    Photo("photo", "Фото"),
    Key("key", "Ключи");

    companion object { fun fromRaw(s: String): CaseIcon? = entries.firstOrNull { it.raw == s } }
}

@Serializable(with = FileKindSerializer::class)
enum class FileKind(val raw: String, val label: String) {
    Pdf("pdf", "PDF"),
    Jpg("jpg", "JPG"),
    Heic("heic", "HEIC"),
    Png("png", "PNG"),
    Video("video", "MOV"),
    Note("note", "NOTE"),
    Password("password", "PASS"),
    Card("card", "CARD"),
    Other("other", "FILE");

    companion object { fun fromRaw(s: String): FileKind? = entries.firstOrNull { it.raw == s } }
}

/** title как на iOS: STANDARD / SENSITIVE / CRITICAL (tint в UI: muted / purple / warn). */
@Serializable(with = SecurityLevelSerializer::class)
enum class SecurityLevel(val raw: String, val title: String) {
    Standard("standard", "STANDARD"),
    Sensitive("sensitive", "SENSITIVE"),
    Critical("critical", "CRITICAL");

    companion object { fun fromRaw(s: String): SecurityLevel? = entries.firstOrNull { it.raw == s } }
}

@Serializable(with = AuditKindSerializer::class)
enum class AuditKind(val raw: String, val title: String, val mergedTitle: String) {
    Login("login", "Вход выполнен", "Вход выполнен"),
    Logout("logout", "Выход из аккаунта", "Выход из аккаунта"),
    LoginFailed("loginFailed", "Неудачная попытка входа", "Неудачные попытки входа"),
    CaseCreated("caseCreated", "Кейс создан", "Кейс создан"),
    CaseUnlocked("caseUnlocked", "Кейс открыт", "Кейс открыт"),
    CaseLocked("caseLocked", "Кейс закрыт", "Кейс закрыт"),
    UnlockFailed("unlockFailed", "Неверный ключ", "Неверные ключи"),
    CaseDeleted("caseDeleted", "Кейс удалён", "Кейс удалён"),
    FileAdded("fileAdded", "Файл добавлен", "Файлы добавлены"),
    FileTrashed("fileTrashed", "Файл удалён", "Файлы удалены"),
    FileRestored("fileRestored", "Файл восстановлен", "Файлы восстановлены"),
    KeyRecovered("keyRecovered", "Доступ восстановлен", "Доступ восстановлен"),
    MfaChanged("mfaChanged", "Двухфакторная защита изменена", "Двухфакторная защита изменена");

    companion object { fun fromRaw(s: String): AuditKind? = entries.firstOrNull { it.raw == s } }
}

data class VaultCase(
    val id: String,
    val name: String,
    val icon: CaseIcon,
    val level: SecurityLevel,
    val favorite: Boolean,
    val fileCount: Int,
    val bytes: Long,
    val isUnlocked: Boolean,
    val updatedAt: Instant,
    /** Есть ли фраза восстановления на сервере. */
    val isRecoverable: Boolean,
)

data class VaultFile(
    val id: String,
    val caseID: String,
    val name: String,
    val kind: FileKind,
    val bytes: Long,
    val note: String? = null,
    val favorite: Boolean,
    val offline: Boolean,
    val createdAt: Instant,
    val deletedAt: Instant? = null,
    /** Распознанный текст скана. */
    val ocr: String? = null,
)

data class CaseStorage(val caseID: String, val name: String, val level: SecurityLevel, val bytes: Long) {
    val id: String get() = caseID
}

data class StorageUsage(val usedBytes: Long, val limitBytes: Long, val perCase: List<CaseStorage>) {
    val fraction: Double get() = if (limitBytes > 0) minOf(1.0, usedBytes.toDouble() / limitBytes.toDouble()) else 0.0
    val freeBytes: Long get() = maxOf(0L, limitBytes - usedBytes)
}

data class AuditEvent(
    val id: String,
    val kind: AuditKind,
    val caseName: String?,
    val deviceName: String,
    val at: Instant,
)

/** Результат создания кейса: ключ показывается пользователю ОДИН раз. */
class NewCaseResult(
    val vaultCase: VaultCase,
    /** «7F3K-QX92-LM8D-A41Z-H6TP-2WRC-9VBN-E05J» */
    val keyString: String,
    val keyFileName: String,
    val keyFileData: ByteArray,
    /** 12 слов восстановления. */
    val recoveryWords: List<String>,
)

class ExportedKey(val keyString: String, val fileName: String, val fileData: ByteArray)

sealed interface UnlockMethod {
    data object Biometrics : UnlockMethod
    data class KeyString(val value: String) : UnlockMethod
    class KeyFile(val data: ByteArray) : UnlockMethod
}

/** Политика экстренного стирания ключа кейса: после [maxAttempts] неверных попыток подряд локальный ключ удаляется. */
data class WipePolicy(val enabled: Boolean, val maxAttempts: Int) {
    /** Приводит число попыток к допустимому диапазону 3…10. */
    val clamped: WipePolicy get() = WipePolicy(enabled, maxAttempts.coerceIn(ALLOWED_RANGE))
    fun shouldWipe(failures: Int): Boolean = enabled && failures >= clamped.maxAttempts

    companion object {
        val ALLOWED_RANGE = 3..10
        val Off = WipePolicy(false, 5)
    }
}

data class UnlockStatus(val attemptsLeft: Int, val lockedUntil: Instant? = null)

data class UploadProgress(val stage: Stage, /** 0..1 внутри текущего этапа */ val fraction: Double) {
    enum class Stage { Encrypting, Uploading, Verifying, Done }
}

sealed interface LoginOutcome {
    data class SignedIn(val account: AccountDTO) : LoginOutcome
    data class MfaRequired(val challengeId: String) : LoginOutcome
}

data class DeviceSession(
    val id: String,
    val deviceName: String,
    val platform: String,
    val appVersion: String? = null,
    val approxLocation: String? = null,
    val createdAt: Instant,
    val lastActiveAt: Instant,
    val isCurrent: Boolean,
)

data class FileVersion(
    val id: String,
    val name: String,
    val kind: FileKind,
    val bytes: Long,
    val createdAt: Instant,
    val isCurrent: Boolean,
)

enum class PlanPeriodKind { Free, Month, Year }

data class StoragePlan(
    val id: String,
    val title: String,
    val storageBytes: Long,
    val priceMinor: Int,
    val currency: String,
    val period: PlanPeriodKind,
)

enum class SubscriptionState { Active, Cancelled, Expired }

data class PlanSubscription(val planID: String, val state: SubscriptionState, val renewsAt: Instant? = null)

enum class MFAKind { Authenticator, Sms }

data class MFASetup(val kind: MFAKind, val otpauthUri: String? = null)

data class FileSearchHit(
    val id: String,
    val fileId: String,
    val caseId: String,
    val caseName: String,
    val fileName: String,
    val snippet: String?,
    val matchedInOCR: Boolean,
    val caseIsUnlocked: Boolean,
)

/** Все ошибки, которые видит UI. Тексты для пользователя — в [message] (копия iOS VaultError.message). */
sealed class VaultError : Exception() {
    abstract override val message: String

    data class WrongKey(val attemptsLeft: Int) : VaultError() {
        override val message get() = "Ключ не подошёл. Осталось попыток: $attemptsLeft"
    }
    data object InvalidKeyFormat : VaultError() {
        override val message get() = "Ключ неполный или в неверном формате"
    }
    data class LockedOut(val until: Instant) : VaultError() {
        override val message get() = "Кейс заблокирован из-за неверных попыток"
    }
    data object NotUnlocked : VaultError() {
        override val message get() = "Сначала откройте кейс"
    }
    data class IntegrityFailed(val fileID: String) : VaultError() {
        override val message get() = "Файл изменён или повреждён"
    }
    data class QuotaExceeded(val limitBytes: Long) : VaultError() {
        override val message get() = "Не хватает места в хранилище. Освободите место или выберите тариф"
    }
    data object NotAuthenticated : VaultError() {
        override val message get() = "Войдите в аккаунт"
    }
    data object MfaInvalid : VaultError() {
        override val message get() = "Неверный код подтверждения"
    }
    data object RecoveryFailed : VaultError() {
        override val message get() = "Фразы восстановления не подошли"
    }
    data object BiometricsFailed : VaultError() {
        override val message get() = "Face ID не удалось"
    }
    /** После N неверных попыток локальный ключ кейса стёрт с этого устройства. */
    data object LocalKeyWiped : VaultError() {
        override val message get() = "Ключ этого кейса удалён с устройства. Кейс можно открыть ключом-файлом или по 12 словам"
    }
    data class Validation(val text: String) : VaultError() {
        override val message get() = text
    }
    data object Network : VaultError() {
        override val message get() = "Нет соединения. Проверьте интернет"
    }
    data class Server(val text: String) : VaultError() {
        override val message get() = text.ifEmpty { "Ошибка сервера. Попробуйте позже" }
    }

    companion object {
        /** Единственное место, где APIError превращается в VaultError. */
        fun from(e: APIError, now: Instant = Instant.now()): VaultError = when (e) {
            APIError.Unauthorized, APIError.Forbidden -> NotAuthenticated
            is APIError.QuotaExceeded -> QuotaExceeded(e.limitBytes)
            APIError.IntegrityFailed -> Server("Не удалось проверить целостность при загрузке")
            APIError.MfaInvalid -> MfaInvalid
            is APIError.Validation -> Validation(e.text)
            APIError.Network -> Network
            is APIError.RateLimited -> LockedOut(now.plusSeconds(e.retryAfterSeconds.toLong()))
            APIError.NotFound -> Server("Не найдено")
            APIError.Conflict -> Server("Данные изменились на другом устройстве, обновите экран")
            is APIError.Server -> Server(e.text)
        }
    }
}
