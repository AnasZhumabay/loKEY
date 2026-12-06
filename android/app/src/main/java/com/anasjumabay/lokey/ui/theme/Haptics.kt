package com.anasjumabay.lokey.ui.theme

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.staticCompositionLocalOf

interface LkHaptics {
    fun soft()
    fun rigid()
    fun heavy()
    fun success()
    fun warning()
    fun error()
    /** Блокировка кейса: двойной rigid с паузой 120 мс. */
    fun lock()
}

object NoHaptics : LkHaptics {
    override fun soft() {}; override fun rigid() {}; override fun heavy() {}
    override fun success() {}; override fun warning() {}; override fun error() {}; override fun lock() {}
}

val LocalHaptics = staticCompositionLocalOf<LkHaptics> { NoHaptics }

class AndroidHaptics(private val view: View, @Volatile var enabled: Boolean = true) : LkHaptics {
    private fun fire(c: Int) { if (enabled) view.performHapticFeedback(c) }
    private val api30 get() = Build.VERSION.SDK_INT >= 30

    override fun soft() = fire(if (Build.VERSION.SDK_INT >= 27) HapticFeedbackConstants.CLOCK_TICK else HapticFeedbackConstants.VIRTUAL_KEY)
    override fun rigid() = fire(HapticFeedbackConstants.KEYBOARD_TAP)
    override fun heavy() = fire(HapticFeedbackConstants.LONG_PRESS)
    override fun success() = fire(if (api30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP)
    override fun warning() {
        fire(HapticFeedbackConstants.KEYBOARD_TAP)
        if (enabled) view.postDelayed({ fire(HapticFeedbackConstants.KEYBOARD_TAP) }, 90)
    }
    override fun error() = fire(if (api30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
    override fun lock() {
        rigid()
        if (enabled) view.postDelayed({ rigid() }, 120)
    }
}
