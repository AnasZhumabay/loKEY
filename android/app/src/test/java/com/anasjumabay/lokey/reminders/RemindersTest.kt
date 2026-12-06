package com.anasjumabay.lokey.reminders

import com.anasjumabay.lokey.core.reminders.DocumentReminder
import com.anasjumabay.lokey.core.reminders.EncryptedReminderStore
import com.anasjumabay.lokey.core.reminders.ExpiryDateParser
import com.anasjumabay.lokey.core.reminders.InMemoryReminderStore
import com.anasjumabay.lokey.core.reminders.PlannedNotification
import com.anasjumabay.lokey.core.reminders.ReminderAuth
import com.anasjumabay.lokey.core.reminders.ReminderKind
import com.anasjumabay.lokey.core.reminders.ReminderNotifier
import com.anasjumabay.lokey.core.reminders.ReminderPlanner
import com.anasjumabay.lokey.core.reminders.ReminderService
import com.anasjumabay.lokey.core.reminders.ReminderSource
import com.anasjumabay.lokey.domain.CaseIcon
import com.anasjumabay.lokey.domain.FileKind
import com.anasjumabay.lokey.domain.SecurityLevel
import com.anasjumabay.lokey.domain.VaultCase
import com.anasjumabay.lokey.domain.VaultFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

private class FakeNotifier(var state: ReminderAuth = ReminderAuth.Granted) : ReminderNotifier {
    var planned: List<PlannedNotification> = emptyList()
    override fun authState() = state
    override fun replaceAll(plans: List<PlannedNotification>) { planned = plans }
    override fun cancelAll() { planned = emptyList() }
}

class RemindersTest {
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)
    private val today = d(2026, 11, 18)
    private val now = LocalDateTime.of(2026, 11, 18, 12, 0)

    @Test fun parserTable() {
        val cases = listOf(
            "Паспорт. Действителен до 12.05.2030" to d(2030, 5, 12),
            "срок действия: 01/03/28" to d(2028, 3, 1),
            "Valid until 2029-07-31" to d(2029, 7, 31),
            "Date of expiry 5-6-2031" to d(2031, 6, 5),
            "Дата выдачи 01.01.2020, действителен до 01.01.2030" to d(2030, 1, 1),
            "Дата рождения 12.05.2030" to null,
            "Просто дата 12.05.2030" to null,
            "действителен до 31.02.2030" to null,
            "действителен до 12.05.2070" to null,
            "действителен до 12.05.2020" to null,
            "valid until 01.11.2026" to d(2026, 11, 1),
        )
        for ((text, expected) in cases) assertEquals(text, expected, ExpiryDateParser.expiry(text, today))
    }

    @Test fun issuedBetweenKeywordAndDateDisqualifies() {
        // «выдан» ближе к дате, чем «срок действия» — это не срок
        assertNull(ExpiryDateParser.expiry("срок действия паспорта выдан 12.05.2030", today))
    }

    @Test fun sanityBounds() {
        assertTrue(ExpiryDateParser.isSane(d(2026, 11, 18), today))
        assertTrue(ExpiryDateParser.isSane(d(2025, 11, 19), today))
        assertFalse(ExpiryDateParser.isSane(d(2025, 11, 10), today))
        assertTrue(ExpiryDateParser.isSane(d(2056, 11, 18), today))
        assertFalse(ExpiryDateParser.isSane(d(2056, 11, 20), today))
    }

    @Test fun kindClassification() {
        assertEquals(ReminderKind.Passport, ReminderKind.classify("Загранпаспорт.pdf"))
        assertEquals(ReminderKind.Insurance, ReminderKind.classify("Страховой полис"))
        assertEquals(ReminderKind.Other, ReminderKind.classify("random"))
    }

    @Test fun plannerIdentifiersAndTimes() {
        val r = DocumentReminder(id = "abc", fileName = "x", expiresOn = d(2027, 1, 31))
        val plan = ReminderPlanner.plan(listOf(r), now)
        assertEquals(listOf("lokey.reminder.abc.30", "lokey.reminder.abc.7", "lokey.reminder.abc.1"), plan.map { it.identifier })
        assertEquals(
            listOf(LocalDateTime.of(2027, 1, 1, 9, 0), LocalDateTime.of(2027, 1, 24, 9, 0), LocalDateTime.of(2027, 1, 30, 9, 0)),
            plan.map { it.fireAt },
        )
    }

    @Test fun plannerSkipsPastAndDisabled() {
        val soon = DocumentReminder(id = "s", fileName = "x", expiresOn = d(2026, 11, 25))
        assertEquals(listOf("lokey.reminder.s.1"), ReminderPlanner.plan(listOf(soon), now).map { it.identifier })
        assertTrue(ReminderPlanner.plan(listOf(soon.copy(enabled = false)), now).isEmpty())
    }

    @Test fun plannerCapsPending() {
        val many = (0 until 40).map { DocumentReminder(id = "$it", fileName = "x", expiresOn = d(2028, 1, 1).plusDays(it.toLong())) }
        assertEquals(ReminderPlanner.MAX_PENDING, ReminderPlanner.plan(many, now).size)
    }

    @Test fun notificationTextHasNoPersonalData() {
        assertEquals("Срок документа истекает, откройте loKEY", ReminderPlanner.BODY)
    }

    private fun service(n: FakeNotifier, store: InMemoryReminderStore = InMemoryReminderStore(), cases: List<VaultCase> = emptyList(),
                        files: Map<String, List<VaultFile>> = emptyMap(), suspended: Boolean = false) =
        ReminderService(store, n, { cases }, { files[it] ?: emptyList() }, { now }, suspended)

    @Test fun scheduleReplacesAndRespectsPermission() = runBlocking {
        val n = FakeNotifier()
        val s = service(n)
        s.add(DocumentReminder(id = "p", fileName = "Секретный паспорт", expiresOn = d(2027, 6, 1)))
        assertEquals(3, n.planned.size)
        s.schedule()
        assertEquals(3, n.planned.size)
        s.remove("p")
        assertTrue(n.planned.isEmpty())
        n.state = ReminderAuth.Denied
        s.add(DocumentReminder(id = "q", fileName = "x", expiresOn = d(2027, 6, 1)))
        assertTrue(n.planned.isEmpty())
    }

    @Test fun suspendedHidesAndCancels() = runBlocking {
        val n = FakeNotifier()
        val s = service(n)
        s.add(DocumentReminder(id = "p", fileName = "x", expiresOn = d(2027, 6, 1)))
        s.setSuspended(true)
        assertTrue(s.list().isEmpty())
        assertTrue(n.planned.isEmpty())
        s.add(DocumentReminder(id = "z", fileName = "x", expiresOn = d(2027, 6, 1)))
        s.clearAll()   // в приманке настоящие данные не стираются
        s.setSuspended(false)
        assertEquals(listOf("p"), s.list().map { it.id })
        assertEquals(3, n.planned.size)
    }

    @Test fun clearAllWipesAndCancels() = runBlocking {
        val n = FakeNotifier()
        val s = service(n)
        s.add(DocumentReminder(id = "p", fileName = "x", expiresOn = d(2027, 6, 1)))
        s.clearAll()
        assertTrue(s.list().isEmpty()); assertTrue(n.planned.isEmpty())
    }

    @Test fun scanOnlyUnlockedAndKeepsManual() = runBlocking {
        fun case(id: String, unlocked: Boolean) = VaultCase(id, "Кейс $id", CaseIcon.entries.first(), SecurityLevel.entries.first(), false, 1, 0, unlocked, Instant.EPOCH, false)
        fun file(id: String, c: String, name: String) = VaultFile(id, c, name, FileKind.entries.first(), 1, null, false, false, Instant.EPOCH, null, null)
        val files = mapOf(
            "a" to listOf(file("f1", "a", "Паспорт действителен до 12.05.2030"), file("f2", "a", "ничего")),
            "b" to listOf(file("f3", "b", "Права действительны до 01.01.2031")),
        )
        val s = service(FakeNotifier(), cases = listOf(case("a", true), case("b", false)), files = files)
        s.add(DocumentReminder(id = "auto-f1", fileName = "правка", expiresOn = d(2031, 1, 1), source = ReminderSource.Manual))
        assertTrue(s.scan().isEmpty())   // ручную дату не перетираем, закрытый кейс не смотрим
        assertEquals(d(2031, 1, 1), s.list().single().expiresOn)
        val s2 = service(FakeNotifier(), cases = listOf(case("a", true)), files = files)
        val found = s2.scan().single()
        assertEquals("auto-f1", found.id); assertEquals(d(2030, 5, 12), found.expiresOn); assertEquals(ReminderKind.Passport, found.kind)
    }

    @Test fun encryptedStoreRoundTripAndNoPlaintext() = runBlocking {
        val dir = File(System.getProperty("java.io.tmpdir"), "rem-${System.nanoTime()}")
        try {
            val file = File(dir, "reminders.bin")
            val key = ByteArray(32) { it.toByte() }
            val store = EncryptedReminderStore(file) { key }
            val r = DocumentReminder(id = "z", fileName = "Паспорт Иванов", expiresOn = d(2030, 1, 1))
            store.save(listOf(r))
            assertEquals(listOf(r), store.load())
            assertFalse(indexOf(file.readBytes(), "Иванов".toByteArray()) >= 0)
            // другой ключ не читает
            val bad = EncryptedReminderStore(file) { ByteArray(32) { 7 } }
            assertTrue(runCatching { bad.load() }.isFailure)
        } finally { dir.deleteRecursively() }
    }

    private fun indexOf(h: ByteArray, n: ByteArray): Int {
        outer@ for (i in 0..h.size - n.size) { for (j in n.indices) if (h[i + j] != n[j]) continue@outer; return i }
        return -1
    }
}
