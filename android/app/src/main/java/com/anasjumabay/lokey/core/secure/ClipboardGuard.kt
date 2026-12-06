package com.anasjumabay.lokey.core.secure

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import com.anasjumabay.lokey.app.ServiceLocator
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Копирование секрета: пометка «чувствительно» (API 33+) и безусловная очистка буфера через 60 с (переживает экран). */
object ClipboardGuard {
    private const val CLEAR_AFTER_MS = 60_000L
    private var job: Job? = null

    @Synchronized
    fun copySensitive(context: Context, label: String, text: String) {
        val cm = context.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText(label, text)
        if (Build.VERSION.SDK_INT >= 33) {
            clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        }
        cm.setPrimaryClip(clip)
        job?.cancel()
        job = ServiceLocator.scope.launch {
            delay(CLEAR_AFTER_MS)
            // В фоне на Android 10+ primaryClip читать нельзя, поэтому чистим безусловно.
            runCatching { cm.clearPrimaryClip() }
        }
    }
}
