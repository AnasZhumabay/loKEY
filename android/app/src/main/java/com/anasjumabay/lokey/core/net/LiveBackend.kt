package com.anasjumabay.lokey.core.net

import com.anasjumabay.lokey.core.api.APIError
import com.anasjumabay.lokey.core.api.AccountDTO
import com.anasjumabay.lokey.core.api.AuditEventDTO
import com.anasjumabay.lokey.core.api.AuditPostRequest
import com.anasjumabay.lokey.core.api.CaseRecordDTO
import com.anasjumabay.lokey.core.api.EmptyBody
import com.anasjumabay.lokey.core.api.FileRecordDTO
import com.anasjumabay.lokey.core.api.FileVersionDTO
import com.anasjumabay.lokey.core.api.LKJson
import com.anasjumabay.lokey.core.api.LKJsonExplicitNulls
import com.anasjumabay.lokey.core.api.LoginRequest
import com.anasjumabay.lokey.core.api.LoginResponse
import com.anasjumabay.lokey.core.api.MFAMethod
import com.anasjumabay.lokey.core.api.MFASetupDTO
import com.anasjumabay.lokey.core.api.MFAVerifyRequest
import com.anasjumabay.lokey.core.api.PasswordResetConfirmRequest
import com.anasjumabay.lokey.core.api.PasswordResetRequest
import com.anasjumabay.lokey.core.api.PlanDTO
import com.anasjumabay.lokey.core.api.PurchaseRequest
import com.anasjumabay.lokey.core.api.RegisterRequest
import com.anasjumabay.lokey.core.api.ReplaceFileRequest
import com.anasjumabay.lokey.core.api.SessionDTO
import com.anasjumabay.lokey.core.api.SessionInfoDTO
import com.anasjumabay.lokey.core.api.SetMFARequest
import com.anasjumabay.lokey.core.api.StorageUsageDTO
import com.anasjumabay.lokey.core.api.SubscriptionDTO
import com.anasjumabay.lokey.core.api.UpdateAccountRequest
import com.anasjumabay.lokey.core.api.decodeAuditEvents
import com.anasjumabay.lokey.core.chat.ChatAckRequest
import com.anasjumabay.lokey.core.chat.ChatEnvelopeDTO
import com.anasjumabay.lokey.core.chat.ChatIdentityRequest
import com.anasjumabay.lokey.core.chat.ChatUserDTO
import com.anasjumabay.lokey.domain.AuditKind
import kotlinx.serialization.builtins.ListSerializer

/** Живой REST-бэкенд. Таблица эндпоинтов — docs/SPEC_API.md. */
class LiveBackend(private val http: ApiClient) : BackendServices {
    private val empty = EmptyBody.serializer()
    private val emptyBody = EmptyBody()

    // region Auth
    override suspend fun register(r: RegisterRequest): SessionDTO {
        val s = http.json("POST", "/v1/auth/register", RegisterRequest.serializer(), r, SessionDTO.serializer(), auth = false)
        http.setSession(s); return s
    }

    override suspend fun login(r: LoginRequest): LoginResponse {
        val resp = http.json("POST", "/v1/auth/login", LoginRequest.serializer(), r, LoginResponse.serializer(), auth = false)
        resp.session?.let { http.setSession(it) }
        return resp
    }

    override suspend fun verifyMFA(r: MFAVerifyRequest): SessionDTO {
        val s = http.json("POST", "/v1/auth/mfa/verify", MFAVerifyRequest.serializer(), r, SessionDTO.serializer(), auth = false)
        http.setSession(s); return s
    }

    override suspend fun restoreSession(): SessionDTO? = http.restoreSession()

    override suspend fun logout() {
        try { http.raw("POST", "/v1/auth/logout") } finally { http.setSession(null) }
    }

    override suspend fun requestPasswordReset(email: String) {
        http.sendJson("POST", "/v1/auth/password-reset", PasswordResetRequest.serializer(), PasswordResetRequest(email), auth = false)
    }

    override suspend fun confirmPasswordReset(email: String, code: String, newPassword: String) {
        http.sendJson(
            "POST", "/v1/auth/password-reset/confirm", PasswordResetConfirmRequest.serializer(),
            PasswordResetConfirmRequest(email, code, newPassword), auth = false,
        )
    }
    // endregion

    // region Account
    override suspend fun me(): AccountDTO = http.get("/v1/account", AccountDTO.serializer())

    override suspend fun updateBackupEmail(email: String?): AccountDTO =
        http.json(
            "PATCH", "/v1/account", UpdateAccountRequest.serializer(), UpdateAccountRequest(email), AccountDTO.serializer(),
            codec = LKJsonExplicitNulls,
        )

    override suspend fun setMFA(enabled: Boolean, method: MFAMethod): MFASetupDTO? {
        val d = http.sendJson("PUT", "/v1/account/mfa", SetMFARequest.serializer(), SetMFARequest(enabled, method))
        if (d.isEmpty() || String(d).isBlank()) return null
        return runCatching { http.decode(MFASetupDTO.serializer(), d) }.getOrNull()
    }

    override suspend fun storageUsage(): StorageUsageDTO = http.get("/v1/account/storage", StorageUsageDTO.serializer())
    override suspend fun listSessions(): List<SessionInfoDTO> = http.get("/v1/account/sessions", ListSerializer(SessionInfoDTO.serializer()))
    override suspend fun revokeSession(id: String) { http.raw("DELETE", "/v1/account/sessions/$id") }
    override suspend fun revokeOtherSessions() { http.sendJson("POST", "/v1/account/sessions/revoke-others", empty, emptyBody) }
    // endregion

    // region Cases
    override suspend fun listCases(): List<CaseRecordDTO> = http.get("/v1/cases", ListSerializer(CaseRecordDTO.serializer()))

    override suspend fun createCase(r: CaseRecordDTO): CaseRecordDTO =
        http.json("POST", "/v1/cases", CaseRecordDTO.serializer(), r, CaseRecordDTO.serializer())

    override suspend fun updateCase(r: CaseRecordDTO, expectedRevision: Int): CaseRecordDTO =
        http.json(
            "PUT", "/v1/cases/${r.id}", CaseRecordDTO.serializer(), r, CaseRecordDTO.serializer(),
            headers = mapOf("If-Match" to expectedRevision.toString()),
        )

    override suspend fun purgeCase(id: String) { http.raw("DELETE", "/v1/cases/$id") }
    // endregion

    // region Files
    private val fileList = ListSerializer(FileRecordDTO.serializer())

    override suspend fun listFiles(caseId: String): List<FileRecordDTO> = http.get("/v1/cases/$caseId/files", fileList)
    override suspend fun listTrash(): List<FileRecordDTO> = http.get("/v1/trash/files", fileList)

    override suspend fun createFile(r: FileRecordDTO): FileRecordDTO =
        http.json("POST", "/v1/files", FileRecordDTO.serializer(), r, FileRecordDTO.serializer())

    override suspend fun updateFile(r: FileRecordDTO, expectedRevision: Int): FileRecordDTO =
        http.json(
            "PUT", "/v1/files/${r.id}", FileRecordDTO.serializer(), r, FileRecordDTO.serializer(),
            headers = mapOf("If-Match" to expectedRevision.toString()),
        )

    override suspend fun uploadCiphertext(fileId: String, data: ByteArray, sha256: String, progress: (Double) -> Unit) {
        http.raw(
            "PUT", "/v1/files/$fileId/blob", body = data, contentType = "application/octet-stream",
            headers = mapOf("X-Content-SHA256" to sha256), progress = progress,
        )
    }

    override suspend fun downloadCiphertext(fileId: String): ByteArray = http.raw("GET", "/v1/files/$fileId/blob")
    override suspend fun softDelete(id: String) { http.raw("POST", "/v1/files/$id/trash") }

    override suspend fun restoreFile(id: String): FileRecordDTO =
        http.json("POST", "/v1/files/$id/restore", empty, emptyBody, FileRecordDTO.serializer())

    override suspend fun purgeFile(id: String) { http.raw("DELETE", "/v1/files/$id") }

    override suspend fun listVersions(fileId: String): List<FileVersionDTO> =
        http.get("/v1/files/$fileId/versions", ListSerializer(FileVersionDTO.serializer()))

    override suspend fun replaceContent(fileId: String, r: ReplaceFileRequest): FileRecordDTO =
        http.json("POST", "/v1/files/$fileId/versions", ReplaceFileRequest.serializer(), r, FileRecordDTO.serializer())

    override suspend fun downloadVersionCiphertext(versionId: String): ByteArray = http.raw("GET", "/v1/file-versions/$versionId/blob")

    override suspend fun restoreVersion(fileId: String, versionId: String): FileRecordDTO =
        http.json("POST", "/v1/files/$fileId/versions/$versionId/restore", empty, emptyBody, FileRecordDTO.serializer())
    // endregion

    // region Billing
    override suspend fun plans(): List<PlanDTO> = http.get("/v1/billing/plans", ListSerializer(PlanDTO.serializer()))
    override suspend fun subscription(): SubscriptionDTO = http.get("/v1/billing/subscription", SubscriptionDTO.serializer())
    override suspend fun purchase(r: PurchaseRequest): SubscriptionDTO =
        http.json("POST", "/v1/billing/purchase", PurchaseRequest.serializer(), r, SubscriptionDTO.serializer())
    override suspend fun cancelSubscription(): SubscriptionDTO =
        http.json("POST", "/v1/billing/cancel", empty, emptyBody, SubscriptionDTO.serializer())
    // endregion

    // region Audit
    override suspend fun auditList(limit: Int): List<AuditEventDTO> {
        val body = String(http.raw("GET", "/v1/audit", query = mapOf("limit" to limit.toString())), Charsets.UTF_8)
        return try { LKJson.decodeAuditEvents(body) } catch (e: Exception) { throw APIError.Server("Некорректный ответ сервера") }
    }

    override suspend fun auditRecord(kind: AuditKind, caseId: String?) {
        http.sendJson("POST", "/v1/audit", AuditPostRequest.serializer(), AuditPostRequest(kind, caseId))
    }
    // endregion

    // region Chat
    override suspend fun chatRegisterIdentity(publicKey: ByteArray): ChatUserDTO =
        http.json("PUT", "/v1/chat/identity", ChatIdentityRequest.serializer(), ChatIdentityRequest(publicKey), ChatUserDTO.serializer())

    override suspend fun chatResetIdentity(publicKey: ByteArray): ChatUserDTO =
        http.json("PUT", "/v1/chat/identity/reset", ChatIdentityRequest.serializer(), ChatIdentityRequest(publicKey), ChatUserDTO.serializer())

    override suspend fun chatFindUser(id: String): ChatUserDTO =
        http.get("/v1/chat/users/" + java.net.URLEncoder.encode(id, "UTF-8").replace("+", "%20"), ChatUserDTO.serializer())

    override suspend fun chatSend(envelope: ChatEnvelopeDTO) {
        http.sendJson("POST", "/v1/chat/messages", ChatEnvelopeDTO.serializer(), envelope)
    }

    override suspend fun chatFetch(limit: Int): List<ChatEnvelopeDTO> =
        http.get("/v1/chat/messages", ListSerializer(ChatEnvelopeDTO.serializer()), query = mapOf("limit" to limit.toString()))

    override suspend fun chatAck(ids: List<String>) {
        http.sendJson("POST", "/v1/chat/messages/ack", ChatAckRequest.serializer(), ChatAckRequest(ids))
    }
    // endregion
}
