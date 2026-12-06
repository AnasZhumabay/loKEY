package com.anasjumabay.lokey.ui.components

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.LkMotion
import com.anasjumabay.lokey.ui.theme.lkMono
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

// Анимации-«радости» (порт iOS Delight.swift / Delight2.swift). Все уважают LocalReduceMotion.

// ---------- Вспомогательное: кусочно-заданные дорожки (аналог KeyframeTrack) ----------

internal class Key(val dur: Float, val to: Float, val ease: Easing = FastOutSlowInEasing)

/** Значение дорожки в момент t (сек): последовательные отрезки от `from`. */
internal fun track(t: Float, from: Float, vararg ks: Key): Float {
    var s = 0f
    var cur = from
    for (k in ks) {
        if (t < s + k.dur) {
            val f = if (k.dur <= 0f) 1f else (t - s) / k.dur
            return cur + (k.to - cur) * k.ease.transform(f)
        }
        s += k.dur; cur = k.to
    }
    return cur
}

/** Время кадров в секундах; обновляется только пока enabled. Читать только в draw/layer-лямбдах. */
@Composable
internal fun rememberFrameTime(enabled: Boolean = true): State<Float> {
    val s = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(enabled) {
        if (!enabled) return@LaunchedEffect
        while (true) androidx.compose.runtime.withFrameNanos { s.floatValue = (it / 1_000_000L) / 1000f }
    }
    return s
}

private const val GLYPHS = "0123456789ABCDEF#%&@"

// ---------- 1. Волна замков ----------

/** Печать-замок поверх карточки; появляется через delayMs после смены trigger (волна по индексу). */
@Composable
fun LockWaveStamp(trigger: Int, delayMs: Int, radius: Dp = 24.dp, modifier: Modifier = Modifier) {
    val reduce = LocalReduceMotion.current
    if (reduce) return
    val c = LocalLk.current
    val t = remember { Animatable(100f) }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        val d = delayMs / 1000f
        val total = d + 1.18f
        t.snapTo(0f)
        t.animateTo(total, tween((total * 1000).toInt(), easing = LinearEasing))
    }
    val d = delayMs / 1000f
    Box(
        modifier.fillMaxSize().graphicsLayer {
            val tv = t.value
            val sc = track(tv, 0f, Key(d, 0.3f, LinearEasing), Key(0.28f, 1.08f), Key(0.2f, 1f), Key(0.45f, 1f), Key(0.25f, 0.85f))
            scaleX = sc; scaleY = sc
            alpha = track(tv, 0f, Key(d, 0f, LinearEasing), Key(0.12f, 1f, LinearEasing), Key(0.81f, 1f), Key(0.25f, 0f, LinearEasing))
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawRoundRect(c.accent.copy(alpha = 0.22f), cornerRadius = CornerRadius(radius.toPx()))
            val tv = t.value
            val rs = track(tv, 0f, Key(d + 0.1f, 0.6f, LinearEasing), Key(0.6f, 2.2f))
            val ro = track(tv, 0f, Key(d + 0.1f, 0f, LinearEasing), Key(0.05f, 0.9f, LinearEasing), Key(0.55f, 0f))
            if (ro > 0f) drawCircle(c.accent.copy(alpha = ro), radius = 30.dp.toPx() * rs, style = Stroke(3.dp.toPx()))
        }
        Box(
            Modifier.size(58.dp)
                .shadow(12.dp, CircleShape, ambientColor = c.accent, spotColor = c.accent)
                .background(c.accent, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Lock, null, tint = Color.White, modifier = Modifier.size(28.dp)) }
    }
}

// ---------- 2. Шифрование нового файла ----------

/** Символы бегут по иконке файла, затем защёлкивается замок и всё растворяется (~1,6 с). */
@Composable
fun EncryptFlash(modifier: Modifier = Modifier, cornerRadius: Dp = 15.dp) {
    if (LocalReduceMotion.current) return
    val c = LocalLk.current
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1.6f, tween(1600, easing = LinearEasing)) }
    val tv = t.value
    val frame = (tv * 20).toInt()
    val rows = remember(frame) { List(3) { String(CharArray(3) { GLYPHS[Random.nextInt(GLYPHS.length)] }) } }
    val alpha = if (tv < 1.25f) 1f else (1f - (tv - 1.25f) / 0.35f).coerceIn(0f, 1f)
    Box(
        modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }
            .background(c.card, RoundedCornerShape(cornerRadius)),
        contentAlignment = Alignment.Center,
    ) {
        if (tv < 0.9f) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                rows.forEach { Text(it, style = lkMono(11, FontWeight.Bold), color = c.accent) }
            }
        } else {
            val sc = if (tv < 1.1f) 0.6f + (tv - 0.9f) * 3f else 1.2f - minOf(0.2f, tv - 1.1f)
            Icon(Icons.Rounded.Lock, null, tint = c.accent, modifier = Modifier.size(22.dp).graphicsLayer { scaleX = sc; scaleY = sc })
        }
    }
}

// ---------- 3. Сминание при удалении ----------

/** Файл «сминается» и улетает вниз-вправо (к корзине): 450 мс. */
@Composable
fun Modifier.lkCrumple(active: Boolean): Modifier {
    val reduce = LocalReduceMotion.current
    val p by animateFloatAsState(
        if (active) 1f else 0f,
        if (reduce) tween(200, easing = LkMotion.EaseOut) else tween(450, easing = androidx.compose.animation.core.CubicBezierEasing(0.42f, 0f, 1f, 1f)),
        label = "crumple",
    )
    val d = LocalDensity.current
    return this.graphicsLayer {
        scaleX = 1f + (0.08f - 1f) * p
        scaleY = 1f + (0.05f - 1f) * p
        rotationZ = 38f * p
        translationX = 150.dp.toPx() * p
        translationY = 320.dp.toPx() * p
        alpha = 1f - p
        if (Build.VERSION.SDK_INT >= 31 && p > 0f) {
            val r = 3.dp.toPx() * p
            renderEffect = BlurEffect(r, r, TileMode.Decal)
        }
    }
}

// ---------- 4. Сетка точек Face ID ----------

/** Круговая сетка точек, по которой бежит радиальная волна. */
@Composable
fun ScanDots(color: Color = LocalLk.current.accent, modifier: Modifier = Modifier) {
    val reduce = LocalReduceMotion.current
    if (reduce) return
    val time = rememberFrameTime()
    Canvas(modifier.fillMaxSize()) {
        val t = time.value
        val n = 9
        val step = size.width / n
        for (r in 0 until n) for (cc in 0 until n) {
            val x = (cc + 0.5f) * step
            val y = (r + 0.5f) * step
            val dx = x - size.width / 2
            val dy = y - size.height / 2
            val dist = hypot(dx, dy) / (size.width / 2)
            if (dist > 1f) continue
            val wave = 0.5f + 0.5f * sin(dist * 9f - t * 6f)
            val rad = 1.2.dp.toPx() + 1.8.dp.toPx() * wave
            drawCircle(color.copy(alpha = 0.25f + 0.6f * wave), rad, Offset(x, y))
        }
    }
}

// ---------- 5. Красная вспышка по краям ----------

@Composable
fun ErrorVignette(trigger: Int, modifier: Modifier = Modifier) {
    val col = LocalLk.current.danger
    val a = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        a.snapTo(0f)
        a.animateTo(0.9f, tween(120, easing = LinearEasing))
        a.animateTo(0f, tween(600, easing = FastOutSlowInEasing))
    }
    Canvas(modifier.fillMaxSize()) {
        val o = a.value
        if (o <= 0f) return@Canvas
        val e = 56.dp.toPx()
        val c0 = col.copy(alpha = o)
        val c1 = Color.Transparent
        drawRect(Brush.verticalGradient(listOf(c0, c1), 0f, e), size = Size(size.width, e))
        drawRect(Brush.verticalGradient(listOf(c1, c0), size.height - e, size.height), Offset(0f, size.height - e), Size(size.width, e))
        drawRect(Brush.horizontalGradient(listOf(c0, c1), 0f, e), size = Size(e, size.height))
        drawRect(Brush.horizontalGradient(listOf(c1, c0), size.width - e, size.width), Offset(size.width - e, 0f), Size(e, size.height))
    }
}

// ---------- 6. Ячейки ключа ----------

/** 8 ячеек по 4 символа: группа защёлкивается (rigid), полный ключ — волна и success. */
@Composable
fun KeyGroupsMeter(keyChars: Int, modifier: Modifier = Modifier) {
    val c = LocalLk.current
    val reduce = LocalReduceMotion.current
    val haptics = LocalHaptics.current
    val filled = minOf(8, keyChars / 4)
    var wave by remember { mutableIntStateOf(0) }
    var prev by remember { mutableIntStateOf(filled) }
    LaunchedEffect(filled) {
        if (filled > prev) {
            haptics.rigid()
            if (filled == 8 && !reduce) { wave++; haptics.success() }
        }
        prev = filled
    }
    Row(
        modifier.fillMaxWidth().semantics { contentDescription = "Введено групп ключа: $filled из 8" },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        for (i in 0 until 8) {
            val on = i < filled
            val sy by animateFloatAsState(if (on) 1f else 0.7f, LkMotion.bouncy(0.3f, 0.45f), label = "pill")
            val w = remember { Animatable(1f) }
            LaunchedEffect(wave) {
                if (wave == 0) return@LaunchedEffect
                delay(i * 50L)
                w.animateTo(1.6f, tween(120)); w.animateTo(1f, LkMotion.bouncy(0.25f, 0.6f))
            }
            Box(
                Modifier.weight(1f).height(6.dp)
                    .graphicsLayer { scaleY = sy * w.value; scaleX = w.value }
                    .background(if (on) c.accent else c.ink.copy(alpha = 0.1f), CircleShape)
            )
        }
    }
}

// ---------- 9. Шифротекст -> текст ----------

/** Свежий текст показывается шифром и «расшифровывается» слева направо за 0,7 с. */
@Composable
fun CipherReveal(
    text: String,
    fresh: Boolean,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
) {
    val reduce = LocalReduceMotion.current
    val animate = fresh && !reduce
    fun scramble(revealed: Int) = buildString {
        text.forEachIndexed { i, ch ->
            append(if (i < revealed || ch == ' ' || ch == '\n') ch else GLYPHS[Random.nextInt(GLYPHS.length)])
        }
    }
    var shown by remember(text, animate) { mutableStateOf(if (animate) scramble(0) else text) }
    LaunchedEffect(text, animate) {
        if (!animate) { shown = text; return@LaunchedEffect }
        val start = System.nanoTime()
        var last = -1
        while (true) {
            val t = (System.nanoTime() - start) / 1e9f
            if (t >= 0.7f) break
            val f = (t * 30).toInt()
            if (f != last) {
                last = f
                shown = scramble((text.length * ((t - 0.15f) / 0.55f).coerceAtLeast(0f)).toInt())
            }
            androidx.compose.runtime.withFrameNanos { }
        }
        shown = text
    }
    Text(shown, modifier.semantics { contentDescription = text }, style = style, color = color)
}

// ---------- 10. Пыль ----------

/** Растворение в частицы, уходящие вправо-вверх; progress 0..1. */
@Composable
fun Modifier.lkDust(progress: Float): Modifier {
    if (progress <= 0f) return this
    val p = progress.coerceIn(0f, 1f)
    return this
        .graphicsLayer {
            compositingStrategy = CompositingStrategy.Offscreen
            translationX = 30.dp.toPx() * p
            translationY = -18.dp.toPx() * p
            alpha = 1f - 0.6f * p
            if (Build.VERSION.SDK_INT >= 31) { val r = 2.dp.toPx() * p; renderEffect = BlurEffect(r, r, TileMode.Decal) }
        }
        .drawWithContent {
            drawContent()
            val cell = 7.dp.toPx()
            var i = 0.0
            var y = 0f
            while (y < size.height) {
                var x = 0f
                while (x < size.width) {
                    i += 1.0
                    val raw = sin(i * 12.9898) * 43758.5453
                    val seed = abs(raw - floor(raw)).toFloat()
                    val local = (p * 1.5f - seed * 0.5f + (x / size.width) * 0.3f).coerceIn(0f, 1f)
                    if (local > 0f) {
                        val r = cell * local
                        drawCircle(Color.Black, 0.6f * r, Offset(x + cell / 2 + 0.1f * r, y + cell / 2 + 0.1f * r), blendMode = BlendMode.DstOut)
                    }
                    x += cell
                }
                y += cell
            }
        }
}

/** Контент, который при visible=false рассыпается в пыль (900 мс) и удаляется из композиции. */
@Composable
fun DustOut(visible: Boolean, modifier: Modifier = Modifier, durationMs: Int = 900, content: @Composable () -> Unit) {
    val reduce = LocalReduceMotion.current
    val p by animateFloatAsState(if (visible) 0f else 1f, tween(if (reduce) 200 else durationMs, easing = LinearEasing), label = "dust")
    if (p >= 1f) return
    if (reduce) Box(modifier.graphicsLayer { alpha = 1f - p }) { content() }
    else Box(modifier.lkDust(p)) { content() }
}

// ---------- 11. Реакция ----------

/** Скейл с перелётом + кольцо-всплеск при смене trigger. */
@Composable
fun Modifier.reactionPop(trigger: Int): Modifier {
    if (LocalReduceMotion.current) return this
    val ring = LocalLk.current.accent
    val t = remember { Animatable(100f) }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        t.snapTo(0f); t.animateTo(0.52f, tween(520, easing = LinearEasing))
    }
    return this
        .graphicsLayer {
            val s = track(t.value, 1f, Key(0.15f, 1.7f), Key(0.12f, 0.9f), Key(0.25f, 1f))
            scaleX = s; scaleY = s
        }
        .drawBehind {
            val rs = track(t.value, 0f, Key(0.05f, 0.5f, LinearEasing), Key(0.45f, 2.4f))
            val ro = track(t.value, 0f, Key(0.05f, 0.9f, LinearEasing), Key(0.45f, 0f))
            if (ro > 0f) drawCircle(ring.copy(alpha = ro), radius = minOf(size.width, size.height) / 2 * rs, style = Stroke(2.dp.toPx()))
        }
}

@Composable
fun ReactionPop(trigger: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.reactionPop(trigger), contentAlignment = Alignment.Center) { content() }
}
