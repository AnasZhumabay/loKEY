package com.anasjumabay.lokey.core.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.anasjumabay.lokey.MainActivity
import com.anasjumabay.lokey.app.ServiceLocator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * Локальные уведомления на AlarmManager (неточные будильники setAndAllowWhileIdle, без особого разрешения).
 * Идентификаторы будильников хранятся в обычных SharedPreferences: в них только "lokey.reminder.<id>.<дни>", без имён.
 */
class AlarmReminderNotifier(context: Context, private val zone: () -> ZoneId = { ZoneId.systemDefault() }) : ReminderNotifier {
    private val ctx = context.applicationContext
    private val alarms get() = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val prefs = ctx.getSharedPreferences("lokey_reminder_alarms", Context.MODE_PRIVATE)

    override fun authState(): ReminderAuth {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return if (permissionAsked) ReminderAuth.Denied else ReminderAuth.NotDetermined
        return if (NotificationManagerCompat.from(ctx).areNotificationsEnabled()) ReminderAuth.Granted else ReminderAuth.Denied
    }

    /** Системный диалог уже показывали (иначе «отказ» нельзя отличить от «ещё не спрашивали»). */
    var permissionAsked: Boolean
        get() = prefs.getBoolean(KEY_ASKED, false)
        set(v) { prefs.edit().putBoolean(KEY_ASKED, v).apply() }

    private fun pendingIntent(id: String, create: Boolean): PendingIntent? {
        val intent = Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_FIRE).setData(Uri.parse("lokey-reminder://$id"))
        val flags = PendingIntent.FLAG_IMMUTABLE or (if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE)
        return PendingIntent.getBroadcast(ctx, 0, intent, flags)
    }

    override fun cancelAll() {
        for (id in prefs.getStringSet(KEY_IDS, emptySet()).orEmpty()) pendingIntent(id, create = false)?.let { alarms.cancel(it); it.cancel() }
        prefs.edit().remove(KEY_IDS).apply()
    }

    override fun replaceAll(plans: List<PlannedNotification>) {
        cancelAll()
        val ids = HashSet<String>()
        for (p in plans) {
            val at = p.fireAt.atZone(zone()).toInstant().toEpochMilli()
            val pi = pendingIntent(p.identifier, create = true) ?: continue
            try { alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi); ids += p.identifier } catch (_: SecurityException) { }
        }
        prefs.edit().putStringSet(KEY_IDS, ids).apply()
    }

    companion object {
        const val ACTION_FIRE = "com.anasjumabay.lokey.REMINDER_FIRE"
        const val CHANNEL_ID = "lokey_reminders"
        private const val KEY_IDS = "ids"
        private const val KEY_ASKED = "asked"

        fun ensureChannel(ctx: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Сроки документов", NotificationManager.IMPORTANCE_DEFAULT)
                        .apply { description = "Напоминания о сроках действия документов" },
                )
            }
        }
    }
}

/** Показывает уведомление. Текст общий, без названий документов. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AlarmReminderNotifier.ACTION_FIRE) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        AlarmReminderNotifier.ensureChannel(context)
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, AlarmReminderNotifier.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle(ReminderPlanner.TITLE)
            .setContentText(ReminderPlanner.BODY)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        val id = (intent.data?.toString() ?: "reminder").hashCode()
        runCatching { NotificationManagerCompat.from(context).notify(id, n) }
    }
}

/** После перезагрузки будильники пропадают: ставим заново. */
class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        ServiceLocator.init(context)
        CoroutineScope(Dispatchers.IO).launch {
            try { RemindersModule.service.schedule() } catch (_: Exception) { } finally { pending.finish() }
        }
    }
}
