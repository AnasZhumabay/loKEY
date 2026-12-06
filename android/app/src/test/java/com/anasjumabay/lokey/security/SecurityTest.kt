package com.anasjumabay.lokey.security

import com.anasjumabay.lokey.app.AppAppearance
import com.anasjumabay.lokey.app.AppPrefs
import com.anasjumabay.lokey.app.AppStore
import com.anasjumabay.lokey.core.crypto.KeyFormat
import com.anasjumabay.lokey.core.mock.MockBackend
import com.anasjumabay.lokey.core.repo.AttemptDecision
import com.anasjumabay.lokey.core.repo.VaultRepositoryImpl
import com.anasjumabay.lokey.core.secure.InMemorySecureStore
import com.anasjumabay.lokey.core.security.DuressPIN
import com.anasjumabay.lokey.core.security.DuressPINStore
import com.anasjumabay.lokey.core.security.SecurityEventDTO
import com.anasjumabay.lokey.domain.CaseIcon
import com.anasjumabay.lokey.domain.FileKind
import com.anasjumabay.lokey.domain.LoginOutcome
import com.anasjumabay.lokey.domain.SecurityLevel
import com.anasjumabay.lokey.domain.UnlockMethod
import com.anasjumabay.lokey.domain.VaultError
import com.anasjumabay.lokey.domain.WipePolicy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DuressPINTest {
    @Test fun formatAndSimplicityRules() {
        assertTrue(DuressPIN.isFormatValid("483920"))
        assertFalse(DuressPIN.isFormatValid("48392"))
        assertFalse(DuressPIN.isFormatValid("4839201"))
        assertFalse(DuressPIN.isFormatValid("48392a"))
        assertFalse(DuressPIN.isFormatValid("٤٨٣٩٢٠"))  // не ASCII
        for (bad in listOf("111111", "000000", "123456", "654321", "234567")) assertTrue(bad, DuressPIN.isTooSimple(bad))
        assertFalse(DuressPIN.isTooSimple("483920"))
        assertEquals("PIN — ровно 6 цифр", (try { DuressPIN.validate("12"); null } catch (e: VaultError.Validation) { e.message }))
        assertEquals("Слишком простой PIN. Выберите другой", (try { DuressPIN.validate("123456"); null } catch (e: VaultError.Validation) { e.message }))
    }

    @Test fun hashSaltAndCompare() {
        val r1 = DuressPIN.make("483920", 1000)
        val r2 = DuressPIN.make("483920", 1000)
        assertEquals(16, r1.salt.size); assertEquals(32, r1.hash.size)
        assertFalse(r1.salt.contentEquals(r2.salt))        // уникальная соль
        assertFalse(r1.hash.contentEquals(r2.hash))
        assertTrue(DuressPIN.verify("483920", r1))
        assertFalse(DuressPIN.verify("483921", r1))
        assertFalse(DuressPIN.verify("48392", r1))
        assertTrue(DuressPIN.constantTimeEqual(byteArrayOf(1, 2), byteArrayOf(1, 2)))
        assertFalse(DuressPIN.constantTimeEqual(byteArrayOf(1, 2), byteArrayOf(1, 3)))
        assertFalse(DuressPIN.constantTimeEqual(byteArrayOf(1, 2), byteArrayOf(1)))
        assertEquals(150_000, DuressPIN.DEFAULT_ROUNDS)
    }

    @Test fun storeKeepsOnlySaltAndHash() {
        val mem = InMemorySecureStore()
        val s = DuressPINStore(mem, 1000)
        assertFalse(s.isSet)
        s.save("483920")
        assertTrue(s.isSet); assertTrue(s.matches("483920")); assertFalse(s.matches("111112"))
        assertFalse(String(mem.read("duress.pin")!!).contains("483920"))
        s.clear(); assertFalse(s.isSet)
    }
}

class AttemptDecisionTest {
    private val n3 = WipePolicy(true, 3)
    private val n10 = WipePolicy(true, 10)
    private val off = WipePolicy.Off

    @Test fun wipeAfterThree() {
        assertEquals(AttemptDecision.Wrong(2), AttemptDecision.after(1, n3, 5))
        assertEquals(AttemptDecision.Wrong(1), AttemptDecision.after(2, n3, 5))
        assertEquals(AttemptDecision.Wipe, AttemptDecision.after(3, n3, 5))
    }

    @Test fun wipeAfterTenWithLocksEveryFive() {
        assertEquals(AttemptDecision.Wrong(6), AttemptDecision.after(4, n10, 5))
        assertEquals(AttemptDecision.Lock, AttemptDecision.after(5, n10, 5))
        assertEquals(AttemptDecision.Wrong(4), AttemptDecision.after(6, n10, 5))
        assertEquals(AttemptDecision.Lock, AttemptDecision.after(5, n10, 5))
        assertEquals(AttemptDecision.Wipe, AttemptDecision.after(10, n10, 5))
    }

    @Test fun disabledLocksAtFive() {
        assertEquals(AttemptDecision.Wrong(4), AttemptDecision.after(1, off, 5))
        assertEquals(AttemptDecision.Wrong(1), AttemptDecision.after(4, off, 5))
        assertEquals(AttemptDecision.Lock, AttemptDecision.after(5, off, 5))
        assertEquals(AttemptDecision.Lock, AttemptDecision.after(7, off, 5))
        assertEquals(WipePolicy(true, 10), WipePolicy(true, 99).clamped)
        assertEquals(WipePolicy(true, 3), WipePolicy(true, 0).clamped)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class DecoyAndWipeTest {
    private val mem = InMemorySecureStore()
    private val backend = MockBackend(latencyMs = null)
    private val events = mutableListOf<SecurityEventDTO>()
    private fun newRepo() = VaultRepositoryImpl(backend, mem, seedDemo = false, kdfRounds = 1_000, securityEvents = { events += it }, duressRounds = 1_000)
    private var repo = newRepo()

    private suspend fun signIn() { assertTrue(repo.login("anna", "secret1") is LoginOutcome.SignedIn) }
    private fun wrongKey() = KeyFormat.format(KeyFormat.generateSecret())

    @Test fun duressSettingRules() = runBlocking {
        signIn()
        assertFalse(repo.duressEnabled)
        try { repo.setDuressPIN("123456"); fail() } catch (e: VaultError.Validation) {}
        repo.setDuressPIN("483920")
        assertTrue(repo.duressEnabled)
        assertFalse(repo.unlockAppWithDuress("111112"))
        assertFalse(repo.isDecoy)
        repo.setDuressPIN(null)
        assertFalse(repo.duressEnabled)
    }

    @Test fun decoyFlowEnterUseAndExit() = runBlocking {
        signIn()
        val real = repo.createCase("Паспорта", CaseIcon.Document, SecurityLevel.Critical)
        repo.setDuressPIN("483920")
        assertTrue(repo.unlockAppWithDuress("483920"))
        assertTrue(repo.isDecoy)
        assertFalse(repo.duressEnabled)
        assertEquals(WipePolicy.Off, repo.wipePolicy)

        val cases = repo.listCases()
        assertEquals(listOf("Рецепты", "Рабочее"), cases.map { it.name })
        assertTrue(cases.all { it.isUnlocked } && cases.none { it.id == real.vaultCase.id })
        val files = repo.listFiles(cases[0].id)
        assertEquals(setOf("Борщ", "Шарлотка", "Плов"), files.map { it.name }.toSet())
        assertTrue(String(repo.openFile(files.first { it.name == "Борщ" }.id)).contains("Свёкла"))
        val added = repo.addFile(cases[0].id, "x.txt", FileKind.Note, "hi".toByteArray())
        assertEquals("hi", String(repo.openFile(added.id)))
        assertEquals(4, repo.listFiles(cases[0].id).size)
        // любая формально верная попытка открывает приманку
        repo.lockAll()
        assertFalse(repo.listCases().any { it.isUnlocked })
        repo.unlockCase(cases[1].id, UnlockMethod.KeyString(wrongKey()))
        assertTrue(repo.listCases().first { it.id == cases[1].id }.isUnlocked)
        // настройки в приманке — no-op
        repo.setWipePolicy(WipePolicy(true, 3)); repo.setDuressPIN(null)
        assertEquals(WipePolicy.Off, repo.wipePolicy)
        Thread.sleep(50)
        assertTrue(events.any { it.kind == "duressUnlock" })

        // выход: флаг exited, реальная сессия не восстанавливается
        repo.logout()
        assertFalse(repo.isDecoy)
        assertEquals("exited", String(mem.read("decoy.state")!!))
        repo = newRepo()
        assertNull(repo.restoreSession())
        // настоящий вход снимает флаг; настоящие данные целы
        signIn()
        assertNull(mem.read("decoy.state"))
        assertEquals(listOf("Паспорта"), repo.listCases().map { it.name })
        assertTrue(repo.duressEnabled)
    }

    @Test fun activeFlagRestoresDecoyAfterRestart() = runBlocking {
        signIn(); repo.setDuressPIN("483920"); repo.unlockAppWithDuress("483920")
        assertEquals("active", String(mem.read("decoy.state")!!))
        repo = newRepo()
        val acc = repo.restoreSession()
        assertNotNull(acc)
        assertNotEquals("me", acc!!.username)   // профиль не должен выдавать приманку
        assertTrue(acc.email.isNotEmpty())
        assertTrue(repo.isDecoy)
        assertEquals(2, repo.listCases().size)
    }

    @Test fun offlineDecoyRestartKeepsCachedProfile() = runBlocking {
        signIn(); repo.setDuressPIN("483920"); repo.unlockAppWithDuress("483920")
        // Перезапуск без сессии на сервере (офлайн): профиль берётся из локальной копии, не «@me».
        repo = VaultRepositoryImpl(MockBackend(latencyMs = null), mem, seedDemo = false, kdfRounds = 1_000, securityEvents = { events += it }, duressRounds = 1_000)
        val acc = repo.restoreSession()!!
        assertEquals("anna", acc.username)
        assertTrue(repo.isDecoy)
        repo.logout()
        assertNull(mem.read("decoy.profile"))
    }

    @Test fun wipeDeletesLocalSecretAfterN() = runBlocking {
        signIn()
        repo.setWipePolicy(WipePolicy(true, 3))
        assertEquals(WipePolicy(true, 3), repo.wipePolicy)
        val id = repo.createCase("Секрет", CaseIcon.Key, SecurityLevel.Sensitive).vaultCase.id
        repo.lockAll()
        assertTrue(mem.hasCaseSecret(id))
        assertEquals(3, repo.unlockStatus(id).attemptsLeft)
        for (left in listOf(2, 1)) {
            try { repo.unlockCase(id, UnlockMethod.KeyString(wrongKey())); fail() } catch (e: VaultError.WrongKey) { assertEquals(left, e.attemptsLeft) }
        }
        try { repo.unlockCase(id, UnlockMethod.KeyString(wrongKey())); fail() } catch (e: VaultError.LocalKeyWiped) {}
        assertFalse(mem.hasCaseSecret(id))
        assertEquals(3, repo.unlockStatus(id).attemptsLeft)   // счётчик сброшен
        Thread.sleep(50)
        assertTrue(events.any { it.kind == "caseWiped" && it.caseId == id })
        try { repo.unlockCase(id, UnlockMethod.Biometrics); fail() } catch (e: VaultError.BiometricsFailed) {}
    }

    @Test fun disabledPolicyStillLocksAtFive() = runBlocking {
        signIn()
        val id = repo.createCase("Кейс", CaseIcon.Key, SecurityLevel.Standard).vaultCase.id
        repo.lockAll()
        repeat(4) { try { repo.unlockCase(id, UnlockMethod.KeyString(wrongKey())); fail() } catch (e: VaultError.WrongKey) {} }
        try { repo.unlockCase(id, UnlockMethod.KeyString(wrongKey())); fail() } catch (e: VaultError.LockedOut) {}
        assertTrue(mem.hasCaseSecret(id))
        Thread.sleep(50)
        assertTrue(events.any { it.kind == "tooManyAttempts" })
    }

    private class Prefs : AppPrefs {
        override var autoLockMinutes = 15
        override var biometricsEnabled = true
        override var appearance = AppAppearance.System
        override var keysSaved = false
        override var onboardingDone = true
        val archived = HashMap<String, Set<String>>()
        override fun archivedCases(accountId: String) = archived[accountId] ?: emptySet()
        override fun setArchivedCases(accountId: String, ids: Set<String>) { archived[accountId] = ids }
    }

    @Test fun appStoreEnterDuressAndArchive() = runBlocking {
        val prefs = Prefs()
        val store = AppStore(repo, prefs, TestScope(UnconfinedTestDispatcher()))
        val hook = mutableListOf<Boolean>()
        store.onDecoyChanged = { hook += it }
        store.login("anna", "secret1")
        store.stopTimer()
        val c = repo.createCase("Док", CaseIcon.Document, SecurityLevel.Standard).vaultCase
        store.refreshCases()
        store.setArchived(c.id, true)
        assertEquals(setOf(c.id), store.archivedCaseIDs.value)
        assertEquals(setOf(c.id), prefs.archived[store.account.value!!.id])
        assertTrue(store.activeCases.isEmpty()); assertEquals(1, store.archivedCases.size)
        store.setArchived(c.id, false)
        assertEquals(1, store.activeCases.size)

        repo.setDuressPIN("483920")
        assertFalse(store.enterDuress("111112"))
        assertFalse(store.isDecoy.value)
        assertTrue(store.enterDuress("483920"))
        store.stopTimer()
        assertTrue(store.isDecoy.value)
        assertEquals(listOf(false, true), hook)
        assertEquals(listOf("Рецепты", "Рабочее"), store.cases.value.map { it.name })
        store.signOut()
        assertFalse(store.isDecoy.value)
        assertEquals("exited", String(mem.read("decoy.state")!!))
    }
}
