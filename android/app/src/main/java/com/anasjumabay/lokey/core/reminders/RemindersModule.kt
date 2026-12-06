package com.anasjumabay.lokey.core.reminders

import com.anasjumabay.lokey.app.Phase
import com.anasjumabay.lokey.app.ServiceLocator
import com.anasjumabay.lokey.core.crypto.CryptoService
import kotlinx.coroutines.launch
import java.io.File

/** Склейка напоминаний с приложением (ServiceLocator не меняем). [start] вызывается из Application.onCreate. */
object RemindersModule {
    private const val KEY_NAME = "reminders.key"

    val notifier: AlarmReminderNotifier by lazy { AlarmReminderNotifier(ServiceLocator.appContext) }

    @Synchronized
    private fun deviceKey(): ByteArray {
        val s = ServiceLocator.secureStore
        s.read(KEY_NAME)?.let { if (it.size == 32) return it }
        return CryptoService.randomBytes(32).also { s.write(KEY_NAME, it) }
    }

    val service: ReminderService by lazy {
        val repo = ServiceLocator.repository
        // Режим приманки переживает перезапуск (флаг пишет модуль защиты): тогда стартуем уже «приостановленными».
        val decoy = runCatching { ServiceLocator.secureStore.read("decoy.state")?.toString(Charsets.UTF_8) == "active" }.getOrDefault(false)
        ReminderService(
            store = EncryptedReminderStore(File(ServiceLocator.appContext.noBackupFilesDir, "reminders/reminders.bin")) { deviceKey() },
            notifier = notifier,
            listCases = { repo.listCases() },
            listFiles = { repo.listFiles(it) },
            suspended = decoy,
        )
    }

    private var started = false

    @Synchronized
    fun start() {
        if (started) return
        started = true
        val store = ServiceLocator.appStore
        val scope = ServiceLocator.scope
        // Приманка: напоминания скрыты и не планируются.
        val prev = store.onDecoyChanged
        store.onDecoyChanged = { on -> prev?.invoke(on); scope.launch { service.setSuspended(on) } }
        scope.launch {
            var last = store.phase.value
            store.phase.collect { p ->
                when {
                    p == Phase.SignedIn -> service.schedule()
                    // Только настоящий выход из аккаунта стирает напоминания; холодный старт без сессии — нет.
                    p == Phase.SignedOut && last == Phase.SignedIn -> service.clearAll()
                }
                last = p
            }
        }
    }
}
