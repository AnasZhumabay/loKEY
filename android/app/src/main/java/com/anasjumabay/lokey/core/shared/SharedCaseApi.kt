package com.anasjumabay.lokey.core.shared

import com.anasjumabay.lokey.core.api.APIError
import com.anasjumabay.lokey.core.api.InstantSerializer
import com.anasjumabay.lokey.core.net.ApiClient
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.time.Instant
import java.util.Base64

@Serializable
data class CaseMemberDTO(
    val userId: String,
    val displayName: String,
    val role: SharedRole,
    val status: SharedMemberStatus,
    @Serializable(with = InstantSerializer::class) val joinedAt: Instant? = null,
)

@Serializable
data class CaseInviteDTO(
    val id: String,
    val caseId: String,
    val caseNameCiphertext: String? = null,
    val fromUserId: String,
    @Serializable(with = InstantSerializer::class) val createdAt: Instant,
)

@Serializable
private class InviteRequestDTO(val inviteeUserId: String, val wrappedKeyForInvitee: String, val role: SharedRole)

@Serializable
private class WrappedKeyDTO(val wrappedKey: String)

/** Серверный контракт общих кейсов (docs/SPEC_SHARED.md). Бросает только [APIError]. */
interface SharedCaseApi {
    suspend fun invite(caseId: String, inviteeUserId: String, wrappedKeyForInvitee: ByteArray, role: SharedRole)
    suspend fun listMembers(caseId: String): List<CaseMemberDTO>
    suspend fun accept(inviteId: String): CaseMemberDTO
    suspend fun revoke(caseId: String, userId: String)
    /** null — доступа нет (404). */
    suspend fun fetchWrappedKey(caseId: String): ByteArray?
    suspend fun listInvites(): List<CaseInviteDTO>
}

class LiveSharedCaseApi(private val client: ApiClient) : SharedCaseApi {
    override suspend fun invite(caseId: String, inviteeUserId: String, wrappedKeyForInvitee: ByteArray, role: SharedRole) {
        client.sendJson(
            "POST", "/v1/cases/$caseId/invites", InviteRequestDTO.serializer(),
            InviteRequestDTO(inviteeUserId, Base64.getEncoder().encodeToString(wrappedKeyForInvitee), role),
        )
    }
    override suspend fun listMembers(caseId: String): List<CaseMemberDTO> =
        client.get("/v1/cases/$caseId/members", ListSerializer(CaseMemberDTO.serializer()))
    override suspend fun accept(inviteId: String): CaseMemberDTO =
        client.decode(CaseMemberDTO.serializer(), client.raw("POST", "/v1/invites/$inviteId/accept"))
    override suspend fun revoke(caseId: String, userId: String) { client.raw("DELETE", "/v1/cases/$caseId/members/$userId") }
    override suspend fun fetchWrappedKey(caseId: String): ByteArray? = try {
        val d = client.get("/v1/cases/$caseId/wrapped-key", WrappedKeyDTO.serializer())
        Base64.getDecoder().decode(d.wrappedKey)
    } catch (e: APIError) {
        if (e == APIError.NotFound) null else throw e
    } catch (e: IllegalArgumentException) { throw APIError.Server("Некорректный ответ сервера") }
    override suspend fun listInvites(): List<CaseInviteDTO> = client.get("/v1/invites", ListSerializer(CaseInviteDTO.serializer()))
}

/**
 * Мок-сервер в памяти: владелец — «я» (id читается лениво, он известен после входа).
 * Приглашённых «принять» может только тот же пользователь, поэтому для демо есть [DemoSharedCaseApi].
 */
class InMemorySharedCaseApi(private val meProvider: suspend () -> String) : SharedCaseApi {
    private class Rec(var dto: CaseMemberDTO, var wrapped: ByteArray, val inviteId: String, val from: String)
    private val lock = Any()
    private val owners = HashMap<String, String>()                 // caseId -> ownerId
    private val recs = HashMap<String, MutableList<Rec>>()         // caseId -> участники (кроме владельца)
    private var seq = 0

    override suspend fun invite(caseId: String, inviteeUserId: String, wrappedKeyForInvitee: ByteArray, role: SharedRole) {
        val me = meProvider()
        synchronized(lock) {
            val owner = owners.getOrPut(caseId) { me }
            if (owner != me) throw APIError.Forbidden
            if (role == SharedRole.Owner) throw APIError.Validation("Можно выдать только роль «Редактор» или «Просмотр»")
            val list = recs.getOrPut(caseId) { ArrayList() }
            val ex = list.firstOrNull { it.dto.userId == inviteeUserId }
            if (ex == null) list.add(Rec(CaseMemberDTO(inviteeUserId, inviteeUserId, role, SharedMemberStatus.Invited), wrappedKeyForInvitee, "inv-${++seq}", me))
            else { ex.dto = ex.dto.copy(role = role, status = SharedMemberStatus.Invited, joinedAt = null); ex.wrapped = wrappedKeyForInvitee }
        }
    }
    override suspend fun listMembers(caseId: String): List<CaseMemberDTO> {
        val me = meProvider()
        return synchronized(lock) {
            val owner = owners[caseId] ?: me
            listOf(CaseMemberDTO(owner, if (owner == me) "Я" else owner, SharedRole.Owner, SharedMemberStatus.Active, Instant.now())) +
                (recs[caseId] ?: emptyList<Rec>()).map { it.dto }
        }
    }
    override suspend fun accept(inviteId: String): CaseMemberDTO = synchronized(lock) {
        val r = recs.values.flatten().firstOrNull { it.inviteId == inviteId } ?: throw APIError.NotFound
        r.dto = r.dto.copy(status = SharedMemberStatus.Active, joinedAt = Instant.now())
        r.dto
    }
    override suspend fun revoke(caseId: String, userId: String) {
        synchronized(lock) {
            val r = recs[caseId]?.firstOrNull { it.dto.userId == userId } ?: throw APIError.NotFound
            r.dto = r.dto.copy(status = SharedMemberStatus.Revoked); r.wrapped = ByteArray(0)
        }
    }
    override suspend fun fetchWrappedKey(caseId: String): ByteArray? {
        val me = meProvider()
        return synchronized(lock) {
            recs[caseId]?.firstOrNull { it.dto.userId == me && it.dto.status == SharedMemberStatus.Active }?.wrapped?.takeIf { it.isNotEmpty() }
        }
    }
    override suspend fun listInvites(): List<CaseInviteDTO> {
        val me = meProvider()
        return synchronized(lock) {
            recs.entries.flatMap { (cid, l) ->
                l.filter { it.dto.userId == me && it.dto.status == SharedMemberStatus.Invited }
                    .map { CaseInviteDTO(it.inviteId, cid, null, it.from, Instant.now()) }
            }
        }
    }
}

/** Мок-режим: добавляет к любому [SharedCaseApi] демо-приглашение от Алисы (поток для показа и скриншотов). */
class DemoSharedCaseApi(
    private val base: SharedCaseApi,
    private val meProvider: suspend () -> String,
    private val alisa: String,
) : SharedCaseApi {
    private val lock = Any()
    private var inviteVisible = true
    private var accepted = false
    private var cache: Pair<String, ByteArray>? = null

    private fun wrapped(me: String): ByteArray = synchronized(lock) {
        cache?.takeIf { it.first == me }?.second ?: run {
            val d = try {
                SharedCaseWrap.wrap(com.anasjumabay.lokey.core.crypto.KeyFormat.generateSecret(), DemoKeyAgreement.secret(me, alisa), CASE_ID, alisa, me)
            } catch (_: Exception) { ByteArray(0) }
            cache = me to d; d
        }
    }

    override suspend fun invite(caseId: String, inviteeUserId: String, wrappedKeyForInvitee: ByteArray, role: SharedRole) =
        base.invite(caseId, inviteeUserId, wrappedKeyForInvitee, role)

    override suspend fun listMembers(caseId: String): List<CaseMemberDTO> {
        if (caseId != CASE_ID) return base.listMembers(caseId)
        val me = meProvider()
        return synchronized(lock) {
            val l = mutableListOf(CaseMemberDTO(alisa, "Алиса", SharedRole.Owner, SharedMemberStatus.Active, Instant.now().minusSeconds(86400)))
            if (accepted) l.add(CaseMemberDTO(me, "Я", SharedRole.Editor, SharedMemberStatus.Active, Instant.now()))
            else if (inviteVisible) l.add(CaseMemberDTO(me, "Я", SharedRole.Editor, SharedMemberStatus.Invited, null))
            l
        }
    }

    override suspend fun accept(inviteId: String): CaseMemberDTO {
        if (inviteId != INVITE_ID) return base.accept(inviteId)
        val me = meProvider()
        synchronized(lock) {
            if (!inviteVisible) throw APIError.NotFound
            inviteVisible = false; accepted = true
        }
        return CaseMemberDTO(me, "Я", SharedRole.Editor, SharedMemberStatus.Active, Instant.now())
    }

    override suspend fun revoke(caseId: String, userId: String) {
        if (caseId == CASE_ID) { synchronized(lock) { accepted = false }; return }
        base.revoke(caseId, userId)
    }

    override suspend fun fetchWrappedKey(caseId: String): ByteArray? {
        if (caseId != CASE_ID) return base.fetchWrappedKey(caseId)
        val me = meProvider()
        val ok = synchronized(lock) { accepted }
        return if (ok) wrapped(me) else null
    }

    override suspend fun listInvites(): List<CaseInviteDTO> {
        val list = base.listInvites().toMutableList()
        if (synchronized(lock) { inviteVisible }) list.add(0, CaseInviteDTO(INVITE_ID, CASE_ID, null, alisa, Instant.now().minusSeconds(3600)))
        return list
    }

    companion object {
        const val INVITE_ID = "demo-invite-alisa"
        const val CASE_ID = "demo-shared-case"
    }
}
