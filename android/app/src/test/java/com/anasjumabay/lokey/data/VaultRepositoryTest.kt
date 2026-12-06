package com.anasjumabay.lokey.data

import com.anasjumabay.lokey.core.crypto.RecoveryWords
import com.anasjumabay.lokey.core.mock.MockBackend
import com.anasjumabay.lokey.core.repo.VaultRepositoryImpl
import com.anasjumabay.lokey.core.secure.InMemorySecureStore
import com.anasjumabay.lokey.domain.AuditKind
import com.anasjumabay.lokey.domain.CaseIcon
import com.anasjumabay.lokey.domain.FileKind
import com.anasjumabay.lokey.domain.LoginOutcome
import com.anasjumabay.lokey.domain.SecurityLevel
import com.anasjumabay.lokey.domain.UnlockMethod
import com.anasjumabay.lokey.domain.UploadProgress
import com.anasjumabay.lokey.domain.VaultError
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class VaultRepositoryTest {
    private lateinit var backend: MockBackend
    private lateinit var store: InMemorySecureStore
    private lateinit var repo: VaultRepositoryImpl

    @Before
    fun setUp() {
        backend = MockBackend(latencyMs = null)
        store = InMemorySecureStore()
        repo = VaultRepositoryImpl(backend, store, seedDemo = false, kdfRounds = 1_000)
    }

    private fun signIn() = runBlocking {
        val out = repo.login("anna", "secret1")
        assertTrue(out is LoginOutcome.SignedIn)
    }

    private inline fun <reified E : VaultError> expect(block: () -> Unit): E {
        try { block() } catch (e: VaultError) {
            assertTrue("expected ${E::class.simpleName}, got $e", e is E)
            return e as E
        }
        fail("no error thrown"); throw IllegalStateException()
    }

    @Test
    fun fullRoundTrip() = runBlocking {
        signIn()
        val res = repo.createCase("Паспорта", CaseIcon.Document, SecurityLevel.Critical)
        val id = res.vaultCase.id
        assertTrue(res.vaultCase.isUnlocked)
        assertEquals(12, res.recoveryWords.size)

        repo.lockAll()
        assertFalse(repo.listCases().single().isUnlocked)
        expect<VaultError.NotUnlocked> { runBlocking { repo.listFiles(id) } }

        repo.unlockCase(id, UnlockMethod.KeyString(res.keyString.lowercase().replace("-", " ")))
        assertTrue(repo.listCases().single().isUnlocked)

        // файл
        val stages = ArrayList<UploadProgress.Stage>()
        val data = ByteArray(5000) { (it * 7).toByte() }
        val f = repo.addFile(id, "scan.pdf", FileKind.Pdf, data, note = "заметка") { stages += it.stage }
        assertEquals(UploadProgress.Stage.Encrypting, stages.first())
        assertEquals(UploadProgress.Stage.Done, stages.last())
        assertTrue(UploadProgress.Stage.Uploading in stages && UploadProgress.Stage.Verifying in stages)
        assertArrayEquals(data, repo.openFile(f.id))
        assertEquals(1, repo.listCases().single().fileCount)

        // метаданные, избранное
        val upd = repo.updateFile(f.id, name = "scan2.pdf", favorite = true)
        assertEquals("scan2.pdf", upd.name)
        assertEquals(listOf(f.id), repo.favoriteFiles().map { it.id })
        assertEquals(1, repo.searchAll("SCAN2").size)

        // целостность
        backend.tamper(f.id)
        expect<VaultError.IntegrityFailed> { runBlocking { repo.openFile(f.id) } }
        // (восстановим чистой версией через replace)
        val v2 = repo.replaceFileContent(f.id, "second".toByteArray())
        assertArrayEquals("second".toByteArray(), repo.openFile(v2.id))

        // версии
        val versions = repo.listVersions(f.id)
        assertEquals(2, versions.size)
        assertTrue(versions[0].isCurrent)
        val old = versions[1]
        repo.restoreVersion(f.id, old.id)
        // восстановленная версия — испорченный блоб: целостность по-прежнему ловится
        expect<VaultError.IntegrityFailed> { runBlocking { repo.openFile(f.id) } }
        assertEquals(2, repo.listVersions(f.id).size)
        repo.replaceFileContent(f.id, "third".toByteArray())
        val vs = repo.listVersions(f.id)
        assertArrayEquals("third".toByteArray(), repo.openVersion(f.id, "current"))
        assertEquals(3, vs.size)
        expect<VaultError.IntegrityFailed> { runBlocking { repo.openVersion(f.id, vs[1].id) } }   // испорченный блоб в истории
        assertArrayEquals("second".toByteArray(), repo.openVersion(f.id, vs[2].id))

        // перенос в другой кейс
        val other = repo.createCase("Дом", CaseIcon.Home, SecurityLevel.Standard)
        repo.moveFiles(listOf(f.id), other.vaultCase.id)
        assertTrue(repo.listFiles(id).isEmpty())
        val moved = repo.listFiles(other.vaultCase.id).single()
        assertArrayEquals("third".toByteArray(), repo.openFile(moved.id))
        // закрытый кейс-приёмник нельзя
        repo.lockCase(other.vaultCase.id)
        expect<VaultError.NotUnlocked> { runBlocking { repo.moveFiles(listOf(moved.id), id) } }
        repo.unlockCase(other.vaultCase.id, UnlockMethod.KeyString(other.keyString))

        // корзина
        repo.trashFiles(listOf(moved.id))
        assertTrue(repo.listFiles(other.vaultCase.id).isEmpty())
        // исходник после переноса тоже лежит в корзине (как на iOS)
        assertEquals(setOf(f.id, moved.id), repo.listTrash().map { it.id }.toSet())
        assertEquals("scan2.pdf", repo.listTrash().first { it.id == moved.id }.name)
        repo.restoreFile(moved.id)
        assertEquals(1, repo.listFiles(other.vaultCase.id).size)
        repo.trashFiles(listOf(moved.id))
        repo.purgeFile(moved.id)
        assertTrue(repo.listTrash().none { it.id == moved.id })

        // аудит и хранилище
        val audit = repo.auditLog(50)
        assertTrue(audit.any { it.kind == AuditKind.CaseUnlocked && it.caseName == "Паспорта" })
        assertTrue(audit.any { it.kind == AuditKind.CaseCreated && it.caseName == "Дом" })
        assertTrue(audit.any { it.kind == AuditKind.FileTrashed })
        assertTrue(repo.storageUsage().perCase.any { it.name == "Паспорта" })

        // удаление кейса
        repo.purgeCase(other.vaultCase.id)
        assertEquals(1, repo.listCases().size)
    }

    @Test
    fun fileKeyUnlockAndBiometrics() = runBlocking {
        signIn()
        val a = repo.createCase("A", CaseIcon.Key, SecurityLevel.Standard)
        val b = repo.createCase("B", CaseIcon.Key, SecurityLevel.Standard)
        repo.lockAll()
        // ключ-файл чужого кейса: invalidKeyFormat и счётчик не меняется
        expect<VaultError.InvalidKeyFormat> { runBlocking { repo.unlockCase(a.vaultCase.id, UnlockMethod.KeyFile(b.keyFileData)) } }
        assertEquals(5, repo.unlockStatus(a.vaultCase.id).attemptsLeft)
        repo.unlockCase(a.vaultCase.id, UnlockMethod.KeyFile(a.keyFileData))
        repo.lockCase(a.vaultCase.id)
        repo.unlockCase(a.vaultCase.id, UnlockMethod.Biometrics)
        store.biometricsAvailable = false
        repo.lockCase(a.vaultCase.id)
        expect<VaultError.BiometricsFailed> { runBlocking { repo.unlockCase(a.vaultCase.id, UnlockMethod.Biometrics) } }
        Unit
    }

    @Test
    fun wrongKeyFiveTimesLocksOut() = runBlocking {
        signIn()
        val res = repo.createCase("Секрет", CaseIcon.Wallet, SecurityLevel.Sensitive)
        val id = res.vaultCase.id
        repo.lockAll()
        val wrong = "0000-0000-0000-0000-0000-0000-0000-0000"
        for (n in 1..4) {
            val e = expect<VaultError.WrongKey> { runBlocking { repo.unlockCase(id, UnlockMethod.KeyString(wrong)) } }
            assertEquals(5 - n, e.attemptsLeft)
        }
        expect<VaultError.InvalidKeyFormat> { runBlocking { repo.unlockCase(id, UnlockMethod.KeyString("abc")) } }
        val lock = expect<VaultError.LockedOut> { runBlocking { repo.unlockCase(id, UnlockMethod.KeyString(wrong)) } }
        assertTrue(lock.until.isAfter(java.time.Instant.now().plusSeconds(290)))
        // даже верный ключ в блокировке не принимается
        expect<VaultError.LockedOut> { runBlocking { repo.unlockCase(id, UnlockMethod.KeyString(res.keyString)) } }
        val st = repo.unlockStatus(id)
        assertEquals(0, st.attemptsLeft)
        assertNotNull(st.lockedUntil)
        assertTrue(repo.auditLog(50).count { it.kind == AuditKind.UnlockFailed } == 5)
    }

    @Test
    fun recoverCaseWithWords() = runBlocking {
        signIn()
        val res = repo.createCase("Фото", CaseIcon.Photo, SecurityLevel.Standard)
        val id = res.vaultCase.id
        val f = repo.addFile(id, "a.jpg", FileKind.Jpg, ByteArray(100) { 1 })
        repo.lockAll()
        assertTrue(repo.listCases().single().isRecoverable)

        val bad = RecoveryWords.generate()
        expect<VaultError.RecoveryFailed> { runBlocking { repo.recoverCase(id, bad) } }
        // регистр, пробелы и «ё» нормализуются
        repo.recoverCase(id, res.recoveryWords.map { it.uppercase() })
        assertTrue(repo.listCases().single().isUnlocked)
        assertArrayEquals(ByteArray(100) { 1 }, repo.openFile(f.id))
        assertTrue(repo.auditLog(20).any { it.kind == AuditKind.KeyRecovered })
    }

    @Test
    fun otherDeviceHeaderAndRecovery() = runBlocking {
        signIn()
        val res = repo.createCase("Секретный", CaseIcon.Health, SecurityLevel.Critical)
        // «другое устройство»: свой репозиторий и свой vault key на том же сервере
        val other = VaultRepositoryImpl(backend, InMemorySecureStore(), kdfRounds = 1_000)
        other.restoreSession()
        val c = other.listCases().single()
        assertEquals("Кейс с другого устройства", c.name)
        expect<VaultError.Server> { runBlocking { other.unlockCase(c.id, UnlockMethod.KeyString(res.keyString)) } }
        other.recoverCase(c.id, res.recoveryWords)
        assertTrue(other.listCases().single().isUnlocked)
    }

    @Test
    fun accountRules() = runBlocking {
        expect<VaultError.Validation> { runBlocking { repo.login("a", "123") } }
        expect<VaultError.NotAuthenticated> { runBlocking { repo.login("anna", "wrong-password") } }
        val mfa = repo.login("mfa-user", "secret1")
        val cid = (mfa as LoginOutcome.MfaRequired).challengeId
        expect<VaultError.MfaInvalid> { runBlocking { repo.verifyMFA(cid, "000000") } }
        assertEquals("mfa-user", repo.verifyMFA(cid, "123456").username)
        expect<VaultError.Validation> { runBlocking { repo.confirmPasswordReset("a@b.co", "111111", "longenough") } }
        repo.confirmPasswordReset("a@b.co", "123456", "longenough")
        assertEquals(setOf("Этот телефон", "iPad Pro", "Safari · MacBook"), repo.listSessions().map { it.deviceName }.toSet())
        repo.revokeOtherSessions()
        assertEquals(1, repo.listSessions().size)
        assertEquals(4, repo.plans().size)
        assertEquals("free", repo.subscription().planID)
        assertEquals("plus_10_month", repo.purchase("plus_10_month").planID)
        assertEquals(10_000_000_000L, repo.storageUsage().limitBytes)
    }

    @Test
    fun quotaExceeded() = runBlocking {
        signIn()
        val res = repo.createCase("Q", CaseIcon.Key, SecurityLevel.Standard)
        backend.setLimit(100)
        expect<VaultError.QuotaExceeded> { runBlocking { repo.addFile(res.vaultCase.id, "big", FileKind.Other, ByteArray(500)) } }
        Unit
    }

    @Test
    fun trashAutoPurgeAfter30Days() = runBlocking {
        signIn()
        val res = repo.createCase("T", CaseIcon.Key, SecurityLevel.Standard)
        val f = repo.addFile(res.vaultCase.id, "x", FileKind.Note, ByteArray(10))
        repo.trashFiles(listOf(f.id))
        backend.backdate(f.id, 31)
        assertTrue(repo.listTrash().isEmpty())
    }
}
