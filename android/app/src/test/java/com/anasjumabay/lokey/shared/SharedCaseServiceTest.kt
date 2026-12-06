package com.anasjumabay.lokey.shared

import com.anasjumabay.lokey.core.api.LoginRequest
import com.anasjumabay.lokey.core.chat.ChatRepositoryImpl
import com.anasjumabay.lokey.core.mock.MockBackend
import com.anasjumabay.lokey.core.repo.VaultRepositoryImpl
import com.anasjumabay.lokey.core.secure.InMemorySecureStore
import com.anasjumabay.lokey.core.shared.DemoSharedCaseApi
import com.anasjumabay.lokey.core.shared.InMemorySharedCaseApi
import com.anasjumabay.lokey.core.shared.SharedCaseError
import com.anasjumabay.lokey.core.shared.SharedCaseServiceImpl
import com.anasjumabay.lokey.core.shared.SharedMemberStatus
import com.anasjumabay.lokey.core.shared.SharedRole
import com.anasjumabay.lokey.core.shared.SharedRolePolicy
import com.anasjumabay.lokey.domain.CaseIcon
import com.anasjumabay.lokey.domain.SecurityLevel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SharedCaseServiceTest {
    @Test fun rolePolicy() {
        assertTrue(SharedRolePolicy.canAssign(SharedRole.Editor)); assertTrue(SharedRolePolicy.canAssign(SharedRole.Viewer))
        assertFalse(SharedRolePolicy.canAssign(SharedRole.Owner))
        assertTrue(SharedRolePolicy.canEdit(SharedRole.Owner)); assertTrue(SharedRolePolicy.canEdit(SharedRole.Editor))
        assertFalse(SharedRolePolicy.canEdit(SharedRole.Viewer))
        assertTrue(SharedRolePolicy.canManage(SharedRole.Owner)); assertFalse(SharedRolePolicy.canManage(SharedRole.Editor))
    }

    @Test fun demoFlowInviteAcceptLeave() = runBlocking {
        val backend = MockBackend(latencyMs = null)
        val store = InMemorySecureStore()
        val repo = VaultRepositoryImpl(backend, store, seedDemo = false, kdfRounds = 1_000)
        val id = backend.login(LoginRequest("anna", "secret1")).session!!.account.id
        repo.restoreSession()
        val chat = ChatRepositoryImpl(backend, store, persist = false)
        chat.configure(id, "anna")
        val alisa = chat.addContact(chat.demoInvite()!!)
        val me: suspend () -> String = { chat.myInvite().userID }
        val api = DemoSharedCaseApi(InMemorySharedCaseApi(me), me, alisa.id)
        val svc = SharedCaseServiceImpl(repo, chat, api, null, store)

        // входящее демо-приглашение
        val inv = svc.pendingInvites().single()
        assertEquals(DemoSharedCaseApi.INVITE_ID, inv.id)
        svc.accept(inv.id)
        assertTrue(svc.pendingInvites().isEmpty())
        assertEquals(listOf(DemoSharedCaseApi.CASE_ID), svc.joinedCaseIds())
        svc.members(DemoSharedCaseApi.CASE_ID)
        assertTrue(svc.isShared(DemoSharedCaseApi.CASE_ID))
        // участник не может приглашать
        try { svc.invite(DemoSharedCaseApi.CASE_ID, alisa.id, SharedRole.Viewer); fail() } catch (_: SharedCaseError) {}
        svc.leave(DemoSharedCaseApi.CASE_ID)
        assertTrue(svc.joinedCaseIds().isEmpty())

        // моё приглашение: владелец -> Алиса
        val case = repo.createCase("Рабочий", CaseIcon.Health, SecurityLevel.Critical)
        try { svc.invite(case.vaultCase.id, alisa.id, SharedRole.Owner); fail() } catch (e: SharedCaseError) { assertEquals(SharedCaseError.InvalidRole, e) }
        svc.invite(case.vaultCase.id, alisa.id, SharedRole.Viewer)
        val m = svc.members(case.vaultCase.id)
        assertEquals(2, m.size)
        assertEquals(SharedMemberStatus.Invited, m.first { !it.isMe }.status)
        assertTrue(svc.isShared(case.vaultCase.id))
        try { svc.invite(case.vaultCase.id, alisa.id, SharedRole.Editor); fail() } catch (e: SharedCaseError) { assertEquals(SharedCaseError.AlreadyMember, e) }
        svc.revoke(case.vaultCase.id, alisa.id)
        assertEquals(SharedMemberStatus.Revoked, svc.members(case.vaultCase.id).first { !it.isMe }.status)
        // decline локально скрывает
        try { svc.rotateKeyAfterRevoke(case.vaultCase.id); fail() } catch (e: SharedCaseError) { assertEquals(SharedCaseError.NotImplemented, e) }
    }
}
