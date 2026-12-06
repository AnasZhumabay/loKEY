package com.anasjumabay.lokey.ui.nav

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.fragment.app.FragmentActivity
import com.anasjumabay.lokey.app.AppStore
import com.anasjumabay.lokey.app.Haptics
import com.anasjumabay.lokey.app.ServiceLocator
import com.anasjumabay.lokey.domain.VaultRepository
import com.anasjumabay.lokey.ui.theme.LkHaptics

/**
 * Единственная точка, где UI знает про ServiceLocator (пишется параллельно).
 * Если API ServiceLocator изменится — править только здесь.
 */
object Deps {
    fun init(context: Context) = ServiceLocator.init(context)
    val store: AppStore get() = ServiceLocator.store
    val repository: VaultRepository get() = ServiceLocator.repository
    fun attachActivity(activity: FragmentActivity) = ServiceLocator.activityProvider.attach(activity)

    /** Подключает вибро из темы к AppStore/репозиторию (замена NoHaptics). */
    fun bindHaptics(h: LkHaptics) {
        ServiceLocator.haptics = object : Haptics {
            override fun soft() = h.soft()
            override fun rigid() = h.rigid()
            override fun success() = h.success()
            override fun warning() = h.warning()
            override fun error() = h.error()
            override fun lock() = h.lock()
        }
    }
}

/** Intent extra "demoLogin": экран входа сам входит демо-учёткой. */
val LocalDemoLogin = staticCompositionLocalOf { false }
