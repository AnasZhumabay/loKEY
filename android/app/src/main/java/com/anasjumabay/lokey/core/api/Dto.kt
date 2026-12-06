package com.anasjumabay.lokey.core.api

import com.anasjumabay.lokey.domain.AuditKind
import com.anasjumabay.lokey.domain.CaseIcon
import com.anasjumabay.lokey.domain.FileKind
import com.anasjumabay.lokey.domain.SecurityLevel
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.Instant

// Контракт loKEY <-> бэкенд (SPEC_API.md). Имена полей camelCase, на проводе snake_case (см. LKJson).
// Даты — Instant (InstantSerializer), бинарные поля — Base64Serializer.

@Serializable
data class AccountDTO(
    val id: String,
    val email: String,
    val username: String,
    val backupEmail: String? = null,
    val mfaEnabled: Boolean,
    @Serializable(with = InstantSerializer::class) val createdAt: Instant,
)

@Serializable
data class SessionDTO(
    val accessToken: String,
    val refreshToken: String,
    @Serializable(with = InstantSerializer::class) val expiresAt: Instant,
    val account: AccountDTO,
)

@Serializable data class RegisterRequest(val email: String, val username: String, val password: String)
@Serializable data class LoginRequest(val identifier: String, val password: String)
@Serializable data class LoginResponse(val session: SessionDTO? = null, val mfaChallengeId: String? = null)
@Serializable data class MFAVerifyRequest(val challengeId: String, val code: String)
@Serializable data class RefreshRequest(val refreshToken: String)
@Serializable data class PasswordResetRequest(val email: String)
@Serializable data class PasswordResetConfirmRequest(val email: String, val code: String, val newPassword: String)
/** PATCH /v1/account: кодировать через [LKJsonExplicitNulls], чтобы backup_email: null ушёл на сервер. */
@Serializable data class UpdateAccountRequest(val backupEmail: String? = null)
@Serializable data class SetMFARequest(val enabled: Boolean, val method: MFAMethod)
/** Пустое тело `{}` (restore, revoke-others, cancel). */
@Serializable class EmptyBody

object MFAMethodSerializer : KSerializer<MFAMethod> {
    override val descriptor = PrimitiveSerialDescriptor("MFAMethod", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: MFAMethod) = encoder.encodeString(value.raw)
    override fun deserialize(decoder: Decoder): MFAMethod {
        val s = decoder.decodeString()
        return MFAMethod.entries.firstOrNull { it.raw == s } ?: throw SerializationException("Unknown MFAMethod: $s")
    }
}

@Serializable(with = MFAMethodSerializer::class)
enum class MFAMethod(val raw: String) { Authenticator("authenticator"), Sms("sms") }

@Serializable data class MFASetupDTO(val method: MFAMethod, val otpauthUri: String? = null)

@Serializable
data class CaseRecordDTO(
    val id: String,
    @Serializable(with = Base64Serializer::class) val sealedHeader: ByteArray,
    @Serializable(with = Base64Serializer::class) val recoveryWrappedKey: ByteArray? = null,
    val fileCount: Int = 0,
    val storageBytes: Long = 0,
    val revision: Int = 0,
    @Serializable(with = InstantSerializer::class) val createdAt: Instant,
    @Serializable(with = InstantSerializer::class) val updatedAt: Instant,
    @Serializable(with = InstantSerializer::class) val deletedAt: Instant? = null,
)

@Serializable
data class FileRecordDTO(
    val id: String,
    val caseId: String,
    @Serializable(with = Base64Serializer::class) val sealedMetadata: ByteArray,
    val ciphertextSize: Long,
    val ciphertextSha256: String,
    val revision: Int = 0,
    @Serializable(with = InstantSerializer::class) val createdAt: Instant,
    @Serializable(with = InstantSerializer::class) val updatedAt: Instant,
    @Serializable(with = InstantSerializer::class) val deletedAt: Instant? = null,
)

@Serializable data class CaseUsageDTO(val caseId: String, val bytes: Long)
@Serializable data class StorageUsageDTO(val usedBytes: Long, val limitBytes: Long, val perCase: List<CaseUsageDTO> = emptyList())

@Serializable
data class AuditEventDTO(
    val id: String,
    val kind: AuditKind,
    val caseId: String? = null,
    val deviceName: String,
    val ipHint: String? = null,
    @Serializable(with = InstantSerializer::class) val at: Instant,
)

@Serializable data class AuditPostRequest(val kind: AuditKind, val caseId: String? = null)

@Serializable
data class SessionInfoDTO(
    val id: String,
    val deviceName: String,
    val platform: String,
    val appVersion: String? = null,
    val approxLocation: String? = null,
    @Serializable(with = InstantSerializer::class) val createdAt: Instant,
    @Serializable(with = InstantSerializer::class) val lastActiveAt: Instant,
    val isCurrent: Boolean,
)

@Serializable
data class FileVersionDTO(
    val id: String,
    val fileId: String,
    @Serializable(with = Base64Serializer::class) val sealedMetadata: ByteArray,
    val ciphertextSize: Long,
    val ciphertextSha256: String,
    @Serializable(with = InstantSerializer::class) val createdAt: Instant,
)

@Serializable
data class ReplaceFileRequest(
    @Serializable(with = Base64Serializer::class) val sealedMetadata: ByteArray,
    val ciphertextSize: Long,
    val ciphertextSha256: String,
    val expectedRevision: Int,
)

object PlanPeriodSerializer : KSerializer<PlanPeriod> {
    override val descriptor = PrimitiveSerialDescriptor("PlanPeriod", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: PlanPeriod) = encoder.encodeString(value.raw)
    override fun deserialize(decoder: Decoder): PlanPeriod {
        val s = decoder.decodeString()
        return PlanPeriod.entries.firstOrNull { it.raw == s } ?: throw SerializationException("Unknown PlanPeriod: $s")
    }
}

@Serializable(with = PlanPeriodSerializer::class)
enum class PlanPeriod(val raw: String) { Free("free"), Month("month"), Year("year") }

object SubscriptionStatusSerializer : KSerializer<SubscriptionStatus> {
    override val descriptor = PrimitiveSerialDescriptor("SubscriptionStatus", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: SubscriptionStatus) = encoder.encodeString(value.raw)
    override fun deserialize(decoder: Decoder): SubscriptionStatus {
        val s = decoder.decodeString()
        return SubscriptionStatus.entries.firstOrNull { it.raw == s } ?: throw SerializationException("Unknown SubscriptionStatus: $s")
    }
}

@Serializable(with = SubscriptionStatusSerializer::class)
enum class SubscriptionStatus(val raw: String) { Active("active"), Cancelled("cancelled"), Expired("expired") }

@Serializable
data class PlanDTO(
    val id: String,
    val title: String,
    val storageBytes: Long,
    val priceMinor: Int,
    val currency: String,
    val period: PlanPeriod,
)

@Serializable
data class SubscriptionDTO(
    val planId: String,
    val status: SubscriptionStatus,
    @Serializable(with = InstantSerializer::class) val renewsAt: Instant? = null,
)

@Serializable data class PurchaseRequest(val planId: String, val appleTransaction: String? = null)

// region Ошибки
@Serializable
data class APIErrorEnvelope(
    val code: String,
    val message: String = "",
    val retryAfterSeconds: Int? = null,
    val limitBytes: Long? = null,
)

sealed class APIError : Exception() {
    data object Unauthorized : APIError()
    data object Forbidden : APIError()
    data object NotFound : APIError()
    data object Conflict : APIError()
    data class QuotaExceeded(val limitBytes: Long) : APIError()
    data object IntegrityFailed : APIError()
    data class RateLimited(val retryAfterSeconds: Int) : APIError()
    data object MfaInvalid : APIError()
    data class Validation(val text: String) : APIError()
    data object Network : APIError()
    data class Server(val text: String) : APIError()

    companion object {
        fun from(e: APIErrorEnvelope): APIError = when (e.code) {
            "unauthorized" -> Unauthorized
            "forbidden" -> Forbidden
            "not_found" -> NotFound
            "conflict" -> Conflict
            "quota_exceeded" -> QuotaExceeded(e.limitBytes ?: 0)
            "integrity_failed" -> IntegrityFailed
            "rate_limited" -> RateLimited(e.retryAfterSeconds ?: 60)
            "mfa_invalid" -> MfaInvalid
            "validation" -> Validation(e.message)
            else -> Server(e.message)
        }

        /** Без валидного конверта: по HTTP-статусу. */
        fun fromStatus(status: Int): APIError = when (status) {
            400 -> Validation("")
            401 -> Unauthorized
            403 -> Forbidden
            404 -> NotFound
            409 -> Conflict
            413 -> QuotaExceeded(0)
            422 -> IntegrityFailed
            429 -> RateLimited(60)
            else -> Server("")
        }
    }
}
// endregion

// region Запечатанное содержимое (шифруется, на сервер уходит только шифртекст)
/** Содержимое CaseRecordDTO.sealedHeader. Кодировать через [encodeSorted] или [toSortedJson]. */
@Serializable
data class CaseHeader(
    val name: String,
    val icon: CaseIcon,
    val level: SecurityLevel,
    val favorite: Boolean,
    /** SHA-256("lokey.check" || caseKey), hex. */
    val keyCheck: String,
) {
    fun toSortedJson(): String = LKJson.encodeSorted(this)
    companion object { fun fromJson(s: String): CaseHeader = LKJson.decodeFromString(serializer(), s) }
}

/** Содержимое FileRecordDTO.sealedMetadata. */
@Serializable
data class FileMetadata(
    val name: String,
    val kind: FileKind,
    val plainBytes: Long,
    val note: String? = null,
    val favorite: Boolean,
    val offline: Boolean,
    /** SHA-256 открытого содержимого, hex. */
    val contentSha256: String,
    val ocrText: String? = null,
) {
    fun toSortedJson(): String = LKJson.encodeSorted(this)
    companion object { fun fromJson(s: String): FileMetadata = LKJson.decodeFromString(serializer(), s) }
}
// endregion
