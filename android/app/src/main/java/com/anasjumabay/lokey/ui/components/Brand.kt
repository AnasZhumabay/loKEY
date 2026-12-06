package com.anasjumabay.lokey.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkFont

private const val MARK_W = 244f
private const val MARK_H = 137f

private fun stemPath(s: Float) = Path().apply {
    moveTo(14 * s, 122 * s); lineTo(142 * s, 14 * s); lineTo(142 * s, 122 * s)
}

/** Знак loKEY: стержень ключа + кольцо. height — высота; ширина = height * 244/137. */
@Composable
fun BrandMark(
    modifier: Modifier = Modifier,
    height: Dp = 40.dp,
    stem: Color = LocalLk.current.text,
    ring: Color = LocalLk.current.accent,
) {
    Canvas(
        modifier.size(height * (MARK_W / MARK_H), height).semantics { contentDescription = "loKEY" }
    ) {
        val s = size.width / MARK_W
        drawPath(stemPath(s), stem, style = Stroke(26 * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(ring, radius = 30 * s, center = Offset(198 * s, 92 * s), style = Stroke(26 * s))
    }
}

/** Знак, у которого обводка «дорисовывается» при появлении. */
@Composable
fun AnimatedBrandMark(
    modifier: Modifier = Modifier,
    height: Dp = 96.dp,
    stem: Color = LocalLk.current.text,
    ring: Color = LocalLk.current.accent,
) {
    val reduce = LocalReduceMotion.current
    val stemP = remember { Animatable(if (reduce) 1f else 0f) }
    val ringP = remember { Animatable(if (reduce) 1f else 0f) }
    val glow = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(reduce) {
        if (reduce) { stemP.snapTo(1f); ringP.snapTo(1f); glow.snapTo(1f); return@LaunchedEffect }
        stemP.animateTo(1f, tween(800, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(reduce) {
        if (reduce) return@LaunchedEffect
        kotlinx.coroutines.delay(600)
        ringP.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(reduce) {
        if (reduce) return@LaunchedEffect
        kotlinx.coroutines.delay(1200)
        glow.animateTo(1f, tween(600))
    }
    val density = LocalDensity.current
    Canvas(
        modifier.size(height * (MARK_W / MARK_H), height).semantics { contentDescription = "loKEY" }
    ) {
        val s = size.width / MARK_W
        val full = stemPath(s)
        val seg = Path()
        val pm = PathMeasure().apply { setPath(full, false) }
        pm.getSegment(0f, pm.length * stemP.value, seg, true)
        if (stemP.value > 0f) drawPath(seg, stem, style = Stroke(26 * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val c = Offset(198 * s, 92 * s)
        if (glow.value > 0f) {
            drawCircle(
                Brush.radialGradient(listOf(ring.copy(alpha = 0.45f * glow.value), Color.Transparent), c, 56 * s),
                radius = 56 * s, center = c,
            )
        }
        if (ringP.value > 0f) {
            drawArc(
                ring, startAngle = -90f, sweepAngle = 360f * ringP.value, useCenter = false,
                topLeft = Offset(c.x - 30 * s, c.y - 30 * s), size = Size(60 * s, 60 * s),
                style = Stroke(26 * s, cap = StrokeCap.Round),
            )
        }
    }
}

/** «lo» бирюзовым + «KEY». */
@Composable
fun BrandWordmark(modifier: Modifier = Modifier, size: Float = 22f) {
    val c = LocalLk.current
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = c.accent)) { append("lo") }
            withStyle(SpanStyle(color = c.text)) { append("KEY") }
        },
        modifier = modifier,
        style = lkFont(size, FontWeight.ExtraBold, tracking = (-0.02).em),
    )
}

/** Фон экрана: lkBg + бирюзовое свечение слева сверху + фиолетовое справа снизу. */
@Composable
fun GlowBackground(
    modifier: Modifier = Modifier,
    color: Color = LocalLk.current.accent,
    strength: Float = 0.2f,
) {
    Box(modifier.fillMaxSize().lkGlow(color, strength))
}

@Composable
internal fun Modifier.lkGlow(color: Color, strength: Float): Modifier {
    val c = LocalLk.current
    val purple = c.purple
    val bg = c.bg
    val d = LocalDensity.current
    return this.drawBehind {
        drawRect(bg)
        drawGlow(Offset(size.width * 0.35f, 40.dp.toPx()), 210.dp.toPx(), color.copy(alpha = strength))
        drawGlow(Offset(size.width * 1.1f, size.height * 0.75f), 170.dp.toPx(), purple.copy(alpha = strength * 0.4f))
    }
}

private fun DrawScope.drawGlow(center: Offset, radius: Float, color: Color) {
    drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, radius), radius, center)
}

/** Стандартный экран loKEY: фон со свечением на весь размер. */
@Composable
fun Modifier.lkScreen(glow: Color = LocalLk.current.accent, strength: Float = 0.2f): Modifier =
    this.fillMaxSize().lkGlow(glow, strength)
