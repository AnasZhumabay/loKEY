package com.anasjumabay.lokey.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.ui.theme.LkMotion
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkFont

/** Переключатель: в кружке замок, при включении «защёлкивается». */
@Composable
fun LkLockToggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = LocalLk.current
    val haptics = LocalHaptics.current
    val reduce = LocalReduceMotion.current
    val x by animateDpAsState(if (checked) 20.dp else 0.dp, if (reduce) tween(0) else LkMotion.bouncy(0.32f, 0.68f), label = "knob")
    val track by animateColorAsState(if (checked) c.accent else c.ink.copy(alpha = 0.16f), tween(200), label = "track")
    Box(
        modifier
            .widthIn(min = 52.dp).heightIn(min = 44.dp)
            .semantics { stateDescription = if (checked) "Вкл" else "Выкл" }
            .clickable(remember { MutableInteractionSource() }, null, enabled = enabled, role = Role.Switch) {
                if (checked) haptics.lock() else haptics.rigid()
                onCheckedChange(!checked)
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(52.dp, 32.dp).clip(CircleShape).background(track)) {
            Box(
                Modifier.offset(x + 2.dp, 2.dp).size(28.dp)
                    .shadow(2.dp, CircleShape).background(Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Crossfade(checked, animationSpec = tween(180), label = "lock") { on ->
                    Icon(if (on) Icons.Rounded.Lock else Icons.Rounded.LockOpen, null, Modifier.size(14.dp), tint = if (on) c.accent else c.muted)
                }
            }
        }
    }
}

enum class LkTabBump { Jump, Spin216, Spin90, Squash, Pop }

class LkTab(
    val title: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon,
    val bump: LkTabBump = LkTabBump.Pop,
)

/**
 * Плавающая панель вкладок: капсула 68dp, посередине круглая «+». Кнопка «+» вставляется
 * посередине списка вкладок (при 4 вкладках — после второй).
 */
@Composable
fun FloatingTabBar(
    tabs: List<LkTab>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier,
    plusDescription: String = "Новый кейс",
) {
    // подписи вкладок не растут выше 1.0: на «Очень крупном» тексте иначе обрезаются (как minimumScaleFactor на iOS)
    val d = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, minOf(d.fontScale, 1f))) {
        FloatingTabBarContent(tabs, selected, onSelect, onPlus, modifier, plusDescription)
    }
}

@Composable
private fun FloatingTabBarContent(
    tabs: List<LkTab>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier,
    plusDescription: String,
) {
    val c = LocalLk.current
    val mid = tabs.size / 2
    Row(
        modifier
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            .fillMaxWidth()
            .height(68.dp)
            .shadow(10.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.4f), spotColor = Color.Black.copy(alpha = 0.4f))
            .clip(CircleShape)
            .background(c.card)
            .background(c.card2.copy(alpha = 0.6f))
            .border(1.dp, c.border, CircleShape)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { i, t ->
            if (i == mid) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(52.dp).lkPress(onPlus, scale = 0.88f).clip(CircleShape).background(c.accent)
                            .semantics { contentDescription = plusDescription },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.Add, null, Modifier.size(26.dp), tint = c.bg) }
                }
            }
            TabItem(t, i == selected) { onSelect(i) }
        }
    }
}

@Composable
private fun RowScope.TabItem(tab: LkTab, on: Boolean, onClick: () -> Unit) {
    val c = LocalLk.current
    val reduce = LocalReduceMotion.current
    var trigger by remember { mutableIntStateOf(0) }
    val dens = density()
    val rot = remember { Animatable(0f) }
    val sx = remember { Animatable(1f) }
    val sy = remember { Animatable(1f) }
    val dy = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger == 0 || reduce) return@LaunchedEffect
        val spin = when (tab.bump) { LkTabBump.Spin216 -> 216f; LkTabBump.Spin90 -> 90f; else -> 0f }
        val jump = if (tab.bump == LkTabBump.Jump) -7f else 0f
        val squash = if (tab.bump == LkTabBump.Squash) 1.35f else 1f
        rot.snapTo(0f); sx.snapTo(1f); sy.snapTo(1f); dy.snapTo(0f)
        kotlinx.coroutines.coroutineScope {
            launch { rot.animateTo(spin, tween(350)); if (tab.bump != LkTabBump.Spin216) rot.animateTo(0f, LkMotion.spring()) else rot.snapTo(0f) }
            launch { dy.animateTo(jump * dens, tween(160)); dy.animateTo(0f, LkMotion.bouncy(0.35f, 0.5f)) }
            launch { sx.animateTo(squash * 0.85f, tween(100)); sx.animateTo(squash * 1.12f, tween(200)); sx.animateTo(1f, LkMotion.bouncy(0.35f, 0.5f)) }
            launch { sy.animateTo(0.85f, tween(100)); sy.animateTo(1.12f, tween(200)); sy.animateTo(1f, LkMotion.bouncy(0.35f, 0.5f)) }
        }
    }
    val pill by animateColorAsState(if (on) c.accent.copy(alpha = 0.12f) else Color.Transparent, tween(250), label = "pill")
    val fg by animateColorAsState(if (on) c.accent else c.muted, tween(200), label = "fg")
    val baseScale by androidx.compose.animation.core.animateFloatAsState(if (on) 1.12f else 1f, LkMotion.snappy(), label = "bs")
    Box(
        Modifier.weight(1f).heightIn(min = 52.dp)
            .lkPress(onClick, scale = 0.9f, role = Role.Tab)
            .semantics { selected = on }
            .padding(vertical = 4.dp)
            .clip(CircleShape).background(pill),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(
                if (on) tab.selectedIcon else tab.icon, null,
                Modifier.size(22.dp).graphicsLayer {
                    rotationZ = rot.value; translationY = dy.value
                    scaleX = baseScale * sx.value; scaleY = baseScale * sy.value
                },
                tint = fg,
            )
            Text(tab.title, style = lkFont(10, if (on) FontWeight.Bold else FontWeight.SemiBold), color = fg, maxLines = 1)
        }
    }
    // триггер бампа при нажатии
    LaunchedEffect(on) { if (on) trigger++ }
}

@Composable
private fun density(): Float = androidx.compose.ui.platform.LocalDensity.current.density
