package com.anasjumabay.lokey.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.ui.theme.LkMotion
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot

private const val LOGO_W_DP = 130f
private const val MARK_ASPECT = 137f / 244f

/**
 * Заставка (iOS LaunchSplash): знак рисуется, слово проявляется, держится >= 1,55 с и пока !ready;
 * затем «вдох» 0.9, знак растёт x9 с якорем в кольце «o», а из центра кольца раскрывается круглый портал
 * (виден экран под заставкой). Reduce-motion — простое растворение. Класть поверх контента в Box.
 */
@Composable
fun LaunchSplash(ready: Boolean, onFinish: () -> Unit, modifier: Modifier = Modifier) {
    val reduce = LocalReduceMotion.current
    val haptics = LocalHaptics.current
    val finish by rememberUpdatedState(onFinish)
    val started = remember { System.nanoTime() }
    val hole = remember { Animatable(0f) }
    val logoScale = remember { Animatable(1f) }
    val logoAlpha = remember { Animatable(1f) }
    val word = remember { Animatable(0f) }
    var revealing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { delay(900); word.animateTo(1f, tween(500, easing = LkMotion.EaseOut)) }
    LaunchedEffect(ready) {
        if (!ready || revealing) return@LaunchedEffect
        val elapsed = (System.nanoTime() - started) / 1_000_000L
        delay(maxOf(0L, 1550L - elapsed))
        revealing = true
        if (reduce) {
            coroutineScope {
                launch { logoAlpha.animateTo(0f, tween(300, easing = LkMotion.EaseOut)) }
                launch { hole.animateTo(1.2f, tween(300, easing = LkMotion.EaseOut)) }
            }
            delay(20); finish(); return@LaunchedEffect
        }
        logoScale.animateTo(0.9f, tween(160, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)))
        haptics.soft()
        val portal = tween<Float>(700, easing = CubicBezierEasing(0.7f, 0f, 0.3f, 1f))
        coroutineScope {
            launch { hole.animateTo(1f, portal) }
            launch { logoScale.animateTo(9f, portal) }
            launch { delay(100); logoAlpha.animateTo(0f, tween(350, easing = CubicBezierEasing(0.42f, 0f, 1f, 1f))) }
        }
        finish()
    }

    Box(
        modifier.fillMaxSize().pointerInput(revealing) { if (!revealing) detectTapGestures { } }
    ) {
        // фон с круглой «дырой»
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val c = ringCenter(size.width, size.height, density)
                    val far = hypot(maxOf(c.x, size.width - c.x), maxOf(c.y, size.height - c.y)) + 30f
                    val r = hole.value * far
                    if (r > 0f) drawCircle(Color.Black, r, c, blendMode = BlendMode.Clear)
                }
        ) { GlowBackground() }
        // знак + слово; масштаб с якорем в кольце «o»
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val c = ringCenter(size.width, size.height, density)
                transformOrigin = TransformOrigin(c.x / size.width, c.y / size.height)
                scaleX = logoScale.value; scaleY = logoScale.value
                alpha = logoAlpha.value
            },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedBrandMark(height = (LOGO_W_DP * MARK_ASPECT).dp)
            Box(
                Modifier.align(Alignment.Center)
                    .graphicsLayer { translationY = (LOGO_W_DP * MARK_ASPECT / 2 + 34f).dp.toPx() + (1f - word.value) * 8.dp.toPx(); alpha = word.value }
            ) { BrandWordmark(size = 22f) }
        }
    }
}

/** Центр кольца «o» (198/244, 92/137 рамки знака), знак стоит по центру экрана. */
private fun ringCenter(w: Float, h: Float, density: Float): Offset {
    val lw = LOGO_W_DP * density
    val lh = lw * MARK_ASPECT
    return Offset(w / 2 + (198f / 244f - 0.5f) * lw, h / 2 + (92f / 137f - 0.5f) * lh)
}
