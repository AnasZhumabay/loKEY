package com.anasjumabay.lokey.core.net

import com.anasjumabay.lokey.core.api.AccountDTO
import com.anasjumabay.lokey.core.api.AuditEventDTO
import com.anasjumabay.lokey.core.api.CaseRecordDTO
import com.anasjumabay.lokey.core.api.FileRecordDTO
import com.anasjumabay.lokey.core.api.FileVersionDTO
import com.anasjumabay.lokey.core.api.LoginRequest
import com.anasjumabay.lokey.core.api.LoginResponse
import com.anasjumabay.lokey.core.api.MFAMethod
import com.anasjumabay.lokey.core.api.MFASetupDTO
import com.anasjumabay.lokey.core.api.MFAVerifyRequest
import com.anasjumabay.lokey.core.api.PlanDTO
import com.anasjumabay.lokey.core.api.PurchaseRequest
import com.anasjumabay.lokey.core.api.RegisterRequest
import com.anasjumabay.lokey.core.api.ReplaceFileRequest
import com.anasjumabay.lokey.core.api.SessionDTO
import com.anasjumabay.lokey.core.api.SessionInfoDTO
import com.anasjumabay.lokey.core.api.StorageUsageDTO
import com.anasjumabay.lokey.core.api.SubscriptionDTO
import com.anasjumabay.lokey.core.chat.ChatEnvelopeDTO
import com.anasjumabay.lokey.core.chat.ChatUserDTO
import com.anasjumabay.lokey.domain.AuditKind

/** Все серверные вызовы phase 1. Бросает только [com.anasjumabay.lokey.core.api.APIError] (и CancellationException). */
interface BackendServices {
    // Auth
    suspend fun register(r: RegisterRequest): SessionDTO
    suspend fun login(r: LoginRequest): LoginResponse
    suspend fun verifyMFA(r: MFAVerifyRequest): SessionDTO
    suspend fun restoreSession(): SessionDTO?
    suspend fun logout()
    suspend fun requestPasswordReset(email: String)
    suspend fun confirmPasswordReset(email: String, code: String, newPassword: String)

    // Account
    suspend fun me(): AccountDTO
    suspend fun updateBackupEmail(email: String?): AccountDTO
    suspend fun setMFA(enabled: Boolean, method: MFAMethod): MFASetupDTO?
    suspend fun storageUsage(): StorageUsageDTO
    suspend fun listSessions(): List<SessionInfoDTO>
    suspend fun revokeSession(id: String)
    suspend fun revokeOtherSessions()

    // Cases
    suspend fun listCases(): List<CaseRecordDTO>
    suspend fun createCase(r: CaseRecordDTO): CaseRecordDTO
    suspend fun updateCase(r: CaseRecordDTO, expectedRevision: Int): CaseRecordDTO
    suspend fun purgeCase(id: String)

    // Files
    suspend fun listFiles(caseId: String): List<FileRecordDTO>
    suspend fun listTrash(): List<FileRecordDTO>
    suspend fun createFile(r: FileRecordDTO): FileRecordDTO
    suspend fun updateFile(r: FileRecordDTO, expectedRevision: Int): FileRecordDTO
    suspend fun uploadCiphertext(fileId: String, data: ByteArray, sha256: String, progress: (Double) -> Unit = {})
    suspend fun downloadCiphertext(fileId: String): ByteArray
    suspend fun softDelete(id: String)
    suspend fun restoreFile(id: String): FileRecordDTO
    suspend fun purgeFile(id: String)
    suspend fun listVersions(fileId: String): List<FileVersionDTO>
    suspend fun replaceContent(fileId: String, r: ReplaceFileRequest): FileRecordDTO
    suspend fun downloadVersionCiphertext(versionId: String): ByteArray
    suspend fun restoreVersion(fileId: String, versionId: String): FileRecordDTO

    // Billing
    suspend fun plans(): List<PlanDTO>
    suspend fun subscription(): SubscriptionDTO
    suspend fun purchase(r: PurchaseRequest): SubscriptionDTO
    suspend fun cancelSubscription(): SubscriptionDTO

    // Audit
    suspend fun auditList(limit: Int): List<AuditEventDTO>
    suspend fun auditRecord(kind: AuditKind, caseId: String?)

    // Chat (SPEC_CHAT_API.md)
    suspend fun chatRegisterIdentity(publicKey: ByteArray): ChatUserDTO
    suspend fun chatResetIdentity(publicKey: ByteArray): ChatUserDTO
    suspend fun chatFindUser(id: String): ChatUserDTO
    suspend fun chatSend(envelope: ChatEnvelopeDTO)
    suspend fun chatFetch(limit: Int): List<ChatEnvelopeDTO>
    suspend fun chatAck(ids: List<String>)
    /** Только мок: приглашение демо-собеседницы; в живом режиме null. */
    suspend fun chatDemoInvite(): String? = null
}
