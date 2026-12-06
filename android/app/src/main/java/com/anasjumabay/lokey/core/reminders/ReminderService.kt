package com.anasjumabay.lokey.core.reminders

import com.anasjumabay.lokey.domain.VaultCase
import com.anasjumabay.lokey.domain.VaultFile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.LocalDateTime

/** Платформенный слой уведомлений (в приложении — AlarmManager, в тестах — фейк). */
interface ReminderNotifier {
    fun authState(): ReminderAuth
    /** Снимает все ранее поставленные напоминания loKEY и ставит [plans]. */
    fun replaceAll(plans: List<PlannedNotification>)
    fun cancelAll()
}

/** Сервис напоминаний (iOS ReminderServiceImpl). Все операции сериализуются. */
class ReminderService(
    private val store: ReminderStore,
    private val notifier: ReminderNotifier,
    private val listCases: suspend () -> List<VaultCase>,
    private val listFiles: suspend (caseID: String) -> List<VaultFile>,
    private val now: () -> LocalDateTime = { LocalDateTime.now() },
    suspended: Boolean = false,
) {
    private val mutex = Mutex()
    @Volatile private var suspended = suspended

    private suspend fun loadLocked(): List<DocumentReminder> =
        if (suspended) emptyList() else (runCatching { store.load() }.getOrDefault(emptyList())).sortedBy { it.expiresOn }

    private fun scheduleLocked(all: List<DocumentReminder>) {
        if (suspended || notifier.authState() != ReminderAuth.Granted) { notifier.cancelAll(); return }
        notifier.replaceAll(ReminderPlanner.plan(all, now()))
    }

    suspend fun clearAll() = mutex.withLock {
        // В режиме приманки настоящие данные не трогаем (выход из аккаунта под принуждением их не стирает).
        if (!suspended) runCatching { store.save(emptyList()) }
        notifier.cancelAll()
    }

    suspend fun setSuspended(on: Boolean) = mutex.withLock {
        suspended = on
        scheduleLocked(loadLocked())
    }

    suspend fun list(): List<DocumentReminder> = mutex.withLock { loadLocked() }

    suspend fun add(r: DocumentReminder) = mutex.withLock {
        if (suspended) return@withLock
        val all = loadLocked().filter { it.id != r.id } + r
        runCatching { store.save(all) }
        scheduleLocked(all)
    }

    suspend fun update(r: DocumentReminder) = add(r)

    suspend fun remove(id: String) = mutex.withLock {
        if (suspended) return@withLock
        val all = loadLocked().filter { it.id != id }
        runCatching { store.save(all) }
        scheduleLocked(all)
    }

    /** Ищет даты окончания в открытых кейсах (имя файла, заметка, OCR). Возвращает найденное и сохраняет. */
    suspend fun scan(): List<DocumentReminder> = mutex.withLock {
        if (suspended) return@withLock emptyList()
        val today: LocalDate = now().toLocalDate()
        val cases = runCatching { listCases() }.getOrNull() ?: return@withLock emptyList()
        val found = ArrayList<DocumentReminder>()
        for (c in cases.filter { it.isUnlocked }) {
            val files = runCatching { listFiles(c.id) }.getOrNull() ?: continue
            for (f in files.filter { it.deletedAt == null }) {
                val text = listOf(f.name, f.note ?: "", f.ocr ?: "").joinToString("\n")
                val date = ExpiryDateParser.expiry(text, today) ?: continue
                found += DocumentReminder(
                    id = "auto-${f.id}", fileId = f.id, caseId = c.id, caseName = c.name, fileName = f.name,
                    kind = ReminderKind.classify(text), expiresOn = date, source = ReminderSource.Auto,
                )
            }
        }
        var all = loadLocked()
        val result = ArrayList<DocumentReminder>()
        for (r0 in found) {
            var r = r0
            val old = all.firstOrNull { it.id == r.id }
            if (old != null) {
                r = r.copy(enabled = old.enabled, notifyDaysBefore = old.notifyDaysBefore)
                if (old.source == ReminderSource.Manual) continue   // дату, исправленную вручную, не перетираем
            }
            all = all.filter { it.id != r.id } + r
            result += r
        }
        runCatching { store.save(all) }
        scheduleLocked(all)
        result.sortedBy { it.expiresOn }
    }

    suspend fun schedule() = mutex.withLock { scheduleLocked(loadLocked()) }

    fun authState(): ReminderAuth = notifier.authState()
}
