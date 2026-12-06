package com.anasjumabay.lokey.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.LkMotion

/** Карточка: фон, тонкая рамка, скругление. */
@Composable
fun Modifier.lkCard(
    radius: Dp = 24.dp,
    fill: Color = LocalLk.current.card,
    stroke: Color = LocalLk.current.borderSoft,
): Modifier {
    val shape = RoundedCornerShape(radius)
    return this.background(fill, shape).border(1.dp, stroke, shape)
}

/** Нажатие: scale 0.965 + мягкий haptic. Клик и (опционально) долгое нажатие. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.lkPress(
    onClick: () -> Unit,
    scale: Float = 0.965f,
    enabled: Boolean = true,
    haptic: Boolean = true,
    role: Role? = Role.Button,
    onLongClick: (() -> Unit)? = null,
): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptics = LocalHaptics.current
    val reduce = LocalReduceMotion.current
    LaunchedEffect(pressed) { if (pressed && haptic && enabled) haptics.soft() }
    val s by animateFloatAsState(if (pressed && !reduce) scale else 1f, LkMotion.press(), label = "press")
    val click = if (onLongClick != null)
        Modifier.combinedClickable(src, null, enabled, role = role, onClick = onClick, onLongClick = onLongClick)
    else Modifier.clickable(src, null, enabled, role = role, onClick = onClick)
    return this.scale(s).then(click)
}

/** Мерцание (скелетоны). */
@Composable
fun Modifier.lkShimmer(): Modifier {
    val reduce = LocalReduceMotion.current
    if (reduce) return this
    val phase by rememberInfiniteTransition(label = "shimmer").animateFloat(
        -1f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "p"
    )
    val ink = LocalLk.current.ink
    return this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val w = size.width * 0.6f
            val x = size.width * 0.5f + phase * size.width * 1.0f - w / 2f
            drawRect(
                Brush.horizontalGradient(
                    listOf(Color.Transparent, ink.copy(alpha = 0.10f), Color.Transparent), startX = x, endX = x + w
                ),
                blendMode = BlendMode.SrcAtop,
            )
        }
}
