package com.anasjumabay.lokey.core.shared

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant

/** Роль участника общего кейса (зеркало iOS SharedRole). */
@Serializable
enum class SharedRole(val title: String) {
    @SerialName("owner") Owner("Владелец"),
    @SerialName("editor") Editor("Редактор"),
    @SerialName("viewer") Viewer("Просмотр"),
}

@Serializable
enum class SharedMemberStatus(val title: String) {
    @SerialName("invited") Invited("Приглашён"),
    @SerialName("active") Active("В кейсе"),
    @SerialName("revoked") Revoked("Доступ отозван"),
}

data class SharedMember(
    val id: String,
    val name: String,
    val role: SharedRole,
    val status: SharedMemberStatus,
    val joinedAt: Instant?,
    val isMe: Boolean,
)

data class SharedInvite(
    val id: String,
    val caseId: String,
    /** null — имя зашифровано ключом кейса и станет видно после принятия. */
    val caseName: String?,
    val fromUserId: String,
    val fromName: String,
    /** Контакт, который пригласил, проверен кодом безопасности. */
    val fromVerified: Boolean,
    val createdAt: Instant,
)

sealed class SharedCaseError(override val message: String) : Exception(message) {
    data object NotReady : SharedCaseError("Чат ещё настраивается. Попробуйте через секунду.")
    data object NotOwner : SharedCaseError("Это может сделать только владелец кейса.")
    data object InvalidRole : SharedCaseError("Эту роль выдать нельзя. Доступны «Редактор» и «Просмотр».")
    data object NotAContact : SharedCaseError("Поделиться можно только с контактом из чата.")
    data object KeyAgreementUnavailable : SharedCaseError("Не удалось получить общий ключ с контактом. Добавьте его заново через QR.")
    data object AlreadyMember : SharedCaseError("Этот человек уже участник кейса.")
    data object InviteMalformed : SharedCaseError("Приглашение повреждено или адресовано не вам.")
    data object WrongKey : SharedCaseError("Ключ не подошёл: приглашение от другого человека или подменено.")
    data object NotImplemented : SharedCaseError("Пока не реализовано.")
    data class Server(val text: String) : SharedCaseError(text)
}

/** Правила ролей (чистые функции). */
object SharedRolePolicy {
    /** Выдать можно только эти роли; владелец у кейса один. */
    val assignable: List<SharedRole> = listOf(SharedRole.Editor, SharedRole.Viewer)
    fun canAssign(role: SharedRole) = role in assignable
    fun canEdit(role: SharedRole) = role == SharedRole.Owner || role == SharedRole.Editor
    /** Приглашать, отзывать доступ и менять ключ может только владелец. */
    fun canManage(role: SharedRole) = role == SharedRole.Owner
}

interface SharedCaseService {
    suspend fun members(caseId: String): List<SharedMember>
    /** Только владелец. Оборачивает секрет кейса общим с контактом ключом; сервер секрета не видит. */
    suspend fun invite(caseId: String, contactId: String, role: SharedRole)
    suspend fun pendingInvites(): List<SharedInvite>
    suspend fun accept(inviteId: String)
    /** Скрывает приглашение на этом устройстве (в контракте нет метода отказа). */
    suspend fun decline(inviteId: String)
    suspend fun revoke(caseId: String, userId: String)
    /** Участник выходит сам. */
    suspend fun leave(caseId: String)
    /** Кейсы, в которые меня пригласили и я принял. */
    suspend fun joinedCaseIds(): List<String>
    /** Синхронно: по последнему известному списку участников (обновляется в [members]). */
    fun isShared(caseId: String): Boolean
    /** TODO(backend): как на iOS — не реализовано. */
    suspend fun rotateKeyAfterRevoke(caseId: String) { throw SharedCaseError.NotImplemented }
}

/** Шов к слою чата: общий секрет X25519 между моей личностью и публичным ключом контакта (32 байта, одинаков у обоих). */
interface ChatKeyAgreement {
    suspend fun sharedSecret(contactId: String): ByteArray
}
