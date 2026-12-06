package com.anasjumabay.lokey.ui.nav

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.anasjumabay.lokey.ui.components.LaunchSplash
import com.anasjumabay.lokey.ui.components.ThemeRevealHost
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.anasjumabay.lokey.app.Phase
import com.anasjumabay.lokey.ui.components.GlowBackground
import com.anasjumabay.lokey.ui.components.LkToastHost
import com.anasjumabay.lokey.ui.screens.auth.AuthScreen
import com.anasjumabay.lokey.ui.theme.LocalHaptics

/** Корень: переключатель фаз + тосты поверх всего. */
@Composable
fun Root() {
    val store = LocalAppStore.current
    val phase by store.phase.collectAsState()
    val toast by store.toast.collectAsState()
    val haptics = LocalHaptics.current

    LaunchedEffect(haptics) { Deps.bindHaptics(haptics) }
    // bootstrap + демо-вход (только моки, extra "demoLogin") — в одном месте, в ServiceLocator
    LaunchedEffect(Unit) { com.anasjumabay.lokey.app.ServiceLocator.bootstrapApp() }

    var splashDone by remember { mutableStateOf(false) }
    ThemeRevealHost(Modifier.fillMaxSize()) {
    Box(Modifier.fillMaxSize()) {
        Crossfade(phase, Modifier.fillMaxSize(), label = "phase") { p ->
            when (p) {
                Phase.Launching -> Box(Modifier.fillMaxSize()) { GlowBackground() }
                // Онбординг — позже; пока показываем вход.
                Phase.Onboarding, Phase.SignedOut -> AuthScreen()
                Phase.SignedIn -> MainShell()
            }
        }
        LkToastHost(toast?.text, toast?.isError ?: false, Modifier.align(Alignment.TopCenter))
        if (!splashDone) LaunchSplash(ready = phase != Phase.Launching, onFinish = { splashDone = true })
    }
    }
}
