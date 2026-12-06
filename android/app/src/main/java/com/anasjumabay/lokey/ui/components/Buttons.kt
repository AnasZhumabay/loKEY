package com.anasjumabay.lokey.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import com.anasjumabay.lokey.ui.theme.LkMotion
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkFont

/** Основная кнопка: капсула 56dp, 17sp heavy, свечение в центре при нажатии. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    fill: Color = LocalLk.current.accent,
    fg: Color = LocalLk.current.bg,
    glow: Color = Color.White,
) {
    val c = LocalLk.current
    val src = remember { MutableInteractionSource() }
    val pressedRaw by src.collectIsPressedAsState()
    val active = enabled && !loading
    val pressed = pressedRaw && active
    val reduce = LocalReduceMotion.current
    val haptics = LocalHaptics.current
    LaunchedEffect(pressed) { if (pressed) haptics.soft() }
    val scale by animateFloatAsState(if (pressed && !reduce) 0.96f else 1f, LkMotion.press(), label = "s")
    val glowA by animateFloatAsState(if (pressed) 0.42f else 0f, tween(if (pressed) 80 else 450), label = "g")
    val glowS by animateFloatAsState(if (pressed) 1f else 0.6f, tween(if (pressed) 80 else 450), label = "gs")
    val bg = if (enabled) fill else c.raised
    val textColor = if (enabled) fg else c.muted
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .scale(scale)
            .alpha(if (pressed) 0.92f else 1f)
            .clip(CircleShape)
            .background(bg)
            .drawWithContent {
                drawContent()
                if (glowA > 0f) {
                    val r = 120.dp.toPx() * glowS
                    drawCircle(
                        Brush.radialGradient(listOf(glow.copy(alpha = glowA), Color.Transparent), center, r),
                        radius = r, center = center,
                    )
                }
            }
            .clickable(src, null, enabled = active, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(22.dp), color = textColor, strokeWidth = 2.5.dp)
        } else {
            Text(text, style = lkFont(17, FontWeight.ExtraBold), color = textColor, textAlign = TextAlign.Center)
        }
    }
}

/** Вторичная кнопка: контур 52dp. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = LocalLk.current.text,
) {
    val c = LocalLk.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.98f else 1f, tween(150), label = "s")
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .scale(s)
            .alpha(if (!enabled) 0.4f else if (pressed) 0.7f else 1f)
            .clip(CircleShape)
            .border(1.dp, c.ink.copy(alpha = 0.12f), CircleShape)
            .clickable(src, null, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = lkFont(16, FontWeight.Bold), color = tint, textAlign = TextAlign.Center)
    }
}

/** Круглая иконка-кнопка 44dp. */
@Composable
fun LkIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = LocalLk.current.text,
) {
    val c = LocalLk.current
    Box(
        modifier
            .size(44.dp)
            .lkPress(onClick, scale = 0.88f)
            .clip(CircleShape)
            .background(c.card)
            .border(1.dp, c.border, CircleShape)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

/** Чип-фильтр 36dp. */
@Composable
fun LkChip(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int? = null,
) {
    val c = LocalLk.current
    val shape = CircleShape
    Row(
        modifier
            .heightIn(min = 36.dp)
            .clip(shape)
            .background(if (selected) c.text else Color.Transparent)
            .border(1.dp, if (selected) Color.Transparent else c.ink.copy(alpha = 0.1f), shape)
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (selected) c.bg else c.text2
        Text(title, style = lkFont(13, if (selected) FontWeight.Bold else FontWeight.SemiBold), color = fg)
        if (count != null) {
            Text("$count", Modifier.padding(start = 5.dp).alpha(0.7f), style = lkFont(13, if (selected) FontWeight.Bold else FontWeight.SemiBold), color = fg)
        }
    }
}

/** Тег уровня защиты: 10sp heavy, трекинг. */
@Composable
fun LevelTag(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(), modifier,
        style = lkFont(10, FontWeight.ExtraBold).copy(letterSpacing = androidx.compose.ui.unit.TextUnit(1f, androidx.compose.ui.unit.TextUnitType.Sp)),
        color = color,
    )
}
