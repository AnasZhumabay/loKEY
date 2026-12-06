package com.anasjumabay.lokey.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.ui.theme.LkMotion
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LkDarkColors
import com.anasjumabay.lokey.ui.theme.LkLightColors
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkFont
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---------- 7. Разблокировка: кольцо кодового замка + лучи ----------

enum class ScanPhase { Idle, Scanning, Success }

/**
 * Успех разблокировки (порт ScanTile, ветка ok): пунктирное кольцо проворачивается на 270°
 * с тремя rigid-щелчками, затем lock.open, 8 лучей, кольцо-пульс и success-haptic.
 * Композируйте его только в момент успеха — анимация стартует при входе в композицию.
 */
@Composable
fun UnlockDial(modifier: Modifier = Modifier) {
    val c = LocalLk.current
    val reduce = LocalReduceMotion.current
    val haptics = LocalHaptics.current
    val dial = remember { Animatable(0f) }
    val pulse = remember { Animatable(0f) }
    val rays = remember { Animatable(0f) }
    val iconScale = remember { Animatable(1f) }
    var opened by remember { mutableStateOf(reduce) }
    LaunchedEffect(Unit) {
        if (reduce) { haptics.success(); return@LaunchedEffect }
        launch { dial.animateTo(270f, tween(500, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f))) }
        for (k in 0 until 3) launch { delay(100L + k * 140L); haptics.rigid() }
        delay(520)
        opened = true
        launch { iconScale.snapTo(0.6f); iconScale.animateTo(1f, LkMotion.bouncy(0.35f, 0.5f)) }
        launch { pulse.animateTo(1f, tween(800, easing = LkMotion.EaseOut)) }
        launch { rays.animateTo(1f, tween(500, easing = LkMotion.EaseOut)) }
        haptics.success()
    }
    Box(modifier.size(128.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val ctr = center
            if (!opened) {
                rotate(dial.value, ctr) {
                    drawCircle(
                        c.accent.copy(alpha = 0.7f), 52.dp.toPx(), ctr,
                        style = Stroke(4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 7.dp.toPx()))),
                    )
                }
            }
            if (opened && !reduce) {
                val r = (44f + 34f * rays.value).dp.toPx()
                val a = 1f - rays.value
                for (i in 0 until 8) rotate(i * 45f, ctr) {
                    drawRoundRect(
                        c.accent.copy(alpha = a), Offset(ctr.x - 1.5.dp.toPx(), ctr.y - r - 7.dp.toPx()),
                        Size(3.dp.toPx(), 14.dp.toPx()), CornerRadius(1.5.dp.toPx()),
                    )
                }
            }
            val ps = 0.9f + 0.4f * pulse.value
            val pa = if (reduce) 0f else 0.6f * (1f - pulse.value)
            if (pa > 0f) drawCircle(c.accent.copy(alpha = pa), 45.dp.toPx() * ps, ctr, style = Stroke(2.dp.toPx()))
        }
        Icon(
            if (opened) Icons.Rounded.LockOpen else Icons.Rounded.Lock, null, tint = c.accent,
            modifier = Modifier.size(50.dp).graphicsLayer { scaleX = iconScale.value; scaleY = iconScale.value },
        )
    }
}

/** Плитка 128x128 целиком: ожидание (иконка) -> сканирование (Face ID) -> успех (UnlockDial). */
@Composable
fun UnlockSuccessTile(phase: ScanPhase, modifier: Modifier = Modifier, idleIcon: ImageVector = Icons.Rounded.Key) {
    val c = LocalLk.current
    val reduce = LocalReduceMotion.current
    val ok = phase == ScanPhase.Success
    val scanning = phase == ScanPhase.Scanning
    val shape = RoundedCornerShape(28.dp)
    val border = if (ok) c.accent else if (scanning) c.accent.copy(alpha = 0.5f) else c.ink.copy(alpha = 0.08f)
    Box(
        modifier.size(128.dp).background(c.card, shape).border(if (ok) 2.dp else 1.dp, border, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (ok) UnlockDial() else {
            Icon(
                if (scanning) Icons.Rounded.Face else idleIcon, null,
                tint = if (scanning) c.accent else c.text2, modifier = Modifier.size(46.dp),
            )
            if (scanning) {
                ScanDots(modifier = Modifier.size(96.dp))
                Canvas(Modifier.size(92.dp)) {
                    val l = 20.dp.toPx(); val sw = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                    val w = size.width; val h = size.height
                    fun corner(x: Float, y: Float, dx: Float, dy: Float) {
                        val p = androidx.compose.ui.graphics.Path().apply { moveTo(x, y + dy * l); lineTo(x, y); lineTo(x + dx * l, y) }
                        drawPath(p, c.accent, style = sw)
                    }
                    corner(0f, 0f, 1f, 1f); corner(w, 0f, -1f, 1f); corner(0f, h, 1f, -1f); corner(w, h, -1f, -1f)
                }
                val sweep = if (reduce) 0f else rememberInfiniteTransition(label = "sweep").animateFloat(
                    -38f, 38f, infiniteRepeatable(tween(900, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)), RepeatMode.Reverse), label = "s",
                ).value
                Box(
                    Modifier.offset(y = sweep.dp).width(80.dp).height(2.dp)
                        .shadow(6.dp, CircleShape, ambientColor = c.accent, spotColor = c.accent).background(c.accent)
                )
            }
        }
    }
}

// ---------- 8. Ключ при «потянуть вниз» ----------

/**
 * Индикатор для PullToRefreshBox: ключ поворачивается за пальцем (-90..90°), при пороге щелчок (rigid)
 * и «взведение», при обновлении крутится.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoxScope.PullKeyIndicator(state: PullToRefreshState, isRefreshing: Boolean, modifier: Modifier = Modifier) {
    val c = LocalLk.current
    val reduce = LocalReduceMotion.current
    val haptics = LocalHaptics.current
    val f = state.distanceFraction
    val armed = f >= 1f
    LaunchedEffect(armed) { if (armed && !isRefreshing) haptics.rigid() }
    val spin by if (isRefreshing && !reduce) rememberInfiniteTransition(label = "pk").animateFloat(
        0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "spin",
    ) else remember { mutableStateOf(0f) }
    val pop by animateFloatAsState(if (armed) 1.1f else 1f, LkMotion.bouncy(0.3f, 0.5f), label = "pop")
    val show = isRefreshing || f > 0f
    if (!show) return
    Box(
        modifier.align(Alignment.TopCenter)
            .graphicsLayer {
                val top = if (isRefreshing) 12.dp.toPx() else (-44.dp.toPx() + 56.dp.toPx() * f.coerceIn(0f, 1.3f))
                translationY = top
                alpha = if (isRefreshing) 1f else (f * 2.5f).coerceIn(0f, 1f)
                scaleX = pop; scaleY = pop
            }
            .size(44.dp).background(c.card, CircleShape)
            .border(2.dp, c.accent.copy(alpha = if (armed) 0.8f else 0.25f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (armed || isRefreshing) Icons.Rounded.Key else Icons.Outlined.Key, null, tint = c.accent,
            modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = f.coerceIn(0f, 1f) * 180f - 90f + spin },
        )
    }
}

/** Готовый PullToRefreshBox с ключом вместо стандартного индикатора. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PullKeyRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    state: PullToRefreshState = rememberPullToRefreshState(),
    content: @Composable BoxScope.() -> Unit,
) {
    PullToRefreshBox(
        isRefreshing = isRefreshing, onRefresh = onRefresh, modifier = modifier, state = state,
        indicator = { PullKeyIndicator(state, isRefreshing) },
        content = content,
    )
}

// ---------- 14. Ключ в онбординге ----------

/** Ключ едет по дорожке вместе со страницами, на последней входит в скважину-замок. */
@Composable
fun TravelKey(index: Int, count: Int, modifier: Modifier = Modifier) {
    val c = LocalLk.current
    val reduce = LocalReduceMotion.current
    val p = index.toFloat() / maxOf(count - 1, 1)
    val last = index >= count - 1
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth().height(24.dp)) {
        val total = maxWidth
        val w = total - 44.dp
        val spec = if (reduce) tween<Float>(0) else LkMotion.bouncy<Float>(0.6f, 0.65f)
        val prog by animateFloatAsState(p, spec, label = "p")
        val rot by animateFloatAsState(if (last) 90f else -45f + index * 6f, spec, label = "r")
        val x by animateDpAsState(if (last) total - 44.dp else 22.dp + w * p - 11.dp, if (reduce) tween(0) else LkMotion.bouncy(0.6f, 0.65f), label = "x")
        val bump by animateFloatAsState(if (last) 1.25f else 1f, if (reduce) tween(0) else LkMotion.bouncy(0.4f, 0.4f), label = "b")
        Box(Modifier.align(Alignment.CenterStart).padding(horizontal = 22.dp).fillMaxWidth().height(3.dp).background(c.ink.copy(alpha = 0.08f), CircleShape))
        Box(Modifier.align(Alignment.CenterStart).padding(start = 22.dp).width(w * prog.coerceIn(0f, 1f)).height(3.dp).background(c.accent.copy(alpha = 0.6f), CircleShape))
        Icon(
            Icons.Rounded.Lock, null, tint = if (last) c.accent else c.muted,
            modifier = Modifier.align(Alignment.CenterStart).offset(x = total - 22.dp).size(22.dp).graphicsLayer { scaleX = bump; scaleY = bump },
        )
        Icon(
            Icons.Rounded.Key, null, tint = c.accent,
            modifier = Modifier.align(Alignment.CenterStart).offset(x = x).size(22.dp).graphicsLayer { rotationZ = rot },
        )
    }
}

// ---------- 15. «Двойное дно» ----------

/** Две створки сейфа расходятся, за ними второе хранилище. */
@Composable
fun DoubleBottomHero(modifier: Modifier = Modifier) {
    val c = LocalLk.current
    val reduce = LocalReduceMotion.current
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!reduce) delay(400); open = true }
    val o by animateFloatAsState(if (open) 1f else 0f, if (reduce) tween(0) else LkMotion.bouncy(0.9f, 0.7f), label = "open")
    @Composable
    fun Door(leading: Boolean) {
        Box(
            Modifier.size(78.dp, 116.dp)
                .graphicsLayer {
                    cameraDistance = 12f * density
                    transformOrigin = TransformOrigin(if (leading) 0f else 1f, 0.5f)
                    rotationY = (if (leading) 55f else -55f) * o
                }
                .background(c.card2, RoundedCornerShape(16.dp)).border(1.dp, c.border, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.offset(x = if (leading) 24.dp else (-24).dp).size(22.dp).border(3.dp, c.muted, CircleShape))
        }
    }
    Box(modifier.height(130.dp).wrapContentSize(unbounded = true), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(150.dp, 110.dp).background(c.danger.copy(alpha = 0.14f), RoundedCornerShape(22.dp)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.VisibilityOff, null, tint = c.danger, modifier = Modifier.size(32.dp)) }
        Row(horizontalArrangement = Arrangement.spacedBy((120 * o).dp)) { Door(true); Door(false) }
    }
}

// ---------- DelightLab ----------

/** Отладочная витрина всех анимаций (как iOS DelightLabView): цикл ~8 с. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DelightLab(modifier: Modifier = Modifier) {
    var dark by remember { mutableStateOf(true) }
    var splash by remember { mutableStateOf(false) }
    var wave by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf(ScanPhase.Idle) }
    var hot by remember { mutableStateOf(false) }
    var crumple by remember { mutableStateOf(false) }
    var keyChars by remember { mutableIntStateOf(0) }
    var react by remember { mutableIntStateOf(0) }
    var page by remember { mutableIntStateOf(0) }
    var err by remember { mutableIntStateOf(0) }
    var fresh by remember { mutableIntStateOf(0) }
    var dustOn by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            keyChars = 0; fresh++; dustOn = true
            delay(800); wave++; phase = ScanPhase.Scanning
            repeat(8) { delay(180); keyChars += 4 }
            page = (page + 1) % 7; err++
            delay(800); phase = ScanPhase.Success; hot = true; crumple = true; react++; dustOn = false
            delay(1000); refreshing = true
            delay(2000); refreshing = false
            phase = ScanPhase.Idle; hot = false; crumple = false
        }
    }
    CompositionLocalProvider(LocalLk provides if (dark) LkDarkColors else LkLightColors) {
        ThemeRevealHost(modifier.fillMaxSize()) {
            val c = LocalLk.current
            var btnPos by remember { mutableStateOf(Offset.Zero) }
            val reveal = LocalThemeReveal.current
            Box(Modifier.lkScreen()) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    TravelKey(page, 7)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (i in 0 until 2) Box(Modifier.weight(1f).height(80.dp).background(c.card, RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
                            Text("Кейс ${i + 1}", style = lkFont(16, FontWeight.Bold), color = c.text)
                            LockWaveStamp(wave, i * 80)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(110.dp).background(c.card, RoundedCornerShape(28.dp)), contentAlignment = Alignment.Center) { ScanDots(modifier = Modifier.size(90.dp)) }
                        UnlockSuccessTile(phase)
                    }
                    KeyGroupsMeter(keyChars)
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        DoubleBottomHero(Modifier.width(160.dp))
                        Box(Modifier.size(52.dp).background(c.accent.copy(alpha = 0.2f), RoundedCornerShape(15.dp))) { if (hot) EncryptFlash() }
                        Box(Modifier.size(50.dp, 40.dp).lkCrumple(crumple).background(c.warn, RoundedCornerShape(20.dp)))
                    }
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.runtime.key(fresh) {
                            CipherReveal("Привет! Это секрет", true, Modifier.background(c.accent.copy(alpha = 0.25f), RoundedCornerShape(18.dp)).padding(12.dp), lkFont(15, FontWeight.Medium), c.text)
                            DustOut(dustOn) {
                                Text("Встречаемся в 7", Modifier.background(c.accent.copy(alpha = 0.25f), RoundedCornerShape(18.dp)).padding(12.dp), color = c.text, style = lkFont(15, FontWeight.Medium))
                            }
                        }
                        ReactionPop(react) { Text("❤️", Modifier.background(c.card, CircleShape).padding(8.dp)) }
                    }
                    PullKeyRefreshBox(refreshing, { }, Modifier.fillMaxWidth().height(90.dp)) {
                        Text("Потяните вниз (демо)", Modifier.align(Alignment.Center), color = c.muted)
                    }
                    Button(onClick = { splash = true }) { Text("Splash") }
                    Button(
                        onClick = { reveal.run(btnPos + Offset(40f, 20f)) { dark = !dark } },
                        modifier = Modifier.onGloballyPositioned { btnPos = it.positionInRoot() },
                    ) { Text("Смена темы кругом") }
                }
                ErrorVignette(err)
                if (splash) LaunchSplash(ready = true, onFinish = { splash = false })
            }
        }
    }
}
