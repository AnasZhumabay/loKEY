package com.anasjumabay.lokey

import kotlinx.coroutines.launch
import android.graphics.Color as AColor
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.anasjumabay.lokey.app.AppAppearance
import com.anasjumabay.lokey.app.ServiceLocator
import com.anasjumabay.lokey.ui.components.DelightLab
import com.anasjumabay.lokey.ui.nav.Deps
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalDemoLogin
import com.anasjumabay.lokey.ui.nav.LocalRepository
import com.anasjumabay.lokey.ui.nav.Root
import com.anasjumabay.lokey.ui.theme.Appearance
import com.anasjumabay.lokey.ui.theme.LoKeyTheme

/** FragmentActivity: BiometricPrompt требует именно её. */
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Как защита от записи экрана на iOS: содержимое не попадает в скриншоты и «недавние».
        // Исключение только для отладки скриншотами: DEBUG-сборка + extra "allowScreenshots" (как отладочные аргументы iOS).
        val allowShots = BuildConfig.DEBUG && intent?.getBooleanExtra("allowScreenshots", false) == true
        if (!allowShots) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        Deps.init(applicationContext)
        Deps.attachActivity(this)
        val store = Deps.store
        val repo = Deps.repository
        ServiceLocator.readLaunchIntent(intent)
        val demo = ServiceLocator.demoLogin
        val delightLab = BuildConfig.DEBUG && intent?.getBooleanExtra("delightLab", false) == true

        lifecycle.addObserver(LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_STOP -> store.onBackground()
                Lifecycle.Event.ON_START -> store.onForeground()
                else -> Unit
            }
        })

        setContent {
            val appearance by store.appearance.collectAsState()
            val ap = when (appearance) {
                AppAppearance.System -> Appearance.System
                AppAppearance.Light -> Appearance.Light
                AppAppearance.Dark -> Appearance.Dark
            }
            val dark = when (ap) {
                Appearance.System -> isSystemInDarkTheme()
                Appearance.Light -> false
                Appearance.Dark -> true
            }
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(AColor.TRANSPARENT) else SystemBarStyle.light(AColor.TRANSPARENT, AColor.TRANSPARENT),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(AColor.TRANSPARENT) else SystemBarStyle.light(AColor.TRANSPARENT, AColor.TRANSPARENT),
                )
                onDispose {}
            }
            val reduceApp by store.reduceMotionInApp.collectAsState()
            val hapticsOn by store.hapticsEnabled.collectAsState()
            val textSize by store.textSize.collectAsState()
            val shake by store.shakeToLock.collectAsState()
            val signedIn = store.phase.collectAsState().value == com.anasjumabay.lokey.app.Phase.SignedIn
            // Встряхивание закрывает все кейсы (как iOS shakeToLock)
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            DisposableEffect(shake, signedIn) {
                val det = if (shake && signedIn) com.anasjumabay.lokey.app.ShakeDetector(this@MainActivity) {
                    if (store.unlockedCases.isNotEmpty()) scope.launch { store.lockAll(); store.showToast("Все кейсы закрыты") }
                }.also { it.start() } else null
                onDispose { det?.stop() }
            }
            // Размер текста внутри приложения поверх системного масштаба
            val baseDensity = androidx.compose.ui.platform.LocalDensity.current
            val density = textSize.scale?.let { androidx.compose.ui.unit.Density(baseDensity.density, it) } ?: baseDensity
            LoKeyTheme(appearance = ap, reduceMotion = reduceApp, haptics = hapticsOn) {
                CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides density,
                    LocalAppStore provides store,
                    LocalRepository provides repo,
                    LocalDemoLogin provides demo,
                ) { if (delightLab) DelightLab() else Root() }
            }
        }
    }
}
