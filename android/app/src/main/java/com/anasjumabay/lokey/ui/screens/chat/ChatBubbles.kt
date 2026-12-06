package com.anasjumabay.lokey.ui.screens.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anasjumabay.lokey.domain.ChatMessage
import com.anasjumabay.lokey.domain.ChatMessageState
import com.anasjumabay.lokey.domain.ChatReply
import com.anasjumabay.lokey.ui.components.CipherReveal
import com.anasjumabay.lokey.ui.components.LkFormat
import com.anasjumabay.lokey.ui.components.lkPress
import com.anasjumabay.lokey.ui.components.reactionPop
import com.anasjumabay.lokey.ui.theme.LkMotion
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import com.anasjumabay.lokey.ui.theme.lkMono
import kotlinx.coroutines.delay
import java.time.Instant
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private fun bubbleShape(m: ChatMessage, first: Boolean, last: Boolean): RoundedCornerShape {
    val big = 22.dp
    val small = 6.dp
    return if (m.fromMe) RoundedCornerShape(topStart = big, topEnd = if (first) big else small, bottomEnd = small, bottomStart = big)
    else RoundedCornerShape(topStart = if (first) big else small, topEnd = big, bottomEnd = big, bottomStart = small)
}

/** Пузырь без жестов: используется и в ленте, и в превью меню. */
@Composable
internal fun BubbleContent(
    m: ChatMessage, p: ChatPalette, first: Boolean = true, last: Boolean = true, onReplyTap: ((String) -> Unit)? = null,
) {
    val c = LocalLk.current
    val shape = bubbleShape(m, first, last)
    val sticker = ChatSticker.by(m.sticker)
    when {
        m.deleted -> {
            Row(
                Modifier.drawBehind {
                    drawOutline(
                        shape.createOutline(size, layoutDirection, this), c.ink.copy(alpha = 0.14f),
                        style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
                    )
                }.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Rounded.Block, null, Modifier.size(14.dp), tint = c.muted)
                Text("Сообщение удалено", style = lkFont(13, FontWeight.Medium).copy(fontStyle = FontStyle.Italic), color = c.muted)
            }
        }
        sticker != null -> Column(horizontalAlignment = if (m.fromMe) Alignment.End else Alignment.Start, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            m.reply?.let { ReplyQuote(it, p, false, onReplyTap) }
            StickerView(sticker, 128.dp)
        }
        m.attachment == null && m.reply == null && EmojiSet.isBigEmoji(m.text) ->
            Text(m.text, Modifier.padding(vertical = 2.dp), fontSize = 58.sp)
        else -> {
            val fg = if (m.fromMe) p.onMine else c.text
            Column(
                Modifier
                    .then(if (m.fromMe) Modifier.background(p.mineBrush, shape) else Modifier.background(c.card, shape).border(1.dp, c.borderSoft, shape))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                m.reply?.let { ReplyQuote(it, p, m.fromMe, onReplyTap) }
                m.attachment?.let { a ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Description, null, Modifier.size(22.dp), tint = if (m.fromMe) p.onMine else p.accent)
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(a.name, style = lkFont(14, FontWeight.Bold), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
                            Text(LkFormat.bytes(a.bytes.toLong()), Modifier.alpha(0.7f), style = lkFont(11, FontWeight.Medium), color = fg)
                        }
                    }
                }
                if (m.text.isNotEmpty()) {
                    CipherReveal(
                        m.text, fresh = Instant.now().epochSecond - m.at.epochSecond < 2,
                        style = lkFont(15, FontWeight.Medium), color = fg,
                    )
                }
                if (m.noForward) {
                    Row(Modifier.alpha(0.75f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Rounded.Lock, null, Modifier.size(10.dp), tint = fg)
                        Text("Без пересылки", style = lkFont(10, FontWeight.Bold), color = fg)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReplyQuote(r: ChatReply, p: ChatPalette, onTheme: Boolean, onTap: ((String) -> Unit)?) {
    val c = LocalLk.current
    val fg = if (onTheme) p.onMine else c.text2
    Row(
        Modifier.widthIn(max = 240.dp).height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(10.dp))
            .background(if (onTheme) Color.Black.copy(alpha = 0.14f) else c.ink.copy(alpha = 0.06f))
            .let { if (onTap != null) it.clickable(remember { MutableInteractionSource() }, null) { onTap(r.id) } else it }
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.width(3.dp).fillMaxSize().clip(RoundedCornerShape(2.dp)).background(if (onTheme) p.onMine.copy(alpha = 0.7f) else p.accent))
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(if (r.fromMe) "Вы" else "Собеседник", style = lkFont(11, FontWeight.ExtraBold), color = fg)
            Text(r.text, Modifier.alpha(0.85f), style = lkFont(12, FontWeight.Medium), color = fg, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Кольцо обратного отсчёта (14dp). Пока таймер не стартовал — полное. */
@Composable
internal fun CountdownRing(total: Double, expires: Instant?, tint: Color, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    if (expires != null) LaunchedEffect(expires) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    val left = expires?.let { max(0.0, (it.toEpochMilli() - now) / 1000.0) }
    val frac = left?.let { if (total > 0) min(1.0, it / total) else 0.0 } ?: 1.0
    val f by animateFloatAsState(frac.toFloat(), androidx.compose.animation.core.tween(1000, easing = androidx.compose.animation.core.LinearEasing), label = "ring")
    Canvas(modifier.size(14.dp).semantics {
        contentDescription = left?.let { "Исчезнет через ${countdownText(it)}" } ?: "Исчезнет после показа"
    }) {
        val w = 2.dp.toPx()
        val inset = w / 2
        val s = Size(size.width - w, size.height - w)
        drawArc(tint.copy(alpha = 0.25f), 0f, 360f, false, Offset(inset, inset), s, style = Stroke(w))
        drawArc(tint, -90f, 360f * f, false, Offset(inset, inset), s, style = Stroke(w, cap = StrokeCap.Round))
    }
}

/** Строка сообщения: пузырь, реакции, кольцо таймера, мета, жесты (двойной тап, долгое нажатие, свайп-ответ). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MessageRow(
    m: ChatMessage, p: ChatPalette, first: Boolean, last: Boolean,
    onLongPress: () -> Unit, onDoubleTap: () -> Unit, onReplyTap: (String) -> Unit, onSwipeReply: () -> Unit, onShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalLk.current
    val haptics = LocalHaptics.current
    var drag by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val shownDrag by animateFloatAsState(drag, if (dragging) snap() else LkMotion.spring(), label = "drag")
    val longState = rememberUpdatedState(onLongPress)
    val dblState = rememberUpdatedState(onDoubleTap)
    val swipeState = rememberUpdatedState(onSwipeReply)
    LaunchedEffect(m.id) { onShown() }

    val desc = (if (m.fromMe) "Вы: " else "") + (if (m.deleted) "Сообщение удалено" else if (m.sticker != null) "Стикер" else (m.attachment?.name ?: m.text))
    Box(
        modifier.fillMaxWidth()
            .semantics { contentDescription = desc }
            .pointerInput(m.id, m.deleted) {
                if (m.deleted) return@pointerInput
                detectTapGestures(onDoubleTap = { dblState.value() }, onLongPress = { longState.value() })
            }
            .pointerInput(m.id, m.deleted, m.fromMe) {
                if (m.deleted) return@pointerInput
                val slop = 24.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var dx = 0f; var dy = 0f
                    var engaged = false
                    var buzzed = false
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Main)
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        if (!engaged && ch.isConsumed) break
                        val d = ch.positionChange()
                        dx += d.x; dy += d.y
                        if (!engaged && abs(dx) > slop && abs(dx) > abs(dy) * 1.6f) { engaged = true; dragging = true }
                        if (engaged) {
                            ch.consume()
                            val eff = if (m.fromMe) min(0f, dx) else max(0f, dx)
                            drag = (eff * 0.6f).coerceIn(-70.dp.toPx(), 70.dp.toPx())
                            val a = abs(drag)
                            if (a > 42.dp.toPx() && !buzzed) { buzzed = true; haptics.soft() }
                        }
                    }
                    if (engaged) {
                        if (abs(drag) > 42.dp.toPx()) { haptics.rigid(); swipeState.value() }
                        dragging = false
                        drag = 0f
                    }
                }
            },
        contentAlignment = if (m.fromMe) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        val reactions = m.reactions
        Column(
            Modifier.padding(start = if (m.fromMe) 56.dp else 0.dp, end = if (m.fromMe) 0.dp else 56.dp)
                .offset { IntOffset(shownDrag.roundToInt(), 0) },
            horizontalAlignment = if (m.fromMe) Alignment.End else Alignment.Start, verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Box(Modifier.padding(bottom = if (reactions.isEmpty()) 0.dp else 12.dp)) {
                BubbleContent(m, p, first, last, onReplyTap)
                if (reactions.isNotEmpty()) {
                    Row(
                        Modifier.align(if (m.fromMe) Alignment.BottomStart else Alignment.BottomEnd)
                            .offset(x = if (m.fromMe) 8.dp else (-8).dp, y = 12.dp)
                            .reactionPop(reactions.size)
                            .clip(CircleShape).background(c.card)
                            .border(2.dp, c.bg, CircleShape).border(1.dp, p.accent.copy(alpha = 0.4f), CircleShape)
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) { reactions.forEach { r -> Text(r.emoji, fontSize = 13.sp) } }
                }
                if ((m.ttl != null || m.expiresAt != null) && !m.deleted) {
                    CountdownRing(
                        m.ttl ?: 1.0, m.expiresAt, p.accent,
                        Modifier.align(if (m.fromMe) Alignment.TopStart else Alignment.TopEnd)
                            .offset(x = if (m.fromMe) (-8).dp else 8.dp, y = (-6).dp)
                            .background(c.card, CircleShape).padding(3.dp),
                    )
                }
            }
            if (last) Meta(m)
        }
        // Стрелка ответа при свайпе
        val reveal = min(1f, abs(shownDrag) / 40f)
        if (reveal > 0f) {
            Icon(
                Icons.AutoMirrored.Rounded.Reply, null,
                Modifier.align(if (m.fromMe) Alignment.CenterEnd else Alignment.CenterStart).offset(x = if (m.fromMe) 0.dp else 0.dp)
                    .scale(reveal).alpha(reveal).size(22.dp),
                tint = p.accent,
            )
        }
    }
}

@Composable
private fun Meta(m: ChatMessage) {
    val c = LocalLk.current
    Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (m.edited) Text("изменено", style = lkFont(10, FontWeight.Medium), color = c.muted)
        if (m.ttl != null || m.expiresAt != null) Icon(Icons.Rounded.Timer, null, Modifier.size(10.dp), tint = c.muted)
        if (m.noForward) Icon(Icons.Rounded.Lock, "Пересылка запрещена", Modifier.size(10.dp), tint = c.muted)
        Text(clockTime(m.at), style = lkMono(10, FontWeight.Medium), color = c.muted)
        if (m.fromMe) when (m.state) {
            ChatMessageState.Sending -> Icon(Icons.Rounded.AccessTime, null, Modifier.size(10.dp), tint = c.muted)
            ChatMessageState.Sent -> Icon(Icons.Rounded.Check, null, Modifier.size(11.dp), tint = c.muted)
            ChatMessageState.Failed -> Icon(Icons.Rounded.Error, null, Modifier.size(11.dp), tint = c.danger)
        }
    }
}

// ---------- Меню сообщения (как в Instagram) ----------

@Composable
internal fun MessageMenu(
    m: ChatMessage, p: ChatPalette, canEdit: Boolean,
    onReact: (String) -> Unit, onReply: () -> Unit, onCopy: () -> Unit, onEdit: () -> Unit, onInfo: () -> Unit, onDelete: () -> Unit, onClose: () -> Unit,
) {
    val c = LocalLk.current
    val haptics = LocalHaptics.current
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, LkMotion.spring()) }
    val v = pop.value
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f * v.coerceIn(0f, 1f)))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .alpha(v.coerceIn(0f, 1f)).scale(0.9f + 0.1f * v),
            horizontalAlignment = if (m.fromMe) Alignment.End else Alignment.Start, verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // реакции
            Row(
                Modifier.shadow(14.dp, CircleShape).clip(CircleShape).background(c.card).border(1.dp, c.border, CircleShape).padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                EmojiSet.quick.forEachIndexed { i, e ->
                    val mine = m.reactions.firstOrNull { it.fromMe }?.emoji == e
                    val s = remember { Animatable(0.3f) }
                    LaunchedEffect(Unit) { delay(i * 40L); s.animateTo(1f, LkMotion.spring()) }
                    Box(
                        Modifier.size(44.dp).scale(s.value).clip(CircleShape).background(if (mine) p.accent.copy(alpha = 0.25f) else Color.Transparent)
                            .lkPress({ onReact(e) }, 0.8f),
                        contentAlignment = Alignment.Center,
                    ) { Text(e, fontSize = 28.sp) }
                }
            }
            Box(Modifier.scale(0.92f + 0.08f * v)) { BubbleContent(m, p) }
            // действия
            Column(
                Modifier.width(230.dp).shadow(14.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp)).background(c.card)
                    .border(1.dp, c.border, RoundedCornerShape(18.dp)),
            ) {
                MenuAction("Ответить", Icons.AutoMirrored.Rounded.Reply) { onClose(); onReply() }
                if (m.text.isNotEmpty() && (m.fromMe || m.canForward)) { MenuDivider(); MenuAction("Копировать", Icons.Rounded.ContentCopy) { onClose(); onCopy() } }
                if (canEdit) { MenuDivider(); MenuAction("Изменить", Icons.Rounded.Edit) { onClose(); onEdit() } }
                MenuDivider(); MenuAction("Сведения", Icons.Rounded.Info) { onClose(); onInfo() }
                MenuDivider(); MenuAction("Удалить", Icons.Rounded.Delete, destructive = true) { onClose(); onDelete() }
            }
        }
    }
}

@Composable
private fun MenuDivider() { Box(Modifier.fillMaxWidth().height(1.dp).background(LocalLk.current.ink.copy(alpha = 0.06f))) }

@Composable
private fun MenuAction(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, destructive: Boolean = false, run: () -> Unit) {
    val c = LocalLk.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 46.dp).lkPress(run, 0.98f).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = lkFont(15, FontWeight.SemiBold), color = if (destructive) c.danger else c.text)
        Icon(icon, null, Modifier.size(18.dp), tint = if (destructive) c.danger else c.text)
    }
}
