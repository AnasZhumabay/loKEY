package com.anasjumabay.lokey.backup

import com.anasjumabay.lokey.core.backup.*
import com.anasjumabay.lokey.domain.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy
import java.time.Instant

class BackupTest {
    private val v = Json.parseToJsonElement(
        javaClass.classLoader!!.getResourceAsStream("ios_p3_vectors.json")!!.readBytes().toString(Charsets.UTF_8),
    ).jsonObject
    private fun s(k: String) = v[k]!!.jsonPrimitive.content
    private fun hex(h: String) = ByteArray(h.length / 2) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    private fun hexOf(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    private val pass = s("backup_passphrase")

    @Test fun readsIosArchive() {
        val archive = hex(s("backup_archive_hex"))
        val r = BackupArchive.Reader(archive, pass)
        assertEquals(s("backup_rounds").toInt(), r.header.rounds)
        assertEquals(s("backup_key_hex"), hexOf(BackupArchive.deriveKey(pass, r.header.salt, r.header.rounds)))
        val m = BackupManifest.decode(r.next())!!
        assertEquals(1, m.formatVersion)
        assertEquals(2, m.files.size)
        val f1 = r.next(); val f2 = r.next()
        assertEquals(s("backup_file1_utf8"), String(f1, Charsets.UTF_8))
        assertEquals(s("backup_file2_hex"), hexOf(f2))
        assertEquals(m.files[0].sha256, BackupArchive.sha256Hex(f1))
        assertEquals(m.files[1].sha256, BackupArchive.sha256Hex(f2))
        assertFalse(r.hasMore)
    }

    @Test fun wrongPassphrase() {
        val archive = hex(s("backup_archive_hex"))
        val r = BackupArchive.Reader(archive, "неверная фраза")
        assertEquals(BackupError.WrongPassphraseOrCorrupted, runCatching { r.next() }.exceptionOrNull())
    }

    @Test fun garbageAndTruncated() {
        assertEquals(BackupError.NotABackup, runCatching { BackupArchive.Reader(ByteArray(10), "x") }.exceptionOrNull())
        assertEquals(BackupError.NotABackup, runCatching { BackupArchive.Reader("not a backup file at all, definitely".toByteArray(), "x") }.exceptionOrNull())
        val archive = hex(s("backup_archive_hex"))
        val ver2 = archive.copyOf().also { it[5] = 2 }
        assertEquals(BackupError.UnsupportedVersion(2), runCatching { BackupArchive.Reader(ver2, pass) }.exceptionOrNull())
        val trunc = archive.copyOf(archive.size - 5)
        val r = BackupArchive.Reader(trunc, pass)
        r.next() // манифест цел (если обрезан последний файл)
        r.next()
        assertEquals(BackupError.WrongPassphraseOrCorrupted, runCatching { r.next() }.exceptionOrNull())
        val tampered = archive.copyOf().also { it[it.size - 3] = (it[it.size - 3].toInt() xor 1).toByte() }
        val r2 = BackupArchive.Reader(tampered, pass); r2.next(); r2.next()
        assertEquals(BackupError.WrongPassphraseOrCorrupted, runCatching { r2.next() }.exceptionOrNull())
    }

    @Test fun roundTripAndExportForIos() {
        val files = listOf("Паспорт ё 4510".toByteArray(), ByteArray(300) { (it * 7).toByte() })
        val w = BackupArchive.Writer(pass, 1000)
        val manifest = BackupManifest(
            1, Instant.parse("2026-01-02T03:04:05Z"), "1.0", "Android",
            listOf(BackupManifest.CaseEntry("c1", "Док", "document", "standard", false)),
            files.mapIndexed { i, b -> BackupManifest.FileEntry("f$i", "c1", "file$i.bin", "other", if (i == 0) "заметка" else null, null, false, b.size.toLong(), BackupArchive.sha256Hex(b)) },
            listOf("Закрытый"),
        )
        w.append(BackupManifest.encode(manifest)); files.forEach { w.append(it) }
        val data = w.data
        val r = BackupArchive.Reader(data, pass)
        assertEquals(manifest, BackupManifest.decode(r.next()))
        files.forEach { assertArrayEquals(it, r.next()) }
        assertFalse(r.hasMore)
        assertTrue(String(BackupManifest.encode(manifest)).contains("\"createdAt\":\"2026-01-02T03:04:05Z\""))
        // Трейлинг-мусор не ломает чтение, hasMore = true
        val r3 = BackupArchive.Reader(data + byteArrayOf(1, 2, 3), pass); r3.next(); files.forEach { r3.next() }
        assertTrue(r3.hasMore)

        val dir = File("build").also { it.mkdirs() }
        File(dir, "android_backup.lokeybackup").writeBytes(data)
        File(dir, "android_backup.json").writeText(
            """{"passphrase":${Json.encodeToString(kotlinx.serialization.serializer<String>(), pass)},"rounds":1000,"files":[""" +
                files.joinToString(",") { "\"${hexOf(it)}\"" } + "]}",
        )
    }

    @Test fun strengthMatchesIos() {
        val m = v["passphrase_strength"]!!.jsonObject
        m.forEach { (k, x) -> assertEquals(k, x.jsonPrimitive.int, PassphraseRules.strength(k)) }
    }

    @Test fun asciiHeader() {
        assertEquals("{\"d\":\"\\u0410\\u043d\"}", ApiBackupServer.asciiJson("{\"d\":\"Ан\"}"))
    }

    // region service
    private class Repo {
        val cases = mutableListOf<VaultCase>()
        val files = mutableMapOf<String, VaultFile>()
        val data = mutableMapOf<String, ByteArray>()
        var n = 0
    }

    private fun case(id: String, name: String, open: Boolean) =
        VaultCase(id, name, CaseIcon.Wallet, SecurityLevel.Sensitive, false, 0, 0, open, Instant.EPOCH, false)

    private fun fakeRepo(st: Repo): VaultRepository = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(VaultRepository::class.java)) { _, m, a ->
        when (m.name) {
            "listCases" -> st.cases.toList()
            "listFiles" -> st.files.values.filter { it.caseID == a[0] }
            "openFile" -> st.data[a[0] as String]!!
            "createCase" -> {
                val c = case("new${st.n++}", a[0] as String, true).copy(icon = a[1] as CaseIcon, level = a[2] as SecurityLevel)
                st.cases += c
                NewCaseResult(c, "", "", ByteArray(0), emptyList())
            }
            "addFile" -> {
                val id = "nf${st.n++}"
                val f = VaultFile(id, a[0] as String, a[1] as String, a[2] as FileKind, (a[3] as ByteArray).size.toLong(), a[4] as String?, false, false, Instant.EPOCH, null, a[5] as String?)
                st.files[id] = f; st.data[id] = a[3] as ByteArray; f
            }
            else -> throw UnsupportedOperationException(m.name)
        }
    } as VaultRepository

    @Test fun serviceRoundTrip(): Unit = runBlocking {
        val src = Repo()
        src.cases += case("c1", "Документы", true); src.cases += case("c2", "Закрытый", false)
        val body = "секрет".toByteArray()
        src.files["f1"] = VaultFile("f1", "c1", "a.txt", FileKind.Note, 6, "н", false, false, Instant.EPOCH, null, "ocr")
        src.files["f2"] = VaultFile("f2", "c1", "del.txt", FileKind.Note, 6, null, false, false, Instant.EPOCH, Instant.EPOCH, null)
        src.data["f1"] = body; src.data["f2"] = body
        val dir = File("build/tmp-backups-${System.nanoTime()}")
        val server = InMemoryBackupServer()
        val svc = BackupService(fakeRepo(src), server, FileBackupStore(dir), MemoryBackupSettings(), rounds = 1000)

        assertEquals(BackupError.WeakPassphrase, runCatching { svc.createBackup(BackupDestination.Phone, "short") }.exceptionOrNull())
        for (d in BackupDestination.entries) {
            val s = svc.createBackup(d, pass)
            assertEquals(d == BackupDestination.File, s.fileBytes != null)
        }
        val list = svc.listBackups()
        assertEquals(2, list.size) // телефон + сервер
        val dst = Repo()
        val svc2 = BackupService(fakeRepo(dst), server, FileBackupStore(dir), MemoryBackupSettings(), rounds = 1000)
        for (b in list) {
            val rep = svc2.restore(b, pass)
            assertEquals(1, rep.restoredCases); assertEquals(1, rep.restoredFiles)
            assertTrue(rep.warnings.contains("Закрытые кейсы не вошли в копию"))
        }
        assertEquals("Документы (из копии)", dst.cases.first().name)
        assertEquals(CaseIcon.Wallet, dst.cases.first().icon)
        assertArrayEquals(body, dst.data.values.first())
        assertEquals(BackupError.WrongPassphraseOrCorrupted, runCatching { svc2.restore(list[0], "не та фраза 1234") }.exceptionOrNull())
        list.forEach { svc.delete(it) }
        assertTrue(svc.listBackups().isEmpty())
        val decoy = BackupService(fakeRepo(src), server, FileBackupStore(dir), MemoryBackupSettings(), isDecoy = { true })
        assertEquals(BackupError.Unavailable, runCatching { decoy.createBackup(BackupDestination.Phone, pass) }.exceptionOrNull())
        dir.deleteRecursively()
    }
    // endregion
}
