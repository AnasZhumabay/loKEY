package com.anasjumabay.lokey.phase4

import com.anasjumabay.lokey.app.AppStore
import com.anasjumabay.lokey.app.SecurityItem
import com.anasjumabay.lokey.app.applyFix
import com.anasjumabay.lokey.app.securityItems
import com.anasjumabay.lokey.app.securityScore
import com.anasjumabay.lokey.core.AppStoreTest
import com.anasjumabay.lokey.domain.AuditEvent
import com.anasjumabay.lokey.domain.AuditKind
import com.anasjumabay.lokey.domain.VaultRepository
import com.anasjumabay.lokey.ui.screens.recap.RecapBuilder
import com.anasjumabay.lokey.ui.screens.recap.RecapSeason
import com.anasjumabay.lokey.ui.screens.recap.plural
import java.lang.reflect.Proxy
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class Phase4Test {
    @Test fun pluralRussian() {
        assertEquals("файл", plural(1, "файл", "файла", "файлов"))
        assertEquals("файла", plural(3, "файл", "файла", "файлов"))
        assertEquals("файлов", plural(11, "файл", "файла", "файлов"))
        assertEquals("файл", plural(21, "файл", "файла", "файлов"))
        assertEquals("файлов", plural(112, "файл", "файла", "файлов"))
    }

    @Test fun recapSeasonWindow() {
        assertTrue(RecapSeason.isOpen(LocalDate.of(2026, 12, 1)))
        assertTrue(RecapSeason.isOpen(LocalDate.of(2027, 1, 15)))
        assertFalse(RecapSeason.isOpen(LocalDate.of(2027, 1, 16)))
        assertFalse(RecapSeason.isOpen(LocalDate.of(2026, 11, 30)))
        assertEquals(2026, RecapSeason.year(LocalDate.of(2026, 12, 6)))
        assertEquals(2026, RecapSeason.year(LocalDate.of(2027, 1, 10)))
    }

    private fun at(y: Int, m: Int) = LocalDate.of(y, m, 10).atStartOfDay(ZoneId.systemDefault()).toInstant()

    private fun repo(events: List<AuditEvent>): VaultRepository = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(VaultRepository::class.java)) { _, m, _ ->
        when (m.name) { "auditLog" -> events; "listCases" -> emptyList<Any>(); else -> null }
    } as VaultRepository

    @Test fun securityScoreAndFixes() = runTest {
        val prefs = AppStoreTest.Prefs().apply { autoLockMinutes = 15; biometricsEnabled = false }
        val store = AppStore(repo(emptyList()), prefs, TestScope(UnconfinedTestDispatcher(testScheduler)))
        assertEquals(6, store.securityItems.size)
        assertEquals(0f, store.securityScore, 0.001f)
        store.applyFix(SecurityItem.Fix.AutoLock)
        store.applyFix(SecurityItem.Fix.Biometrics)
        store.applyFix(SecurityItem.Fix.KeysSaved)
        store.applyFix(SecurityItem.Fix.HideNames)
        assertEquals(5, store.autoLockMinutes.value)
        assertEquals(4f / 6f, store.securityScore, 0.001f)
        store.stopTimer()
    }

    @Test fun recapCountsOnlyThisYear() = runTest {
        val ev = listOf(
            AuditEvent("1", AuditKind.CaseUnlocked, "Паспорта", "d", at(2026, 3)),
            AuditEvent("2", AuditKind.CaseUnlocked, "Паспорта", "d", at(2026, 3)),
            AuditEvent("3", AuditKind.CaseUnlocked, "Медицина", "d", at(2026, 5)),
            AuditEvent("4", AuditKind.FileAdded, "Медицина", "d", at(2026, 3)),
            AuditEvent("5", AuditKind.UnlockFailed, "Медицина", "d", at(2026, 7)),
            AuditEvent("6", AuditKind.CaseUnlocked, "Старое", "d", at(2025, 3)),
        )
        val store = AppStore(repo(ev), AppStoreTest.Prefs(), TestScope(UnconfinedTestDispatcher(testScheduler)))
        val s = RecapBuilder.build(store, LocalDate.of(2026, 12, 6))
        assertEquals(2026, s.year)
        assertEquals(3, s.unlocks)
        assertEquals("Паспорта", s.topCaseName)
        assertEquals(2, s.topCaseUnlocks)
        assertEquals(3, s.busiestMonth)
        assertEquals(1, s.failedAttempts)
        assertEquals(1, s.filesHeadline)
        store.stopTimer()
    }
}
