package com.anasjumabay.lokey

import android.app.Application
import com.anasjumabay.lokey.app.ServiceLocator
import com.anasjumabay.lokey.core.reminders.AlarmReminderNotifier
import com.anasjumabay.lokey.core.reminders.RemindersModule

class LoKeyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ServiceLocator.init(this)
        AlarmReminderNotifier.ensureChannel(this)
        RemindersModule.start()
    }
}
