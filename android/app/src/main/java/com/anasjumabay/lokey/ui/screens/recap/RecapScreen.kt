package com.anasjumabay.lokey.ui.screens.recap

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.ui.components.BrandMark
import com.anasjumabay.lokey.ui.components.lkPress
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkFont
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.ImageBitmap

// «Итоги года в loKEY»: полноэкранные сторис в «поп»-стиле (порт iOS RecapView).
// Плоские сочные цвета, огромный жирный шрифт, слова влетают по одному,
// геометрические фигуры выпрыгивают и пульсируют в ритм. Переходы-маски:
// замочная скважина, пиксели, круг от касания, жалюзи сейфа, диагональный срез.

enum class RecapSlide { Intro, Files, Photos, TopCase, Unlocks, Calm, Chat, Score, Summary }

/** Плоская палитра слайда: фон, цвет текста (с контрастом к фону) и два цвета фигур. */
class RecapPalette(val base: Color, val ink: Color, val a: Color, val b: Color) {
    companion object {
        val Dark = Color(0xFF0E1115)
        fun of(s: RecapSlide, score: Float): RecapPalette = when (s) {
            RecapSlide.Intro -> RecapPalette(Color(0xFF3EC6BE), Dark, Color(0xFFFFE14D), Color(0xFF5B3DF0))
            RecapSlide.Files -> RecapPalette(Color(0xFF5B3DF0), Color.White, Color(0xFFFF9AD5), Color(0xFF3EC6BE))
            RecapSlide.Photos -> RecapPalette(Color(0xFFFFE14D), Dark, Color(0xFFFF4F8B), Color(0xFF5B3DF0))
            RecapSlide.TopCase -> RecapPalette(Color(0xFFFF7A2F), Dark, Color(0xFF2B1A6E), Color(0xFFFFE9D2))
            RecapSlide.Unlocks -> RecapPalette(Color(0xFF1F4FE0), Color.White, Color(0xFFFFD23F), Color(0xFFFF9AD5))
            RecapSlide.Calm -> RecapPalette(Color(0xFFF4EEDF), Dark, Color(0xFF2BB673), Color(0xFF3EC6BE))
            RecapSlide.Chat -> RecapPalette(Color(0xFFE8407F), Color.White, Color(0xFF1C1340), Color(0xFFFFE14D))
            RecapSlide.Score -> {
                val c = if (score >= 0.8f) Color(0xFF3EC6BE) else if (score >= 0.5f) Color(0xFFFFB44D) else Color(0xFFFF6B5E)
                RecapPalette(Dark, Color.White, c, Color(0xFF5B3DF0))
            }
            RecapSlide.Summary -> RecapPalette(Color(0xFF5B3DF0), Color.White, Color(0xFF3EC6BE), Color(0xFFFFE14D))
        }
    }
}

/** Переходы между слайдами — по кругу, чтобы не повторяться подряд. */
internal enum class RecapTransition { Keyhole, Pixels, Circle, Blinds, Diagonal }

/** Время кадра (нс) для бита и вращения фигур; читается только в фазе рисования. */
internal val LocalFrameNanos = staticCompositionLocalOf<State<Long>> { mutableLongStateOf(0L) }

private const val SLIDE_SECONDS = 6.5f

@Composable
fun RecapScreen(onClose: () -> Unit) {
    val store = LocalAppStore.current
    val ctx = LocalContext.current
    val haptics = LocalHaptics.current
    val reduce = LocalReduceMotion.current
    val scope = rememberCoroutineScope()

    var stats by remember { mutableStateOf<RecapStats?>(null) }
    var photos by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    var index by remember { mutableIntStateOf(0) }
    var from by remember { mutableStateOf<Int?>(null) }
    val reveal = remember { Animatable(1f) }
    var style by remember { mutableStateOf(RecapTransition.Keyhole) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var progress by remember { mutableFloatStateOf(0f) }
    var paused by remember { mutableStateOf(false) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var transitions by remember { mutableIntStateOf(0) }
    var soundOn by remember { mutableStateOf(store.recapSound) }
    var tilt by remember { mutableStateOf(Offset.Zero) }
    val frame = remember { mutableLongStateOf(System.nanoTime()) }
    val audio = remember { RecapAudio() }

    val slides = remember(stats, photos) {
        val s = stats ?: return@remember emptyList()
        buildList {
            add(RecapSlide.Intro); add(RecapSlide.Files)
            if (photos.size >= 2) add(RecapSlide.Photos)
            if (s.topCaseName != null) add(RecapSlide.TopCase)
            if (s.unlocks > 0) add(RecapSlide.Unlocks)
            add(RecapSlide.Calm)
            if (s.contacts > 0) add(RecapSlide.Chat)
            add(RecapSlide.Score); add(RecapSlide.Summary)
        }
    }
    val pal = stats?.let { st -> slides.getOrNull(index)?.let { RecapPalette.of(it, st.score) } } ?: RecapPalette.of(RecapSlide.Intro, 0f)

    LaunchedEffect(Unit) {
        stats = RecapBuilder.build(store)
        photos = RecapPhotos.load(store)
    }
    DisposableEffect(Unit) {
        RecapBeat.originNanos = System.nanoTime()
        if (soundOn) audio.start()
        val t = if (!reduce) RecapTilt(ctx) { x, y -> tilt = Offset(x, y) }.also { it.start() } else null
        onDispose { audio.release(); t?.stop() }
    }
    BackHandler { onClose() }

    fun go(to: Int, p: Offset) {
        if (to == index || from != null || to !in slides.indices) return
        haptics.soft()
        origin = p
        style = RecapTransition.entries[transitions % RecapTransition.entries.size]
        transitions++
        from = index; index = to; progress = 0f
        scope.launch {
            reveal.snapTo(0f)
            reveal.animateTo(1f, if (reduce) tween(300) else tween(700, easing = CubicBezierEasing(0.76f, 0f, 0.24f, 1f)))
            from = null
        }
    }
    fun next(p: Offset) { if (index + 1 < slides.size) go(index + 1, p) else onClose() }
    fun prev(p: Offset) { if (index > 0) go(index - 1, p) else progress = 0f }

    // Часы: кадры, автопереход, вибрация в такт
    LaunchedEffect(slides.size) {
        var last = System.nanoTime()
        var lastBeat = -1
        while (true) {
            val now = withFrameNanos { it }
            frame.longValue = System.nanoTime()
            val dt = (now - last) / 1e9f; last = now
            val b = RecapBeat.index(System.nanoTime())
            if (b != lastBeat) {
                lastBeat = b
                if (soundOn && audio.isPlaying && !paused) { if (b % 4 == 0) haptics.rigid() else haptics.soft() }
            }
            if (stats != null && !paused && from == null && index < slides.size && slides[index] != RecapSlide.Summary) {
                progress += dt.coerceAtMost(0.1f) / SLIDE_SECONDS
                if (progress >= 1f) next(Offset(Float.NaN, Float.NaN))
            }
        }
    }

    // Итоги рисуются фиксированным размером шрифта: огромные цифры не должны ломаться от настройки «Крупный текст».
    val baseDensity = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, 1f), LocalFrameNanos provides frame) {
        BoxWithConstraints(
            Modifier.fillMaxSize().background(Color.Black)
                .graphicsLayer {
                    translationY = dragY.coerceAtLeast(0f)
                    val s = 1f - (dragY.coerceAtLeast(0f) / 2000f).coerceAtMost(0.08f); scaleX = s; scaleY = s
                }
                .pointerInput(slides, index) {
                    detectTapGestures(
                        onPress = {
                            val job = scope.launch { delay(250); paused = true }
                            tryAwaitRelease(); job.cancel(); paused = false
                        },
                        onTap = { p ->
                            if (slides.getOrNull(index) == RecapSlide.Summary && p.y > size.height * 0.5f) return@detectTapGestures
                            if (p.x < size.width * 0.3f) prev(p) else next(p)
                        },
                    )
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = { paused = false; if (dragY > 140.dp.toPx()) onClose() else scope.launch { Animatable(dragY).animateTo(0f) { dragY = value } } },
                        onDragCancel = { paused = false; dragY = 0f },
                    ) { _, dy -> paused = true; dragY = (dragY + dy).coerceAtLeast(0f) }
                },
        ) {
            val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
            val st = stats
            if (st == null || slides.isEmpty()) {
                CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
            } else {
                from?.takeIf { it < slides.size }?.let { f ->
                    key("from-$f") { RecapScene(slides[f], st, photos, active = false, reduce = true) }
                }
                key("slide-$index") {
                    RecapScene(
                        slides[index], st, photos, active = true, reduce = reduce, squeezed = paused, tilt = if (reduce) Offset.Zero else tilt,
                        onReplay = { go(0, Offset(w / 2, h / 2)) }, onClose = onClose,
                        modifier = Modifier
                            .graphicsLayer {
                                val s = if (reduce) 1f else 1.06f - 0.06f * reveal.value; scaleX = s; scaleY = s
                                alpha = if (reduce && from != null) reveal.value else 1f
                            }
                            .drawWithContent {
                                if (reduce || reveal.value >= 0.999f) drawContent()
                                else {
                                    val o = if (origin.x.isNaN()) Offset(size.width * 0.8f, size.height * 0.55f) else origin
                                    clipPath(recapMask(style, reveal.value, size, o)) { this@drawWithContent.drawContent() }
                                }
                            },
                    )
                }
                Chrome(slides, index, progress, pal.ink, st.year, soundOn, onSound = {
                    soundOn = !soundOn; store.recapSound = soundOn
                    if (soundOn) audio.start() else audio.stop()
                }, onClose = onClose)
            }
        }
    }
}

/** Шапка: полоски прогресса, знак, звук и «закрыть» — цветом текста текущего слайда. */
@Composable
private fun Chrome(slides: List<RecapSlide>, index: Int, progress: Float, ink: Color, year: Int, soundOn: Boolean, onSound: () -> Unit, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 14.dp).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            slides.forEachIndexed { i, s ->
                val f = when { i < index -> 1f; i > index -> 0f; s == RecapSlide.Summary -> 1f; else -> progress.coerceIn(0f, 1f) }
                Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(ink.copy(alpha = 0.25f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(ink))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BrandMark(height = 16.dp, stem = ink, ring = ink.copy(alpha = 0.8f))
            Text("loKEY · $year", Modifier.weight(1f), style = lkFont(13, FontWeight.ExtraBold), color = ink)
            RoundButton(if (soundOn) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff, if (soundOn) "Выключить звук" else "Включить звук", ink, onSound)
            RoundButton(Icons.Rounded.Close, "Закрыть итоги", ink, onClose)
        }
    }
}

@Composable
private fun RoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, ink: Color, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).background(ink.copy(alpha = 0.14f)).lkPress(onClick, 0.9f), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(18.dp), tint = ink)
    }
}

/** Карточка «Твой 2026 под замком» на главной: с 1 декабря по 15 января. */
@Composable
fun RecapHomeCard(onOpen: () -> Unit) {
    val reduce = LocalReduceMotion.current
    val spin = if (reduce) 0f else rememberInfiniteTransition(label = "recap").animateFloat(0f, 360f, infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Restart), label = "spin").value
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.fillMaxWidth().lkPress(onOpen, 0.97f).clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF1E6E69), Color(0xFF5B44C9))), shape)
            .border(1.dp, Color.White.copy(alpha = 0.18f), shape).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(50.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(50.dp).rotate(spin).drawBehind {
                drawCircle(Color.White.copy(alpha = 0.35f), radius = size.minDimension / 2 - 1.5.dp.toPx(),
                    style = Stroke(3.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 5.dp.toPx()))))
            })
            Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(22.dp), tint = Color.White)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Твой ${RecapSeason.year()} под замком", style = lkFont(17, FontWeight.ExtraBold), color = Color.White)
            Text("Итоги года в loKEY — посмотреть", style = lkFont(13, FontWeight.SemiBold), color = Color.White.copy(alpha = 0.8f))
        }
        Box(Modifier.size(36.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PlayArrow, "Итоги ${RecapSeason.year()} года в loKEY", Modifier.size(20.dp), tint = RecapPalette.Dark)
        }
    }
}

