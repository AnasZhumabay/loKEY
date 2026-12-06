package com.anasjumabay.lokey.core.shared

import com.anasjumabay.lokey.core.api.APIError
import com.anasjumabay.lokey.core.crypto.KeyFormat
import com.anasjumabay.lokey.core.secure.SecureStore
import com.anasjumabay.lokey.domain.ChatError
import com.anasjumabay.lokey.domain.ChatRepository
import com.anasjumabay.lokey.domain.UnlockMethod
import com.anasjumabay.lokey.domain.VaultError
import com.anasjumabay.lokey.domain.VaultRepository
import kotlinx.coroutines.CancellationException
import java.util.concurrent.ConcurrentHashMap

/**
 * Клиент оборачивает секрет кейса ключом, общим с контактом ([SharedCaseWrap]); сервер видит только blob.
 * Без [ChatKeyAgreement] в живом режиме — ошибка KeyAgreementUnavailable (тихо ослабить защиту нельзя);
 * в моках (chat.demoInvite() != null) — [DemoKeyAgreement].
 */
class SharedCaseServiceImpl(
    private val repo: VaultRepository,
    private val chat: ChatRepository,
    private val api: SharedCaseApi,
    private val agreement: ChatKeyAgreement? = null,
    private val store: SecureStore,
) : SharedCaseService {
    private val shared: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // region Вспомогательное
    private suspend fun <T> mapped(op: suspend () -> T): T = try { op() }
    catch (e: CancellationException) { throw e }
    catch (e: SharedCaseError) { throw e }
    catch (e: APIError) {
        if (e is APIError.Server && e.text == "not_implemented") throw SharedCaseError.NotImplemented
        throw SharedCaseError.Server(VaultError.from(e).message)
    }
    catch (e: ChatError) { throw SharedCaseError.Server(e.message) }
    catch (e: VaultError) { throw SharedCaseError.Server(e.message) }
    catch (e: Exception) { throw SharedCaseError.Server("Не удалось выполнить действие. Попробуйте ещё раз.") }

    private suspend fun myID(): String =
        try { chat.myInvite().userID } catch (e: CancellationException) { throw e } catch (e: Exception) { throw SharedCaseError.NotReady }

    private suspend fun dh(contactId: String): ByteArray {
        if (agreement != null) {
            try { return agreement.sharedSecret(contactId) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { throw SharedCaseError.KeyAgreementUnavailable }
        }
        if (chat.demoInvite() != null) return DemoKeyAgreement.secret(myID(), contactId)
        throw SharedCaseError.KeyAgreementUnavailable
    }

    private fun strings(key: String): Set<String> =
        store.read(key)?.toString(Charsets.UTF_8)?.split('\n')?.filter { it.isNotEmpty() }?.toSet() ?: emptySet()
    private fun setStrings(s: Set<String>, key: String) { store.write(key, s.joinToString("\n").toByteArray(Charsets.UTF_8)) }
    private fun pendingAccount(caseId: String) = "shared.pending.$caseId"
    // endregion

    override suspend fun members(caseId: String): List<SharedMember> {
        val me = myID()
        val dtos = mapped { api.listMembers(caseId) }
        val list = dtos.map {
            SharedMember(it.userId, if (it.userId == me) "Вы" else it.displayName, it.role, it.status, it.joinedAt, it.userId == me)
        }
        val flag = list.any { !it.isMe && it.role != SharedRole.Owner && it.status != SharedMemberStatus.Revoked } ||
            list.any { it.isMe && it.role != SharedRole.Owner && it.status == SharedMemberStatus.Active }
        if (flag) shared.add(caseId) else shared.remove(caseId)
        return list
    }

    override suspend fun invite(caseId: String, contactId: String, role: SharedRole) {
        if (!SharedRolePolicy.canAssign(role)) throw SharedCaseError.InvalidRole
        val me = myID()
        if (contactId == me) throw SharedCaseError.NotAContact
        if (chat.contact(contactId) == null) throw SharedCaseError.NotAContact
        val current = mapped { api.listMembers(caseId) }
        current.firstOrNull { it.userId == me }?.let { if (!SharedRolePolicy.canManage(it.role)) throw SharedCaseError.NotOwner }
        if (current.any { it.userId == contactId && it.status != SharedMemberStatus.Revoked }) throw SharedCaseError.AlreadyMember
        // Секрет берётся из хранилища (может потребовать биометрию) и живёт в памяти только на время обёртки.
        val secret = mapped { KeyFormat.parse(repo.exportKey(caseId).keyString) }
        val wrapped = SharedCaseWrap.wrap(secret, dh(contactId), caseId, me, contactId)
        mapped { api.invite(caseId, contactId, wrapped, role) }
        shared.add(caseId)
    }

    override suspend fun pendingInvites(): List<SharedInvite> {
        val dtos = mapped { api.listInvites() }
        val hidden = strings(DECLINED)
        return dtos.filter { it.id !in hidden }.map { d ->
            val c = try { chat.contact(d.fromUserId) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            SharedInvite(d.id, d.caseId, null, d.fromUserId, c?.name ?: "Неизвестный контакт", c?.verified ?: false, d.createdAt)
        }.sortedByDescending { it.createdAt }
    }

    override suspend fun accept(inviteId: String) {
        val me = myID()
        val dtos = mapped { api.listInvites() }
        val inv = dtos.firstOrNull { it.id == inviteId } ?: throw SharedCaseError.InviteMalformed
        // Кейс с таким id уже мой собственный (не присоединённый): приглашение подменное, попыток не тратим.
        if (inv.caseId !in strings(JOINED) &&
            (try { repo.listCases() } catch (e: CancellationException) { throw e } catch (_: Exception) { null })?.any { it.id == inv.caseId } == true
        ) throw SharedCaseError.InviteMalformed
        mapped { api.accept(inviteId) }
        val secret: ByteArray = try {
            val blob = mapped { api.fetchWrappedKey(inv.caseId) } ?: throw SharedCaseError.InviteMalformed
            SharedCaseWrap.unwrap(blob, dh(inv.fromUserId), inv.caseId, inv.fromUserId, me)
        } catch (e: Exception) {
            // Ключ не подошёл (или отмена): откатываем участие, чтобы не висеть «участником» без доступа.
            try { api.revoke(inv.caseId, me) } catch (_: Exception) {}
            throw e
        }
        setStrings(strings(JOINED) + inv.caseId, JOINED)
        shared.add(inv.caseId)
        try { repo.unlockCase(inv.caseId, UnlockMethod.KeyString(KeyFormat.format(secret))) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            // Запись кейса ещё не доступна этому устройству: храним секрет для повторной попытки.
            store.write(pendingAccount(inv.caseId), secret)
        }
    }

    override suspend fun decline(inviteId: String) { setStrings(strings(DECLINED) + inviteId, DECLINED) }

    override suspend fun revoke(caseId: String, userId: String) {
        val me = myID()
        if (userId == me) throw SharedCaseError.NotOwner
        val current = mapped { api.listMembers(caseId) }
        val mine = current.firstOrNull { it.userId == me }
        if (mine == null || !SharedRolePolicy.canManage(mine.role)) throw SharedCaseError.NotOwner
        mapped { api.revoke(caseId, userId) }
        try { members(caseId) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
    }

    override suspend fun leave(caseId: String) {
        val me = myID()
        mapped { api.revoke(caseId, me) }
        store.delete(pendingAccount(caseId))
        setStrings(strings(JOINED) - caseId, JOINED)
        shared.remove(caseId)
        try { repo.lockCase(caseId) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
    }

    override suspend fun joinedCaseIds(): List<String> = strings(JOINED).sorted()

    override fun isShared(caseId: String): Boolean = caseId in shared

    override suspend fun rotateKeyAfterRevoke(caseId: String) { throw SharedCaseError.NotImplemented }

    companion object {
        const val DECLINED = "shared.declined"
        const val JOINED = "shared.joined"
    }
}
