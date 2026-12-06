package com.anasjumabay.lokey.ui.screens.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.app.AppAppearance
import com.anasjumabay.lokey.ui.components.LkTopBar
import com.anasjumabay.lokey.ui.components.ThemeRevealController
import com.anasjumabay.lokey.ui.components.LocalThemeReveal
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.theme.LkColors
import com.anasjumabay.lokey.ui.theme.LkDarkColors
import com.anasjumabay.lokey.ui.theme.LkLightColors
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont

/** «Оформление» (iOS AppearanceView): три живых превью, выбор одним касанием, круговая смена темы из точки касания. */
@Composable
fun AppearanceScreen() {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val router = LocalRouter.current
    val haptics = LocalHaptics.current
    val reveal = LocalThemeReveal.current
    val appearance by store.appearance.collectAsState()

    Column(Modifier.lkScreen().statusBarsPadding()) {
        LkTopBar(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp), title = "Оформление", onBack = { router.pop() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 32.dp)) {
            Text("ТЕМА", Modifier.padding(horizontal = 4.dp, vertical = 8.dp), style = lkFont(12, FontWeight.ExtraBold), color = c.muted)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(AppAppearance.Light, AppAppearance.Dark, AppAppearance.System).forEach { a ->
                    Option(a, appearance == a, Modifier.weight(1f)) { center ->
                        if (appearance != a) {
                            haptics.soft()
                            reveal.run(center) { store.setAppearance(a) }
                        }
                    }
                }
            }
            Text(
                if (appearance == AppAppearance.System) "Тема меняется вместе с системой: например, вечером, если включён автоматический режим."
                else "Выбранная тема работает всегда, независимо от настроек системы.",
                Modifier.padding(horizontal = 8.dp, vertical = 14.dp), style = lkFont(13, FontWeight.Medium), color = c.muted,
            )
        }
    }
}

@Composable
private fun Option(a: AppAppearance, on: Boolean, modifier: Modifier, onPick: (Offset) -> Unit) {
    val c = LocalLk.current
    var center by remember { mutableStateOf(Offset.Zero) }
    val sc by animateFloatAsState(if (on) 1f else 0.96f, tween(200), label = "sc")
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.clickable(remember { MutableInteractionSource() }, null) { onPick(center) },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().height(170.dp).scale(sc)
                .onGloballyPositioned { center = it.boundsInRoot().center }
                .clip(shape)
                .border(if (on) 2.5.dp else 1.dp, if (on) c.accent else c.border, shape),
        ) {
            when (a) {
                AppAppearance.Light -> MiniScreen(LkLightColors)
                AppAppearance.Dark -> MiniScreen(LkDarkColors)
                AppAppearance.System -> {
                    MiniScreen(LkLightColors)
                    Box(Modifier.fillMaxSize().drawWithContent {
                        val p = Path().apply {
                            moveTo(size.width, size.height * 0.25f); lineTo(size.width, size.height)
                            lineTo(0f, size.height); lineTo(0f, size.height * 0.75f); close()
                        }
                        clipPath(p) { this@drawWithContent.drawContent() }
                    }) { MiniScreen(LkDarkColors) }
                }
            }
        }
        Text(a.title, style = lkFont(14, if (on) FontWeight.Bold else FontWeight.SemiBold), color = if (on) c.text else c.text2, maxLines = 1, textAlign = TextAlign.Center)
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(if (on) c.accent else Color.Transparent)
                .border(1.5.dp, if (on) c.accent else c.muted.copy(alpha = 0.6f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (on) Icon(Icons.Rounded.Check, null, Modifier.size(13.dp), tint = Color.White) }
    }
}

/** Упрощённая главная: карточка защиты, четыре плитки кейсов, нижняя панель. Рисуется токенами заданной темы. */
@Composable
private fun MiniScreen(k: LkColors) {
    Column(Modifier.fillMaxSize().background(k.bg).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(26.dp, 5.dp).clip(CircleShape).background(k.text))
            Box(Modifier.weight(1f))
            Box(Modifier.size(10.dp).clip(CircleShape).background(k.card).border(0.5.dp, k.border, CircleShape))
        }
        Box(Modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(7.dp)).background(k.accent).padding(6.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(Modifier.size(18.dp, 6.dp).clip(CircleShape).background(k.bg.copy(alpha = 0.9f)))
                Box(Modifier.size(30.dp, 3.dp).clip(CircleShape).background(k.bg.copy(alpha = 0.55f)))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { Tile(k, k.accent, Modifier.weight(1f)); Tile(k, k.purple, Modifier.weight(1f)) }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { Tile(k, k.warn, Modifier.weight(1f)); Tile(k, k.blue, Modifier.weight(1f)) }
        Box(Modifier.weight(1f))
        Box(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(k.card2), contentAlignment = Alignment.Center) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(k.accent))
        }
    }
}

@Composable
private fun Tile(k: LkColors, tint: Color, modifier: Modifier) {
    val s = RoundedCornerShape(5.dp)
    Box(modifier.height(26.dp).clip(s).background(k.card).border(0.5.dp, k.border, s).padding(4.dp)) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.5.dp)).background(tint.copy(alpha = 0.85f)))
    }
}
