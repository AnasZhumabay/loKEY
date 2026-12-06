package com.anasjumabay.lokey.core.security

import com.anasjumabay.lokey.core.api.InstantSerializer
import com.anasjumabay.lokey.core.net.ApiClient
import kotlinx.serialization.Serializable
import java.time.Instant

enum class SecurityEventKind(val raw: String) {
    CaseWiped("caseWiped"), DuressUnlock("duressUnlock"), TooManyAttempts("tooManyAttempts"),
    BackupCreated("backupCreated"), BackupRestored("backupRestored"),
}

/** POST /v1/security-events (snake_case: kind, case_id, at, device_name). */
@Serializable
data class SecurityEventDTO(
    val kind: String,
    val caseId: String? = null,
    @Serializable(with = InstantSerializer::class) val at: Instant,
    val deviceName: String? = null,
)

/** Отправка событий безопасности; ошибки глотаются вызывающим (fire-and-forget). */
fun interface SecurityEventSink {
    suspend fun send(event: SecurityEventDTO)
}

class ApiSecurityEventSink(private val client: ApiClient) : SecurityEventSink {
    override suspend fun send(event: SecurityEventDTO) {
        client.sendJson("POST", "/v1/security-events", SecurityEventDTO.serializer(), event)
    }
}
