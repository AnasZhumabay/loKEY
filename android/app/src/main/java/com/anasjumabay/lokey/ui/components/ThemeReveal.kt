package com.anasjumabay.lokey.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.hypot

/**
 * Круговая смена темы (iOS ThemeReveal). Снимок старого кадра рисуется поверх, в нём растёт «дыра»
 * из точки касания (0,65 с), под ней уже новая тема. center — в координатах ThemeRevealHost
 * (если хост на весь экран, это positionInRoot / координаты касания).
 */
class ThemeRevealController internal constructor(private val scope: CoroutineScope) {
    internal var layer: GraphicsLayer? = null
    internal var reduce: Boolean = false
    internal var snapshot by mutableStateOf<ImageBitmap?>(null)
    internal var center by mutableStateOf(Offset.Zero)
    internal val progress = Animatable(0f)
    internal var size = IntSize.Zero

    fun run(center: Offset, change: () -> Unit) {
        val l = layer
        if (reduce || l == null || size == IntSize.Zero || snapshot != null) { change(); return }
        scope.launch {
            val bmp = try { l.toImageBitmap() } catch (_: Throwable) { null }
            if (bmp == null) { change(); return@launch }
            this@ThemeRevealController.center = center
            progress.snapTo(0f)
            snapshot = bmp
            change()
            progress.animateTo(1f, tween(650, easing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)))
            snapshot = null
        }
    }
}

val LocalThemeReveal = staticCompositionLocalOf<ThemeRevealController> {
    ThemeRevealController(CoroutineScope(kotlinx.coroutines.Dispatchers.Main.immediate)).also { /* no host: run() просто меняет тему */ }
}

@Composable
fun ThemeRevealHost(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val layer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    val ctrl = remember { ThemeRevealController(scope) }
    ctrl.layer = layer
    ctrl.reduce = LocalReduceMotion.current
    CompositionLocalProvider(LocalThemeReveal provides ctrl) {
        Box(
            modifier.drawWithContent {
                ctrl.size = IntSize(size.width.toInt(), size.height.toInt())
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
                val snap = ctrl.snapshot
                if (snap != null) {
                    val c = ctrl.center
                    val maxR = hypot(maxOf(c.x, size.width - c.x), maxOf(c.y, size.height - c.y)) + 20f
                    val r = 1f + (maxR - 1f) * ctrl.progress.value
                    drawIntoCanvas { canvas ->
                        canvas.saveLayer(Rect(0f, 0f, size.width, size.height), Paint())
                        drawImage(snap)
                        drawCircle(Color.Black, r, c, blendMode = BlendMode.Clear)
                        canvas.restore()
                    }
                }
            }
        ) { content() }
    }
}
