package com.anasjumabay.lokey.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.ui.theme.LkMotion
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkMono

/** Кольцо обратного отсчёта автоблокировки. null -> «закрыто». */
@Composable
fun AutoLockPill(secondsLeft: Int?, total: Int, modifier: Modifier = Modifier) {
    val c = LocalLk.current
    val reduce = LocalReduceMotion.current
    val warn = (secondsLeft ?: 99) <= 30
    val final = (secondsLeft ?: 99) <= 10
    val color = when {
        secondsLeft == null -> c.muted
        final -> c.danger
        warn -> c.warn
        else -> c.accent
    }
    val progress = secondsLeft?.let { 1f - it.toFloat() / maxOf(total, 1) } ?: 0f
    val remaining by animateFloatAsState(1f - progress, tween(300), label = "ring")

    val pulseAlpha = if (warn && !final && !reduce && secondsLeft != null) {
        val t = rememberInfiniteTransition(label = "warn")
        val a by t.animateFloat(1f, 0.45f, infiniteRepeatable(tween(500), RepeatMode.Reverse), label = "a")
        a
    } else 1f

    val bump = remember { Animatable(1f) }
    LaunchedEffect(secondsLeft) {
        val s = secondsLeft ?: return@LaunchedEffect
        if (s in 1..10 && !reduce) {
            bump.animateTo(1.18f, tween(120))
            bump.animateTo(1f, LkMotion.bouncy(0.35f, 0.5f))
        }
    }

    val label = secondsLeft?.let { LkFormat.clock(it) } ?: "закрыто"
    Row(
        modifier
            .scale(bump.value)
            .alpha(pulseAlpha)
            .height(30.dp)
            .clip(CircleShape)
            .background(c.bg)
            .padding(start = 6.dp, end = 11.dp)
            .semantics { contentDescription = if (secondsLeft != null) "До автоблокировки $label" else "Кейсы закрыты" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val track = c.ink.copy(alpha = 0.16f)
        Canvas(Modifier.size(18.dp)) {
            val w = 3.dp.toPx()
            val d = size.minDimension - w
            val tl = Offset(w / 2, w / 2)
            drawArc(track, 0f, 360f, false, tl, Size(d, d), style = Stroke(w))
            drawArc(color, -90f, 360f * remaining, false, tl, Size(d, d), style = Stroke(w, cap = StrokeCap.Round))
        }
        Text(label, Modifier.padding(start = 6.dp), style = lkMono(12, FontWeight.SemiBold), color = color)
    }
}
