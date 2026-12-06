package com.anasjumabay.lokey.ui.screens.recap

import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.BusinessCenter
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.anasjumabay.lokey.ui.components.BrandMark
import com.anasjumabay.lokey.ui.components.LkFormat
import com.anasjumabay.lokey.ui.components.lkPress
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.lkFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

// MARK: - Маски переходов

internal fun recapMask(style: RecapTransition, p: Float, s: Size, origin: Offset): Path {
    val path = Path()
    val w = s.width; val h = s.height
    when (style) {
        RecapTransition.Keyhole -> {
            // замочная скважина из центра: круг + трапеция, растут до размеров экрана
            val scale = p * p * (max(w, h) / 40f) * 1.6f
            val cx = w / 2; val cy = h / 2 - 20 * scale
            val r = 16 * scale
            path.addOval(Rect(cx - r, cy - r, cx + r, cy + r))
            path.moveTo(cx - 7 * scale, cy + 8 * scale); path.lineTo(cx + 7 * scale, cy + 8 * scale)
            path.lineTo(cx + 13 * scale, cy + 44 * scale); path.lineTo(cx - 13 * scale, cy + 44 * scale); path.close()
        }
        RecapTransition.Pixels -> {
            // квадратики проявляются в случайном порядке
            val cols = 11; val cell = w / cols; val rows = ceil(h / cell).toInt()
            for (row in 0 until rows) for (col in 0 until cols) {
                val i = (row * cols + col).toDouble()
                val seed = abs((sin(i * 12.9898) * 43758.5453) % 1.0).toFloat()
                val local = (p * 1.6f - seed * 0.6f).coerceIn(0f, 1f)
                if (local <= 0f) continue
                val side = cell * local + 0.6f
                val x = col * cell + (cell - side) / 2; val y = row * cell + (cell - side) / 2
                path.addRect(Rect(x, y, x + side, y + side))
            }
        }
        RecapTransition.Circle -> {
            val o = Offset(origin.x.coerceIn(0f, w), origin.y.coerceIn(0f, h))
            val far = listOf(Offset(0f, 0f), Offset(w, 0f), Offset(0f, h), Offset(w, h)).maxOf { hypot(it.x - o.x, it.y - o.y) }
            val r = far * p
            path.addOval(Rect(o.x - r, o.y - r, o.x + r, o.y + r))
        }
        RecapTransition.Blinds -> {
            // жалюзи сейфа: полосы раскрываются волной сверху вниз
            val n = 9; val bandH = h / n
            for (i in 0 until n) {
                val local = (p * 1.6f - i * 0.6f / n).coerceIn(0f, 1f)
                val bh = bandH * local
                path.addRect(Rect(0f, i * bandH + (bandH - bh) / 2, w, i * bandH + (bandH - bh) / 2 + bh + 0.5f))
            }
        }
        RecapTransition.Diagonal -> {
            val start = w + 20; val end = -h - 20
            val d = start + (end - start) * p
            path.moveTo(d, h + 10); path.lineTo(d + h, -10f); path.lineTo(w + h, -10f); path.lineTo(w + h, h + 10); path.close()
        }
    }
    return path
}

// MARK: - Сцена одного слайда

@Composable
internal fun RecapScene(
    slide: RecapSlide, stats: RecapStats, photos: List<ImageBitmap>, active: Boolean, reduce: Boolean,
    modifier: Modifier = Modifier, squeezed: Boolean = false, tilt: Offset = Offset.Zero,
    onReplay: () -> Unit = {}, onClose: () -> Unit = {},
) {
    val pal = RecapPalette.of(slide, stats.score)
    Box(modifier.fillMaxSize()) {
        PopBackground(slide, pal, active, reduce, squeezed, tilt)
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp).padding(top = 74.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val ink = pal.ink
            when (slide) {
                RecapSlide.Intro -> {
                    Spacer(Modifier.weight(1f))
                    Sticker("Итоги года", pal, active, reduce, -4f)
                    BeatPulse(active, reduce, 0.035f) { CipherText("${stats.year}", ink, 130, active, reduce, 400) }
                    KineticText("Твой год под замком", ink, 40, active = active, reduce = reduce, delayMs = 900)
                    KineticText("Посмотрим, что ты сберёг", ink.copy(alpha = 0.8f), 18, FontWeight.SemiBold, active, reduce, 1500)
                    Spacer(Modifier.weight(1f))
                    PopIn(active, reduce, 2200) { Text("Нажми, чтобы продолжить", style = lkFont(13, FontWeight.Bold), color = ink.copy(alpha = 0.65f)) }
                }
                RecapSlide.Files -> {
                    Sticker("Файлы", pal, active, reduce, 3f)
                    FileLockGrid(pal, active, reduce, Modifier.height(170.dp))
                    Spacer(Modifier.weight(1f))
                    BeatPulse(active, reduce) { CountUpText(stats.filesHeadline, ink, 160, active, reduce, 900) }
                    KineticText(plural(stats.filesHeadline, "файл зашифрован", "файла зашифровано", "файлов зашифровано"), ink, 36, active = active, reduce = reduce, delayMs = 1300)
                    KineticText("${LkFormat.bytes(stats.totalBytes)} шифртекста. Ключи — только у тебя.", ink.copy(alpha = 0.85f), 17, FontWeight.SemiBold, active, reduce, 1800)
                }
                RecapSlide.Photos -> {
                    Sticker("Фото года", pal, active, reduce, -3f)
                    Spacer(Modifier.weight(1f))
                    PhotoMarquee(photos, active, reduce, Modifier.height(330.dp))
                    Spacer(Modifier.weight(1f))
                    KineticText("Самые тёплые кадры — под замком", ink, 40, active = active, reduce = reduce, delayMs = 800)
                    KineticText("Их видишь только ты. Даже мы — нет.", ink.copy(alpha = 0.8f), 17, FontWeight.SemiBold, active, reduce, 1400)
                }
                RecapSlide.TopCase -> {
                    Sticker("Любимый кейс", pal, active, reduce, -3f)
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LockingTile(pal, active, reduce) }
                    Spacer(Modifier.weight(1f))
                    KineticText(stats.topCaseName.orEmpty(), ink, 52, active = active, reduce = reduce, delayMs = 900)
                    KineticText(
                        if (stats.topCaseUnlocks > 0) "Открывали ${stats.topCaseUnlocks} ${plural(stats.topCaseUnlocks, "раз", "раза", "раз")} — чаще всех остальных" else "Самый наполненный кейс года",
                        ink.copy(alpha = 0.85f), 18, FontWeight.SemiBold, active, reduce, 1400,
                    )
                }
                RecapSlide.Unlocks -> {
                    Sticker("Открытия", pal, active, reduce, 2f)
                    BeatPulse(active, reduce) { CountUpText(stats.unlocks, ink, 160, active, reduce, 300) }
                    KineticText(plural(stats.unlocks, "раз ты открыл кейс", "раза ты открывал кейсы", "раз ты открывал кейсы"), ink, 32, active = active, reduce = reduce, delayMs = 800)
                    KineticText(stats.busiestMonth?.let { "Самый активный месяц — ${monthName(it)}" } ?: "Спокойный год без суеты", ink.copy(alpha = 0.85f), 17, FontWeight.SemiBold, active, reduce, 1300)
                    Spacer(Modifier.weight(1f))
                    MonthBars(stats.busiestMonth, pal, active, reduce, Modifier.height(160.dp))
                }
                RecapSlide.Calm -> {
                    Sticker("Спокойствие", pal, active, reduce, -2f)
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { PulseShield(pal, stats.failedAttempts > 0, active, reduce) }
                    Spacer(Modifier.weight(1f))
                    if (stats.failedAttempts == 0) {
                        KineticText("Ни одной чужой попытки", ink, 44, active = active, reduce = reduce, delayMs = 700)
                        KineticText("Никто, кроме тебя, не пытался войти в аккаунт или открыть кейс.", ink.copy(alpha = 0.8f), 17, FontWeight.SemiBold, active, reduce, 1300)
                    } else {
                        KineticText("${stats.failedAttempts} " + plural(stats.failedAttempts, "неудачная попытка", "неудачные попытки", "неудачных попыток"), ink, 44, active = active, reduce = reduce, delayMs = 700)
                        KineticText("Все отбиты. Проверь «Журнал событий», если это был не ты.", ink.copy(alpha = 0.8f), 17, FontWeight.SemiBold, active, reduce, 1300)
                    }
                }
                RecapSlide.Chat -> {
                    Sticker("Защищённый чат", pal, active, reduce, 3f)
                    Spacer(Modifier.weight(1f))
                    KeyExchange(pal, active, reduce, Modifier.height(170.dp))
                    Spacer(Modifier.weight(1f))
                    BeatPulse(active, reduce) { CountUpText(stats.contacts, ink, 150, active, reduce, 600) }
                    KineticText(plural(stats.contacts, "собеседник", "собеседника", "собеседников"), ink, 36, active = active, reduce = reduce, delayMs = 1000)
                    KineticText(if (stats.verifiedContacts > 0) "С ${stats.verifiedContacts} ты сверил код безопасности" else "Сверь коды безопасности — это займёт минуту",
                        ink.copy(alpha = 0.85f), 17, FontWeight.SemiBold, active, reduce, 1500)
                }
                RecapSlide.Score -> {
                    Sticker("Степень защиты", pal, active, reduce, -3f)
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { ScoreRing(stats.score, pal, active, reduce) }
                    Spacer(Modifier.weight(1f))
                    val s = stats.score
                    KineticText(if (s >= 1f) "Защита на максимуме" else if (s >= 0.8f) "Защита хорошая" else if (s >= 0.5f) "Можно лучше" else "Защита слабая", ink, 44, active = active, reduce = reduce, delayMs = 1200)
                    KineticText(if (s >= 1f) "Всё настроено. Так держать!" else "Пара шагов в «Центре аккаунта» — и будет максимум", ink.copy(alpha = 0.85f), 17, FontWeight.SemiBold, active, reduce, 1700)
                }
                RecapSlide.Summary -> SummarySlide(stats, pal, active, reduce, onReplay, onClose)
            }
        }
    }
}

// MARK: - Тексты и движения

/** Наклейка-подпись: цвета фона и текста меняются местами, лёгкий наклон. */
@Composable
private fun Sticker(text: String, pal: RecapPalette, active: Boolean, reduce: Boolean, tilt: Float) {
    PopIn(active, reduce, 150) {
        Text(
            text.uppercase(), Modifier.graphicsLayer { rotationZ = tilt }.clip(CircleShape).background(pal.ink).padding(horizontal = 14.dp, vertical = 8.dp),
            style = lkFont(15, FontWeight.ExtraBold).copy(letterSpacing = 0.6.sp), color = pal.base,
        )
    }
}

/** Появление с пружинкой. */
@Composable
private fun PopIn(active: Boolean, reduce: Boolean, delayMs: Int = 0, content: @Composable () -> Unit) {
    val a = remember { Animatable(if (reduce || !active) 1f else 0f) }
    LaunchedEffect(Unit) { if (active && !reduce) { delay(delayMs.toLong()); a.animateTo(1f, spring(0.55f, 380f)) } }
    Box(Modifier.graphicsLayer { val s = 0.4f + 0.6f * a.value; scaleX = s; scaleY = s; alpha = a.value.coerceIn(0f, 1f) }) { content() }
}

/** Пульс в ритм «бита». */
@Composable
private fun BeatPulse(active: Boolean, reduce: Boolean, amount: Float = 0.045f, content: @Composable () -> Unit) {
    val frame = LocalFrameNanos.current
    Box(Modifier.graphicsLayer {
        if (active && !reduce) {
            val s = 1 + amount * RecapBeat.pulse(frame.value); scaleX = s; scaleY = s
            transformOrigin = TransformOrigin(0f, 1f)
        }
    }) { content() }
}

/** Текст, который уменьшается, чтобы влезть в ширину (как minimumScaleFactor). */
@Composable
private fun FitText(text: String, color: Color, size: Int, tracking: Float, minScale: Float = 0.5f) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val measurer = rememberTextMeasurer()
        val maxW = constraints.maxWidth
        val style = remember(text, maxW) {
            var s = size.toFloat()
            fun st(v: Float) = lkFont(v.toInt().coerceAtLeast(10), FontWeight.ExtraBold).copy(letterSpacing = (tracking * v / size).sp, lineHeight = (v * 1.0f).sp)
            while (s > size * minScale && measurer.measure(text, st(s), softWrap = false, maxLines = 1).size.width > maxW) s -= 4f
            st(s)
        }
        Text(text, style = style, color = color, maxLines = 1, softWrap = false)
    }
}

/** «Расшифровка»: каждый символ перебирает случайные знаки и встаёт на место по очереди. */
@Composable
private fun CipherText(text: String, color: Color, size: Int, active: Boolean, reduce: Boolean, delayMs: Int) {
    val glyphs = "0123456789ABCDEF#$%&@*?"
    var shown by remember { mutableStateOf(if (active && !reduce) "·".repeat(text.length) else text) }
    LaunchedEffect(Unit) {
        if (!active || reduce) return@LaunchedEffect
        delay(delayMs.toLong())
        val start = System.nanoTime()
        while (true) {
            val t = (System.nanoTime() - start) / 1e9
            shown = text.mapIndexed { i, ch -> if (t > 0.6 + i * 0.12) ch else glyphs.random() }.joinToString("")
            if (t > 0.6 + text.length * 0.12) break
            delay(33)
        }
        shown = text
    }
    FitText(shown, color, size, -7f, 0.6f)
}

/** Число «набегает» от нуля с замедлением в конце. */
@Composable
private fun CountUpText(value: Int, color: Color, size: Int, active: Boolean, reduce: Boolean, delayMs: Int) {
    val a = remember { Animatable(if (active && !reduce) 0f else 1f) }
    LaunchedEffect(Unit) { if (active && !reduce) { delay(delayMs.toLong()); a.animateTo(1f, tween(1300, easing = { 1 - (1 - it).pow(3) })) } }
    FitText("${(value * a.value).toInt()}", color, size, -8f)
}

/** Слова выезжают снизу по одному, каждое из своей «прорези». */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KineticText(text: String, color: Color, size: Int, weight: FontWeight = FontWeight.ExtraBold, active: Boolean, reduce: Boolean, delayMs: Int = 0) {
    val words = remember(text) { text.split(" ").filter { it.isNotEmpty() } }
    val style = lkFont(size, weight).copy(letterSpacing = if (weight == FontWeight.ExtraBold) (-size * 0.035f).sp else 0.sp, lineHeight = (size * 1.08f).sp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy((size * 0.22f).dp)) {
        words.forEachIndexed { i, w ->
            val a = remember { Animatable(if (active && !reduce) 0f else 1f) }
            LaunchedEffect(Unit) { if (active && !reduce) { delay(delayMs + i * 70L); a.animateTo(1f, spring(0.78f, 160f)) } }
            Box(Modifier.drawWithContent { clipRect(-size * 4f, -size * 0.4f, this.size.width + size * 4f, this.size.height + size * 0.2f) { this@drawWithContent.drawContent() } }) {
                Text(w, Modifier.graphicsLayer {
                    translationY = (1 - a.value) * size * 1.2f * density
                    rotationZ = (1 - a.value) * 8f
                    transformOrigin = TransformOrigin(0f, 1f)
                }, style = style, color = color, softWrap = false)
            }
        }
    }
}

// MARK: - Фон: плоский цвет + геометрические фигуры

private enum class PopShape { Circle, Pill, Burst, Ring, Key }
private class PopSpec(val kind: PopShape, val useA: Boolean, val x: Float, val y: Float, val size: Float, val rotation: Float, val spin: Float)

private fun specs(s: RecapSlide): List<PopSpec> = when (s) {
    RecapSlide.Intro -> listOf(PopSpec(PopShape.Burst, true, 0.92f, 0.12f, 0.75f, 0f, 10f), PopSpec(PopShape.Circle, false, 0f, 1.08f, 0.75f, 0f, 0f), PopSpec(PopShape.Key, false, 0.2f, 0.24f, 0.26f, -30f, 0f))
    RecapSlide.Files -> listOf(PopSpec(PopShape.Pill, true, 1f, 0.62f, 0.9f, -28f, 0f), PopSpec(PopShape.Ring, false, 0.1f, 0.97f, 0.7f, 0f, -8f))
    RecapSlide.Photos -> listOf(PopSpec(PopShape.Burst, true, 0.9f, 0.15f, 0.55f, 0f, 14f), PopSpec(PopShape.Circle, false, 0.05f, 0.98f, 0.7f, 0f, 0f))
    RecapSlide.TopCase -> listOf(PopSpec(PopShape.Circle, false, 0.5f, 0.42f, 1.25f, 0f, 0f), PopSpec(PopShape.Burst, true, 0.1f, 0.1f, 0.45f, 10f, -14f))
    RecapSlide.Unlocks -> listOf(PopSpec(PopShape.Burst, true, 0.95f, 0.2f, 0.6f, 0f, 12f), PopSpec(PopShape.Pill, false, -0.1f, 0.62f, 0.8f, 35f, 0f))
    RecapSlide.Calm -> listOf(PopSpec(PopShape.Ring, true, 0.5f, 0.4f, 1.3f, 0f, 6f), PopSpec(PopShape.Circle, false, 0.95f, 0.92f, 0.55f, 0f, 0f))
    RecapSlide.Chat -> listOf(PopSpec(PopShape.Circle, true, 0.85f, 0.35f, 0.8f, 0f, 0f), PopSpec(PopShape.Burst, false, 0.12f, 0.6f, 0.35f, 0f, 18f))
    RecapSlide.Score -> listOf(PopSpec(PopShape.Burst, true, 0.5f, 0.42f, 1.15f, 0f, 5f), PopSpec(PopShape.Pill, false, 0.95f, 0.95f, 0.6f, -40f, 0f))
    RecapSlide.Summary -> listOf(PopSpec(PopShape.Circle, true, 0f, 0.1f, 0.7f, 0f, 0f), PopSpec(PopShape.Burst, false, 1.02f, 0.5f, 0.5f, 0f, 9f))
}

private fun burstPath(c: Offset, r: Float, points: Int = 12, inner: Float = 0.72f): Path = Path().apply {
    for (i in 0 until points * 2) {
        val ang = i * PI / points - PI / 2
        val rad = if (i % 2 == 0) r else r * inner
        val x = c.x + rad * cos(ang).toFloat(); val y = c.y + rad * sin(ang).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

@Composable
private fun PopBackground(slide: RecapSlide, pal: RecapPalette, active: Boolean, reduce: Boolean, squeezed: Boolean, tilt: Offset) {
    val list = remember(slide) { specs(slide) }
    val shown = remember(slide) { list.map { Animatable(if (reduce) 1f else 0.01f) } }
    LaunchedEffect(slide) { shown.forEachIndexed { i, a -> launch { delay(i * 120L); a.animateTo(1f, spring(0.6f, 70f)) } } }
    // «резинка»: при удержании фигуры сжимаются, отпустил — отскакивают
    val squeeze = remember { Animatable(1f) }
    LaunchedEffect(squeezed) { squeeze.animateTo(if (squeezed) 0.8f else 1f, if (squeezed) spring(0.8f, 440f) else spring(0.35f, 190f)) }
    val frame = LocalFrameNanos.current
    val key = rememberVectorPainter(Icons.Rounded.Key)
    val ringW = with(androidx.compose.ui.platform.LocalDensity.current) { 26.dp.toPx() }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(pal.base)
        val t = (frame.value / 1e9) % 3600.0
        val beat = if (active && !reduce) RecapBeat.pulse(frame.value) else 0f
        list.forEachIndexed { i, s ->
            val color = if (s.useA) pal.a else pal.b
            val d = size.width * s.size
            val sc = shown[i].value * (1 + 0.025f * beat) * squeeze.value
            val rot = s.rotation + if (reduce || !active) 0f else (s.spin * t).toFloat()
            // параллакс: крупные фигуры двигаются сильнее
            val c = Offset(size.width * s.x + tilt.x * 26.dp.toPx() * s.size, size.height * s.y + tilt.y * 26.dp.toPx() * s.size)
            val dw = d * sc; val dh = (if (s.kind == PopShape.Pill) d * 0.42f else d) * sc
            if (dw <= 0f) return@forEachIndexed
            rotate(rot, c) {
                when (s.kind) {
                    PopShape.Circle -> drawCircle(color, dw / 2, c)
                    PopShape.Pill -> drawRoundRect(color, Offset(c.x - dw / 2, c.y - dh / 2), Size(dw, dh), androidx.compose.ui.geometry.CornerRadius(dh / 2))
                    PopShape.Burst -> drawPath(burstPath(c, dw / 2), color)
                    PopShape.Ring -> drawCircle(color, dw / 2 - ringW * sc / 2, c, style = Stroke(ringW * sc))
                    PopShape.Key -> translate(c.x - dw / 2, c.y - dh / 2) { with(key) { draw(Size(dw, dh), colorFilter = ColorFilter.tint(color)) } }
                }
            }
        }
    }
}

// MARK: - Графика слайдов

/** Сетка файлов: значки падают и превращаются в замки. */
@Composable
private fun FileLockGrid(pal: RecapPalette, active: Boolean, reduce: Boolean, modifier: Modifier) {
    val haptics = LocalHaptics.current
    val icons = listOf(Icons.Rounded.InsertDriveFile, Icons.Rounded.Image, Icons.Rounded.Videocam, Icons.Rounded.Description, Icons.Rounded.CreditCard, Icons.Rounded.Badge,
        Icons.Rounded.Favorite, Icons.Rounded.Air, Icons.Rounded.Home, Icons.Rounded.BusinessCenter, Icons.Rounded.StickyNote2, Icons.Rounded.Key)
    var locked by remember { mutableStateOf(!active || reduce) }
    val drops = remember { icons.map { Animatable(if (active && !reduce) 0f else 1f) } }
    LaunchedEffect(Unit) {
        if (!active || reduce) { locked = true; return@LaunchedEffect }
        drops.forEachIndexed { i, a -> launch { delay(i * 50L); a.animateTo(1f, spring(0.62f, 130f)) } }
        delay(1100); locked = true; haptics.rigid()
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        icons.chunked(4).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEachIndexed { cIdx, ic ->
                    val i = r * 4 + cIdx
                    val a = drops[i].value
                    Box(
                        Modifier.weight(1f).height(46.dp)
                            .graphicsLayer { translationY = (1 - a) * -260.dp.toPx(); alpha = a.coerceIn(0f, 1f); rotationZ = (1 - a) * ((i % 3) - 1) * 18f }
                            .clip(RoundedCornerShape(14.dp)).background(if (locked) pal.a else pal.ink.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(if (locked) Icons.Rounded.Lock else ic, null, Modifier.size(22.dp), tint = if (locked) pal.base else pal.ink) }
                }
            }
        }
    }
}

/** Плитка кейса, на которой защёлкивается замок. */
@Composable
private fun LockingTile(pal: RecapPalette, active: Boolean, reduce: Boolean) {
    val haptics = LocalHaptics.current
    val land = remember { Animatable(if (active && !reduce) 0f else 1f) }
    var closed by remember { mutableStateOf(!active || reduce) }
    val bump = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        if (!active || reduce) return@LaunchedEffect
        launch { land.animateTo(1f, spring(0.55f, 80f)) }
        delay(750); closed = true; haptics.lock()
        bump.snapTo(1.18f); bump.animateTo(1f, spring(0.5f, 320f))
    }
    Box(
        Modifier.size(200.dp).graphicsLayer {
            val l = land.value
            rotationZ = 20f + (-6f - 20f) * l
            val s = 0.3f + 0.7f * l; scaleX = s; scaleY = s
            alpha = l.coerceIn(0f, 1f)
            rotationX = (1 - l) * 70f; cameraDistance = 8 * density
        }.clip(RoundedCornerShape(48.dp)).background(pal.a),
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (closed) Icons.Rounded.Lock else Icons.Rounded.LockOpen, null, Modifier.size(96.dp).graphicsLayer { scaleX = bump.value; scaleY = bump.value }, tint = pal.b)
    }
}

/** Двенадцать месяцев: столбики растут, самый активный подсвечен. */
@Composable
private fun MonthBars(highlight: Int?, pal: RecapPalette, active: Boolean, reduce: Boolean, modifier: Modifier) {
    val grow = remember { (1..12).map { Animatable(if (reduce || !active) 1f else 0.02f) } }
    LaunchedEffect(Unit) { if (active && !reduce) grow.forEachIndexed { i, a -> launch { delay(900L + (i + 1) * 40L); a.animateTo(1f, spring(0.6f, 110f)) } } }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        (1..12).forEach { m ->
            val h = if (m == highlight) 1f else 0.25f + 0.45f * ((m * 37) % 11) / 11f
            Column(Modifier.weight(1f).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.fillMaxSize().graphicsLayer {
                        scaleY = (h * grow[m - 1].value).coerceAtLeast(0.02f); transformOrigin = TransformOrigin(0.5f, 1f)
                    }.clip(RoundedCornerShape(6.dp)).background(if (m == highlight) pal.a else pal.ink.copy(alpha = 0.25f)))
                }
                Text("$m", style = lkFont(10, FontWeight.ExtraBold), color = pal.ink.copy(alpha = if (m == highlight) 1f else 0.55f))
            }
        }
    }
}


/** Щит с расходящимися волнами. */
@Composable
private fun PulseShield(pal: RecapPalette, failed: Boolean, active: Boolean, reduce: Boolean) {
    val inf = rememberInfiniteTransition(label = "shield")
    val waves = (0 until 3).map { i ->
        inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2000, delayMillis = 0, easing = FastOutSlowInEasing), RepeatMode.Restart,
            initialStartOffset = androidx.compose.animation.core.StartOffset(i * 660)), label = "w$i")
    }
    val pop = remember { Animatable(if (active && !reduce) 0.6f else 1f) }
    LaunchedEffect(Unit) { if (active && !reduce) pop.animateTo(1f, spring(0.45f, 260f)) }
    Box(Modifier.size(210.dp).drawBehind {
        if (active && !reduce) waves.forEach { w ->
            val v = w.value
            drawCircle(pal.a.copy(alpha = 0.9f * (1 - v)), radius = size.minDimension / 2 * (0.35f + 0.65f * v), style = Stroke(4.dp.toPx()))
        }
    }, contentAlignment = Alignment.Center) {
        Icon(if (failed) Icons.Rounded.GppMaybe else Icons.Rounded.GppGood, null, Modifier.size(120.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }, tint = pal.a)
    }
}

/** Два собеседника и ключ, который летает между ними. */
@Composable
private fun KeyExchange(pal: RecapPalette, active: Boolean, reduce: Boolean, modifier: Modifier) {
    val frame = LocalFrameNanos.current
    Box(modifier.fillMaxWidth().padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            PopIn(active, reduce, 200) { Icon(Icons.Rounded.ChatBubble, null, Modifier.size(80.dp), tint = pal.a) }
            PopIn(active, reduce, 200) { Icon(Icons.Rounded.ChatBubble, null, Modifier.size(80.dp).graphicsLayer { scaleX = -1f }, tint = pal.b) }
        }
        Icon(Icons.Rounded.Key, null, Modifier.size(38.dp).graphicsLayer {
            val x = if (reduce || !active) 0f else sin(frame.value / 1e9 * 1.8).toFloat()
            rotationZ = x * 25 - 45
            translationX = x * 70.dp.toPx(); translationY = -abs(x) * 30.dp.toPx()
        }, tint = pal.ink)
    }
}

/** Кольцо степени защиты: заполняется и считает число. */
@Composable
private fun ScoreRing(score: Float, pal: RecapPalette, active: Boolean, reduce: Boolean) {
    val a = remember { Animatable(if (!active || reduce) score else 0f) }
    LaunchedEffect(Unit) { if (active && !reduce) { delay(400); a.animateTo(score, tween(1800, easing = FastOutSlowInEasing)) } }
    Box(Modifier.size(250.dp).drawBehind {
        val w = 26.dp.toPx()
        drawCircle(pal.base)
        drawCircle(pal.ink.copy(alpha = 0.12f), radius = size.minDimension / 2 - w / 2, style = Stroke(w))
        drawArc(pal.a, -90f, 360f * a.value, false, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
    }, contentAlignment = Alignment.Center) {
        Text("${(a.value * 100).toInt()}", style = lkFont(96, FontWeight.ExtraBold).copy(letterSpacing = (-4).sp), color = pal.ink)
    }
}

/** Две ленты фото, плывущие навстречу друг другу под наклоном. */
@Composable
private fun PhotoMarquee(photos: List<ImageBitmap>, active: Boolean, reduce: Boolean, modifier: Modifier) {
    val frame = LocalFrameNanos.current
    val start = remember { System.nanoTime() }
    val first = photos.take((photos.size + 1) / 2)
    val second = photos.takeLast(photos.size / 2).ifEmpty { photos }
    Column(modifier.fillMaxWidth().padding(horizontal = 0.dp).graphicsLayer { rotationZ = -6f }, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PhotoRow(first) { if (reduce || !active) 0f else ((frame.value - start) / 1e9 * 38).toFloat() }
        PhotoRow(second) { if (reduce || !active) 0f else (-(frame.value - start) / 1e9 * 30).toFloat() }
    }
}

@Composable
private fun PhotoRow(items: List<ImageBitmap>, shift: () -> Float) {
    if (items.isEmpty()) return
    val w = 132.dp; val gap = 12.dp
    Box(Modifier.fillMaxWidth().height(w * 1.15f + 8.dp)) {
        Row(
            Modifier.requiredWidth((w + gap) * (items.size * 3)).graphicsLayer {
                val span = items.size * (w + gap).toPx()
                val off = ((shift().dp.toPx() % span) + span) % span
                translationX = off - span + (items.size * 3 * (w + gap).toPx() - size.width) / 2 * 0f
            },
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            repeat(items.size * 3) { i ->
                Image(items[i % items.size], null, Modifier.size(w, w * 1.15f).graphicsLayer { rotationZ = if (i % 2 == 0) 3f else -3f }
                    .clip(RoundedCornerShape(22.dp)).border(4.dp, Color.White, RoundedCornerShape(22.dp)), contentScale = ContentScale.Crop)
            }
        }
    }
}

// MARK: - Итоговая карточка

@Composable
private fun SummarySlide(stats: RecapStats, pal: RecapPalette, active: Boolean, reduce: Boolean, onReplay: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    val flip = remember { Animatable(if (active && !reduce) 0f else 1f) }
    val layer = rememberGraphicsLayer()
    LaunchedEffect(Unit) {
        if (!active || reduce) return@LaunchedEffect
        haptics.success()
        delay(200); flip.animateTo(1f, spring(0.62f, 55f))
    }
    fun share() {
        scope.launch {
            // снимок слоя приходит аппаратным bitmap: копируем в обычный, иначе Canvas падает
            val bmp = runCatching { layer.toImageBitmap().asAndroidBitmap().copy(android.graphics.Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: return@launch
            val uri = runCatching { withContext(Dispatchers.IO) {
                // карточка на фоне палитры с полями, как на iOS (ImageRenderer + padding)
                val pad = (bmp.width * 0.1f).toInt()
                val out = android.graphics.Bitmap.createBitmap(bmp.width + pad * 2, bmp.height + pad * 2, android.graphics.Bitmap.Config.ARGB_8888)
                android.graphics.Canvas(out).apply { drawColor(android.graphics.Color.argb(255, (pal.base.red * 255).toInt(), (pal.base.green * 255).toInt(), (pal.base.blue * 255).toInt())); drawBitmap(bmp, pad.toFloat(), pad.toFloat(), null) }
                val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
                val f = File(dir, "lokey-${stats.year}.png")
                f.outputStream().use { out.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
            } }.getOrNull() ?: return@launch
            val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(Intent.createChooser(send, "loKEY ${stats.year}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Spacer(Modifier.weight(1f))
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.graphicsLayer {
                val f = flip.value
                rotationY = (1 - f) * -100f; cameraDistance = 10 * density
                rotationZ = 8f + (-2f - 8f) * f
                val s = 0.8f + 0.2f * f; scaleX = s; scaleY = s
                alpha = f.coerceIn(0f, 1f)
            }) {
                Box(Modifier.drawWithContent { layer.record { this@drawWithContent.drawContent() }; drawLayer(layer) }) { RecapCard(stats, pal) }
            }
            // конфетти шире карточки, но на раскладку не влияет (как overlay на iOS)
            if (active && !reduce) Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                KeyConfetti(listOf(pal.a, pal.b, Color(0xFFFF9AD5), Color.White),
                    Modifier.wrapContentSize(unbounded = true).requiredSize(600.dp, 1100.dp).offset(y = 150.dp))
            }
        }
        PopIn(active, reduce, 1000) { Text("Только цифры: без названий кейсов и файлов", style = lkFont(13, FontWeight.SemiBold), color = pal.ink.copy(alpha = 0.8f)) }
        Spacer(Modifier.weight(1f))
        PopIn(active, reduce, 1200) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(CircleShape).background(pal.ink).lkPress(::share), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Share, null, Modifier.size(20.dp), tint = pal.base)
                    Text("  Поделиться", style = lkFont(17, FontWeight.ExtraBold), color = pal.base)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape).background(pal.ink.copy(alpha = 0.16f)).lkPress(onReplay),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp), tint = pal.ink)
                        Text("  Ещё раз", style = lkFont(15, FontWeight.Bold), color = pal.ink)
                    }
                    Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape).background(pal.ink.copy(alpha = 0.16f)).lkPress(onClose), contentAlignment = Alignment.Center) {
                        Text("Готово", style = lkFont(15, FontWeight.Bold), color = pal.ink)
                    }
                }
            }
        }
    }
}

/** Карточка для «Поделиться»: только агрегированные цифры. */
@Composable
private fun RecapCard(stats: RecapStats, pal: RecapPalette) {
    val bg = RecapPalette.Dark
    Column(Modifier.width(320.dp).clip(RoundedCornerShape(30.dp)).background(bg).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BrandMark(height = 20.dp, stem = Color.White, ring = pal.a)
            Text("loKEY", Modifier.weight(1f), style = lkFont(18, FontWeight.ExtraBold), color = Color.White)
            Text("${stats.year}", Modifier.clip(CircleShape).background(pal.b).padding(horizontal = 10.dp, vertical = 4.dp), style = lkFont(18, FontWeight.ExtraBold), color = bg)
        }
        Text("Мой год под замком", style = lkFont(30, FontWeight.ExtraBold).copy(letterSpacing = (-1).sp, lineHeight = 32.sp), color = Color.White)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Cell("${stats.filesHeadline}", plural(stats.filesHeadline, "файл", "файла", "файлов"), Color(0xFFFF9AD5), Modifier.weight(1f))
            Cell("${stats.casesCount}", plural(stats.casesCount, "кейс", "кейса", "кейсов"), Color(0xFFFFE14D), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Cell("${stats.unlocks}", plural(stats.unlocks, "открытие", "открытия", "открытий"), Color(0xFF86AEFF), Modifier.weight(1f))
            Cell("${(stats.score * 100).toInt()}", "защита из 100", pal.a, Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.Lock, null, Modifier.size(12.dp), tint = Color.White.copy(alpha = 0.65f))
            Text("Зашифровано на телефоне", style = lkFont(12, FontWeight.Bold), color = Color.White.copy(alpha = 0.65f))
        }
    }
}

@Composable
private fun Cell(value: String, label: String, color: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(color).padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, style = lkFont(34, FontWeight.ExtraBold).copy(letterSpacing = (-1.5).sp, lineHeight = 36.sp), color = RecapPalette.Dark, maxLines = 1)
        Text(label, style = lkFont(12, FontWeight.ExtraBold), color = RecapPalette.Dark, maxLines = 1)
    }
}

/** Конфетти из ключей, замков, искр и звёзд. */
@Composable
private fun KeyConfetti(colors: List<Color>, modifier: Modifier) {
    val frame = LocalFrameNanos.current
    val start = remember { System.nanoTime() }
    val painters = listOf(Icons.Rounded.Key, Icons.Rounded.Lock, Icons.Rounded.AutoAwesome, Icons.Rounded.Star).map { rememberVectorPainter(it) }
    class Bit(val x: Float, val delay: Double, val speed: Float, val spin: Double, val sway: Float, val symbol: Int, val color: Int, val size: Float)
    val bits = remember {
        (0 until 42).map { i ->
            fun r(k: Double) = abs((sin(i * k) * 43758.5453) % 1.0)
            Bit(r(12.9898).toFloat(), r(78.233) * 0.9, (260 + r(39.34) * 260).toFloat(), (r(11.1) - 0.5) * 720, (r(5.7) * 40).toFloat(), i % 4, i % 4, (16 + r(3.3) * 14).toFloat())
        }
    }
    Canvas(modifier) {
        val t = (frame.value - start) / 1e9
        for (b in bits) {
            val tt = t - b.delay
            if (tt <= 0 || tt >= 4.5) continue
            val y = (-40 + b.speed * tt + 60 * tt * tt).toFloat().dp.toPx()
            if (y > size.height + 40) continue
            val x = b.x * size.width + (sin(tt * 3 + b.x * 10) * b.sway).toFloat().dp.toPx()
            val s = b.size.dp.toPx()
            val alpha = if (tt > 3.5) max(0.0, 4.5 - tt).toFloat() else 1f
            rotate((b.spin * tt).toFloat(), Offset(x, y)) {
                translate(x - s / 2, y - s / 2) {
                    with(painters[b.symbol]) { draw(Size(s, s), alpha = alpha, colorFilter = ColorFilter.tint(colors[b.color % colors.size])) }
                }
            }
        }
    }
}
