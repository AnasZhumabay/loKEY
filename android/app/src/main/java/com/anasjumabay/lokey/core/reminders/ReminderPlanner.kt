package com.anasjumabay.lokey.core.reminders

import java.time.LocalDateTime
import java.time.LocalTime

data class PlannedNotification(val identifier: String, val fireAt: LocalDateTime)

/** Чистый планировщик уведомлений (iOS ReminderPlanner). */
object ReminderPlanner {
    const val ID_PREFIX = "lokey.reminder."
    const val HOUR = 9
    /** Верхняя граница ожидающих будильников. */
    const val MAX_PENDING = 60
    /** В тексте уведомления нет ни названий документов, ни личных данных. */
    const val TITLE = "loKEY"
    const val BODY = "Срок документа истекает, откройте loKEY"

    fun identifier(reminderID: String, days: Int) = "$ID_PREFIX$reminderID.$days"

    fun plan(reminders: List<DocumentReminder>, now: LocalDateTime): List<PlannedNotification> {
        val out = ArrayList<PlannedNotification>()
        for (r in reminders) {
            if (!r.enabled) continue
            for (n in r.notifyDaysBefore.toSortedSet()) {
                if (n < 0) continue
                val fire = r.expiresOn.minusDays(n.toLong()).atTime(LocalTime.of(HOUR, 0))
                if (fire.isAfter(now)) out += PlannedNotification(identifier(r.id, n), fire)
            }
        }
        return out.sortedBy { it.fireAt }.take(MAX_PENDING)
    }
}
