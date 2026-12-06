package com.anasjumabay.lokey.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.ui.theme.LkMotion
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkFont

/**
 * Тост сверху экрана. message == null -> скрыт. Таймером скрытия управляет вызывающий.
 * Кладите поверх экрана (Box) и передавайте Modifier.align(Alignment.TopCenter) не нужно — выравнивание внутри.
 */
@Composable
fun LkToastHost(message: String?, isError: Boolean = false, modifier: Modifier = Modifier) {
    val c = LocalLk.current
    val reduce = LocalReduceMotion.current
    val haptics = LocalHaptics.current
    var last by remember { mutableStateOf(message ?: "") }
    var lastErr by remember { mutableStateOf(isError) }
    LaunchedEffect(message, isError) {
        if (message != null) { last = message; lastErr = isError; if (isError) haptics.error() else haptics.success() }
    }
    Box(modifier.fillMaxWidth().statusBarsPadding().padding(top = 8.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(
            visible = message != null,
            enter = if (reduce) fadeIn() else slideInVertically(LkMotion.spring()) { -it * 2 } +
                scaleIn(LkMotion.spring(), initialScale = 0.85f, transformOrigin = TransformOrigin(0.5f, 0f)) + fadeIn(),
            exit = if (reduce) fadeOut() else slideOutVertically(tween(220)) { -it * 2 } + scaleOut(tween(220), 0.9f) + fadeOut(tween(220)),
        ) {
            val err = if (message != null) isError else lastErr
            val text = message ?: last
            val bounce = remember { Animatable(1f) }
            LaunchedEffect(Unit) {
                if (!reduce) {
                    kotlinx.coroutines.delay(150)
                    bounce.animateTo(1.35f, tween(110))
                    bounce.animateTo(1f, LkMotion.bouncy(0.35f, 0.45f))
                }
            }
            Row(
                Modifier
                    .shadow(12.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                    .clip(CircleShape)
                    .background(c.card2.copy(alpha = 0.94f))
                    .border(1.dp, c.border, CircleShape)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    if (err) Icons.Rounded.Warning else Icons.Rounded.CheckCircle, null,
                    Modifier.size(20.dp).scale(bounce.value), tint = if (err) c.danger else c.accent,
                )
                Text(text, style = lkFont(14, FontWeight.SemiBold), color = c.text)
            }
        }
    }
}

/** Шапка: назад + центр (title/subtitle) + trailing. */
@Composable
fun LkTopBar(
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = LocalLk.current
    Box(modifier.fillMaxWidth().height(44.dp)) {
        if (onBack != null) {
            LkIconButton(Icons.Rounded.ChevronLeft, "Назад", onBack, Modifier.align(Alignment.CenterStart))
        }
        if (title != null) {
            Column(Modifier.align(Alignment.Center).padding(horizontal = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, style = lkFont(16, FontWeight.ExtraBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                if (subtitle != null) Text(subtitle, style = lkFont(12, FontWeight.SemiBold), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailing != null) Box(Modifier.align(Alignment.CenterEnd).width(44.dp), contentAlignment = Alignment.CenterEnd) { trailing() }
    }
}

/** Скелетон списка с мерцанием. */
@Composable
fun SkeletonRows(modifier: Modifier = Modifier, count: Int = 5, height: androidx.compose.ui.unit.Dp = 68.dp) {
    val c = LocalLk.current
    Column(modifier.padding(horizontal = 16.dp).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(count) { i ->
            Row(
                Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(20.dp)).background(c.card).lkShimmer().padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(c.ink.copy(alpha = 0.06f)))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.width((150 + (i * 37) % 70).dp).height(12.dp).clip(RoundedCornerShape(5.dp)).background(c.ink.copy(alpha = 0.08f)))
                    Box(Modifier.width(90.dp).height(10.dp).clip(RoundedCornerShape(5.dp)).background(c.ink.copy(alpha = 0.05f)))
                }
            }
        }
    }
}

/** Одноразовая подсказка. Хранение «закрыто» — на стороне вызывающего (onDismiss). */
@Composable
fun LkHintBanner(
    text: String,
    icon: ImageVector,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalLk.current
    val haptics = LocalHaptics.current
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(600); visible = true }
    AnimatedVisibility(
        visible, modifier,
        enter = scaleIn(LkMotion.spring(), 0.92f) + fadeIn(),
        exit = scaleOut(tween(200), 0.92f) + fadeOut(tween(200)),
    ) {
        val shape = RoundedCornerShape(18.dp)
        Row(
            Modifier.fillMaxWidth()
                .clip(shape).background(c.accent.copy(alpha = 0.07f))
                .border(1.dp, c.accent.copy(alpha = 0.25f), shape)
                .padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(18.dp), tint = c.accent)
            }
            Text(text, Modifier.weight(1f).padding(top = 7.dp), style = lkFont(13, FontWeight.SemiBold), color = c.text2)
            Box(
                Modifier.size(36.dp).clickable(remember { MutableInteractionSource() }, null) { haptics.soft(); visible = false; onDismiss() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Close, "Закрыть подсказку", Modifier.size(16.dp), tint = c.muted) }
        }
    }
}

/** Пустое состояние с мягко качающейся иконкой. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val c = LocalLk.current
    val reduce = LocalReduceMotion.current
    val angle = if (reduce) 0f else {
        val t = rememberInfiniteTransition(label = "swing")
        val a by t.animateFloat(-9f, 9f, infiniteRepeatable(tween(1600, easing = androidx.compose.animation.core.FastOutSlowInEasing), RepeatMode.Reverse), label = "a")
        a
    }
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(84.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(38.dp).graphicsRotate(angle), tint = c.accent)
        }
        Text(title, style = lkFont(20, FontWeight.ExtraBold), color = c.text, textAlign = TextAlign.Center)
        Text(text, style = lkFont(14, FontWeight.Medium), color = c.sub, textAlign = TextAlign.Center)
        if (action != null) Box(Modifier.padding(top = 8.dp)) { action() }
    }
}

private fun Modifier.graphicsRotate(deg: Float): Modifier =
    this.graphicsLayer { rotationZ = deg; transformOrigin = TransformOrigin(0.5f, 0f) }
