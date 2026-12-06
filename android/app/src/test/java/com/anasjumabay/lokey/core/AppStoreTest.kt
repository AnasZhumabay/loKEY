package com.anasjumabay.lokey.core

import com.anasjumabay.lokey.app.AppAppearance
import com.anasjumabay.lokey.app.AppPrefs
import com.anasjumabay.lokey.app.AppStore
import com.anasjumabay.lokey.app.Phase
import com.anasjumabay.lokey.domain.CaseIcon
import com.anasjumabay.lokey.domain.SecurityLevel
import com.anasjumabay.lokey.domain.VaultCase
import com.anasjumabay.lokey.domain.VaultError
import com.anasjumabay.lokey.domain.VaultRepository
import java.lang.reflect.Proxy
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppStoreTest {
    class Prefs : AppPrefs {
        override var autoLockMinutes = 1
        override var biometricsEnabled = true
        override var appearance = AppAppearance.System
        override var keysSaved = false
        override var onboardingDone = true
    }

    private var unlocked = true
    private var lockAllCalls = 0

    private fun repo(): VaultRepository = Proxy.newProxyInstance(
        javaClass.classLoader, arrayOf(VaultRepository::class.java),
    ) { _, m, _ ->
        when (m.name) {
            "restoreSession" -> null
            "listCases" -> listOf(VaultCase("c", "n", CaseIcon.Key, SecurityLevel.Standard, false, 0, 0, unlocked, Instant.EPOCH, true))
            "storageUsage" -> throw VaultError.Network
            "lockAll" -> { lockAllCalls++; unlocked = false; null }
            else -> null
        }
    }.let {
        @Suppress("UNCHECKED_CAST")
        // suspend-методы через Proxy получают Continuation последним аргументом; возвращаем значение напрямую
        it as VaultRepository
    }

    @Test fun autoLockCountdownAndLock() = runTest {
        var now = 0L
        val store = AppStore(repo(), Prefs(), TestScope(UnconfinedTestDispatcher(testScheduler)), clock = { now })
        store.bootstrap()
        store.stopTimer()
        assertEquals(Phase.SignedOut, store.phase.value)
        store.refreshCases()
        assertEquals(60, store.secondsUntilAutoLock.value)
        now = 20_000; store.tick()
        assertEquals(40, store.secondsUntilAutoLock.value)
        now = 60_000; store.tick()
        assertEquals(1, lockAllCalls)
        assertEquals(1, store.lockWave.value)
        assertNull(store.secondsUntilAutoLock.value)
        store.stopTimer()
    }
}
