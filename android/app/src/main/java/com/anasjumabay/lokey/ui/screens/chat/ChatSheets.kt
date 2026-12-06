package com.anasjumabay.lokey.ui.screens.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SentimentSatisfied
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anasjumabay.lokey.domain.ChatAttachment
import com.anasjumabay.lokey.domain.ChatMessage
import com.anasjumabay.lokey.domain.ChatMessageState
import com.anasjumabay.lokey.domain.ChatSendOptions
import com.anasjumabay.lokey.domain.VaultFile
import com.anasjumabay.lokey.ui.components.LkFormat
import com.anasjumabay.lokey.ui.components.SkeletonRows
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.components.lkPress
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRepository
import com.anasjumabay.lokey.ui.screens.casedetail.icon
import com.anasjumabay.lokey.ui.screens.casedetail.tint
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import com.anasjumabay.lokey.ui.theme.lkMono
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatSheet(onDismiss: () -> Unit, dismissible: Boolean = true, content: @Composable () -> Unit) {
    val c = LocalLk.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { dismissible || it != androidx.compose.material3.SheetValue.Hidden })
    ModalBottomSheet(
        onDismissRequest = { if (dismissible) onDismiss() }, sheetState = state, containerColor = c.card, contentColor = c.text,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        properties = androidx.compose.material3.ModalBottomSheetProperties(shouldDismissOnBackPress = dismissible),
    ) { content() }
}

@Composable
private fun SheetHeader(title: String, action: String, enabled: Boolean = true, onAction: () -> Unit) {
    val c = LocalLk.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = lkFont(20, FontWeight.ExtraBold), color = c.text)
        Spacer(Modifier.weight(1f))
        Box(Modifier.heightIn(min = 44.dp).lkPress(onAction, 0.95f, enabled = enabled, haptic = false), contentAlignment = Alignment.Center) {
            Text(action, style = lkFont(16, FontWeight.Bold), color = c.accent, modifier = Modifier.alpha(if (enabled) 1f else 0.4f))
        }
    }
}

// ---------- Сведения о сообщении ----------

@Composable
internal fun MessageInfoSheet(m: ChatMessage, p: ChatPalette, contactName: String, onDismiss: () -> Unit) {
    val c = LocalLk.current
    ChatSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            SheetHeader("Сведения", "Готово") { onDismiss() }
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(Modifier.fillMaxWidth(), contentAlignment = if (m.fromMe) Alignment.CenterEnd else Alignment.CenterStart) { BubbleContent(m, p) }
                Column(Modifier.fillMaxWidth().lkCard(20.dp).padding(horizontal = 14.dp)) {
                    InfoRow(Icons.Rounded.Send, "Отправитель", if (m.fromMe) "Вы" else contactName)
                    Div(); InfoRow(Icons.Rounded.Schedule, "Время", fullTime(m.at))
                    Div(); InfoRow(
                        Icons.Rounded.CheckCircle, "Статус",
                        if (!m.fromMe) "Получено и расшифровано" else when (m.state) {
                            ChatMessageState.Sending -> "Отправляется"
                            ChatMessageState.Sent -> "Принято сервером"
                            ChatMessageState.Failed -> "Не отправлено"
                        },
                    )
                    if (m.edited) { Div(); InfoRow(Icons.Rounded.Edit, "Правка", "Сообщение было изменено") }
                    val exp = m.expiresAt
                    val ttl = m.ttl
                    if (exp != null) {
                        Div(); CountdownRow(exp, p)
                        Div(); InfoRow(Icons.Rounded.Timer, "Исчезнет", shortTime(exp))
                    } else if (ttl != null) {
                        Div(); InfoRow(Icons.Rounded.Timer, "Исчезнет", if (m.fromMe) "Через ${disappearTitle(ttl)}" else "Через ${disappearTitle(ttl)} после показа")
                    }
                    if (m.noForward) { Div(); InfoRow(Icons.Rounded.Lock, "Пересылка", "Запрещена отправителем (пометка клиента)") }
                    if (m.reactions.isNotEmpty()) {
                        Div(); InfoRow(Icons.Rounded.SentimentSatisfied, "Реакции", m.reactions.joinToString("  ") { (if (it.fromMe) "Вы " else "") + it.emoji })
                    }
                }
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.accent.copy(alpha = 0.06f)).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.VerifiedUser, null, Modifier.size(16.dp), tint = c.accent)
                        Text("Шифрование", style = lkFont(13, FontWeight.ExtraBold), color = c.accent)
                    }
                    EncRow("Алгоритм", "AES-256-GCM")
                    m.counter?.let { EncRow("Ключ сообщения", "№$it в цепочке (одноразовый)") }
                    if (m.cipherBytes > 0) EncRow("Размер шифртекста", "${m.cipherBytes} Б")
                    Text(
                        "Сервер видел только случайные байты. Подтверждений прочтения нет: приложение не сообщает, открыл ли собеседник сообщение.",
                        style = lkFont(12, FontWeight.Medium), color = c.muted,
                    )
                }
            }
        }
    }
}

@Composable
private fun Div() { Box(Modifier.fillMaxWidth().height(1.dp).background(LocalLk.current.ink.copy(alpha = 0.06f))) }

@Composable
private fun InfoRow(icon: ImageVector, k: String, v: String) {
    val c = LocalLk.current
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, Modifier.size(20.dp), tint = c.text2)
        Text(k, style = lkFont(14, FontWeight.SemiBold), color = c.text)
        Spacer(Modifier.weight(1f))
        Text(v, style = lkFont(13, FontWeight.Medium), color = c.muted, textAlign = TextAlign.End, modifier = Modifier.weight(1.4f, fill = false))
    }
}

@Composable
private fun CountdownRow(e: java.time.Instant, p: ChatPalette) {
    val c = LocalLk.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(e) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Rounded.HourglassBottom, null, Modifier.size(20.dp), tint = c.text2)
        Text("Исчезнет через", style = lkFont(14, FontWeight.SemiBold), color = c.text)
        Spacer(Modifier.weight(1f))
        Text(countdownText((e.toEpochMilli() - now) / 1000.0), style = lkMono(13, FontWeight.Bold), color = p.accent)
    }
}

@Composable
private fun EncRow(k: String, v: String) {
    val c = LocalLk.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(k, style = lkFont(13, FontWeight.SemiBold), color = c.text)
        Spacer(Modifier.weight(1f))
        Text(v, style = lkMono(12, FontWeight.Medium), color = c.text2)
    }
}

// ---------- Тема чата ----------

@Composable
internal fun ChatThemeSheet(current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val c = LocalLk.current
    val haptics = LocalHaptics.current
    var selected by remember { mutableStateOf(current) }
    val palettes = allChatPalettes()
    val t = palettes.firstOrNull { it.id == selected } ?: palettes[0]
    ChatSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SheetHeader("Тема чата", "Готово") { onDismiss() }
            val w0 by animateColorAsState(t.wallpaper[0], tween(300), label = "w0")
            val w1 by animateColorAsState(t.wallpaper[1], tween(300), label = "w1")
            val m0 by animateColorAsState(t.mine[0], tween(300), label = "m0")
            val m1 by animateColorAsState(t.mine[1], tween(300), label = "m1")
            val shape = RoundedCornerShape(22.dp)
            Column(
                Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(120.dp).clip(shape).background(Brush.verticalGradient(listOf(w0, w1)))
                    .border(1.dp, c.border, shape).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row { Text("Как тебе эта тема?", Modifier.clip(CircleShape).background(c.card).padding(horizontal = 14.dp, vertical = 9.dp), style = lkFont(14, FontWeight.Medium), color = c.text) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Text(
                        "Выглядит отлично ✨", Modifier.clip(CircleShape).background(Brush.linearGradient(listOf(m0, m1))).padding(horizontal = 14.dp, vertical = 9.dp),
                        style = lkFont(14, FontWeight.Medium), color = t.onMine,
                    )
                }
            }
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                palettes.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { th ->
                            val on = selected == th.id
                            Column(
                                Modifier.weight(1f).lkPress({ selected = th.id; onPick(th.id); haptics.soft() }, 0.9f, haptic = false),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(Modifier.size(60.dp), contentAlignment = Alignment.Center) {
                                    if (on) Box(Modifier.size(60.dp).border(3.dp, Color.White, CircleShape))
                                    Box(Modifier.size(52.dp).clip(CircleShape).background(th.mineBrush), contentAlignment = Alignment.Center) {
                                        if (on) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = th.onMine)
                                    }
                                }
                                Text(th.name, style = lkFont(11, FontWeight.SemiBold), color = if (on) c.text else c.muted)
                            }
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            Text(
                "Тема меняется у вас и у собеседника: выбор передаётся внутри зашифрованного сообщения.",
                Modifier.padding(horizontal = 20.dp).fillMaxWidth(), style = lkFont(12, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center,
            )
        }
    }
}

// ---------- Смайлики и стикеры ----------

@Composable
internal fun EmojiPanel(
    stickers: Boolean, accent: Color, onModeChange: (Boolean) -> Unit,
    onEmoji: (String) -> Unit, onBackspace: () -> Unit, onSticker: (String) -> Unit, modifier: Modifier = Modifier,
) {
    val c = LocalLk.current
    val haptics = LocalHaptics.current
    var category by remember { mutableStateOf(0) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PanelTab("Смайлики", !stickers, accent) { onModeChange(false); haptics.soft() }
            PanelTab("Стикеры", stickers, accent) { onModeChange(true); haptics.soft() }
            Spacer(Modifier.weight(1f))
            if (!stickers) {
                Box(Modifier.size(44.dp, 36.dp).lkPress(onBackspace, 0.9f, haptic = false), contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.Backspace, "Стереть", Modifier.size(22.dp), tint = c.text2)
                }
            }
        }
        if (!stickers) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EmojiSet.categories.forEachIndexed { i, cat ->
                    Box(
                        Modifier.size(40.dp, 34.dp).clip(CircleShape).background(if (category == i) accent.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable(remember { MutableInteractionSource() }, null) { category = i },
                        contentAlignment = Alignment.Center,
                    ) { Icon(cat.icon, cat.title, Modifier.size(20.dp), tint = if (category == i) accent else c.muted) }
                }
            }
            LazyVerticalGrid(GridCells.Fixed(8), Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(EmojiSet.categories[category].items) { e ->
                    Box(Modifier.fillMaxWidth().heightIn(min = 42.dp).lkPress({ onEmoji(e) }, 0.8f, haptic = false), contentAlignment = Alignment.Center) {
                        Text(e, fontSize = 28.sp)
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                GridCells.Fixed(3), Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(ChatSticker.all) { s ->
                    Box(Modifier.fillMaxWidth().lkPress({ onSticker(s.id) }, 0.92f), contentAlignment = Alignment.Center) { StickerView(s, 104.dp, animated = false) }
                }
            }
        }
    }
}

@Composable
private fun PanelTab(title: String, on: Boolean, accent: Color, onClick: () -> Unit) {
    val c = LocalLk.current
    Box(
        Modifier.height(32.dp).clip(CircleShape).background(if (on) accent else c.ink.copy(alpha = 0.07f)).lkPress(onClick, 0.94f, haptic = false).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(title, style = lkFont(13, FontWeight.Bold), color = if (on) c.bg else c.text2) }
}

// ---------- Из кейса ----------

private sealed interface AttachPhase {
    data object Idle : AttachPhase
    data class Decrypting(val name: String) : AttachPhase
    data class Sending(val name: String) : AttachPhase
    data class Failed(val message: String) : AttachPhase
    data object Done : AttachPhase
}

private const val MAX_ATTACH = 5_000_000L

/**
 * «Из кейса»: выбор открытого кейса, затем файла. Файл расшифровывается только в памяти и сразу уходит зашифрованным в чат.
 * Опции: таймер самоуничтожения и «Запретить пересылку» (вежливая клиентская пометка).
 */
@Composable
internal fun ChatAttachSheet(defaultTTL: Double?, onSend: suspend (ChatAttachment, ChatSendOptions) -> Unit, onDismiss: () -> Unit) {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val repo = LocalRepository.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    val cases by store.cases.collectAsState()
    val unlocked = cases.filter { it.isUnlocked }

    var selected by remember { mutableStateOf<String?>(null) }
    var files by remember { mutableStateOf<List<VaultFile>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var phase by remember { mutableStateOf<AttachPhase>(AttachPhase.Idle) }
    var lastFile by remember { mutableStateOf<VaultFile?>(null) }
    var useTTL by remember { mutableStateOf(false) }
    var ttl by remember { mutableStateOf<Double?>(null) }
    var noForward by remember { mutableStateOf(false) }
    var ttlMenu by remember { mutableStateOf(false) }
    val busy = phase is AttachPhase.Decrypting || phase is AttachPhase.Sending

    LaunchedEffect(unlocked.map { it.id }) { if (selected == null || unlocked.none { it.id == selected }) selected = unlocked.firstOrNull()?.id }
    LaunchedEffect(selected) {
        val id = selected
        if (id == null) { loading = false; return@LaunchedEffect }
        loading = true
        files = try { repo.listFiles(id) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
        loading = false
    }

    fun pick(f: VaultFile) {
        lastFile = f
        phase = AttachPhase.Decrypting(f.name)
        scope.launch {
            try {
                val data = repo.openFile(f.id)
                store.noteActivity()
                phase = AttachPhase.Sending(f.name)
                val opts = sendOptions(useTTL, if (useTTL) ttl else null, noForward)
                onSend(ChatAttachment(f.name, data.size, data), opts)
                phase = AttachPhase.Done
                haptics.success()
                delay(650)
                onDismiss()
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                haptics.error()
                phase = AttachPhase.Failed(e.message?.takeIf { it.isNotBlank() } ?: "Не удалось отправить файл")
            }
        }
    }

    ChatSheet(onDismiss, dismissible = !busy) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            SheetHeader("Из кейса", "Отмена", enabled = !busy) { onDismiss() }
            if (unlocked.isEmpty()) {
                Text(
                    "Нет открытых кейсов. Откройте кейс, чтобы отправить файл из него.",
                    Modifier.fillMaxWidth().padding(32.dp), style = lkFont(14, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center,
                )
            } else {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // опции
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.raised).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Максимум 5 МБ. Файл остаётся в кейсе, копия уходит собеседнику в зашифрованном виде.", style = lkFont(12, FontWeight.Medium), color = c.muted)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Timer, null, Modifier.size(18.dp), tint = c.text)
                            Text("  Самоуничтожение", style = lkFont(14, FontWeight.Bold), color = c.text)
                            Spacer(Modifier.weight(1f))
                            Box {
                                Box(Modifier.heightIn(min = 44.dp).clickable(remember { MutableInteractionSource() }, null) { ttlMenu = true }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        if (useTTL) disappearTitle(ttl) else if (defaultTTL == null) "Как в чате" else disappearTitle(defaultTTL),
                                        style = lkFont(13, FontWeight.Bold), color = c.accent,
                                    )
                                }
                                DropdownMenu(ttlMenu, { ttlMenu = false }, containerColor = c.card2) {
                                    DropdownMenuItem(text = { Text("Как в чате", style = lkFont(15, FontWeight.Medium), color = c.text) }, onClick = { useTTL = false; ttlMenu = false })
                                    DisappearOptions.forEach { o ->
                                        DropdownMenuItem(text = { Text(o.title, style = lkFont(15, FontWeight.Medium), color = c.text) }, onClick = { useTTL = true; ttl = o.seconds; ttlMenu = false })
                                    }
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Rounded.Lock, null, Modifier.size(16.dp), tint = c.text)
                                    Text("Запретить пересылку", style = lkFont(14, FontWeight.Bold), color = c.text)
                                }
                                Text(
                                    "Приложение собеседника скроет «Копировать» и пересылку. Это вежливая пометка: она не остановит изменённое приложение или скриншот.",
                                    style = lkFont(11, FontWeight.Medium), color = c.muted,
                                )
                            }
                            Switch(
                                noForward, { noForward = it },
                                colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = c.bg),
                            )
                        }
                    }
                    // кейсы
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        unlocked.forEach { cs ->
                            val on = selected == cs.id
                            Box(
                                Modifier.heightIn(min = 44.dp).lkPress({ selected = cs.id; haptics.soft() }, 0.95f, enabled = !busy, haptic = false),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    cs.name, Modifier.height(36.dp).clip(CircleShape).background(if (on) c.accent else c.ink.copy(alpha = 0.07f)).padding(horizontal = 14.dp).wrapV(),
                                    style = lkFont(13, FontWeight.Bold), color = if (on) c.bg else c.text2,
                                )
                            }
                        }
                    }
                    // статус
                    when (val ph = phase) {
                        AttachPhase.Idle -> {}
                        is AttachPhase.Decrypting, is AttachPhase.Sending -> {
                            val name = if (ph is AttachPhase.Decrypting) ph.name else (ph as AttachPhase.Sending).name
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.accent.copy(alpha = 0.09f)).padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(Modifier.size(20.dp), color = c.accent, strokeWidth = 2.dp)
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(if (ph is AttachPhase.Decrypting) "Расшифровка в памяти…" else "Шифрование и отправка…", style = lkFont(13, FontWeight.Bold), color = c.text)
                                    Text(name, style = lkFont(12, FontWeight.Medium), color = c.muted, maxLines = 1)
                                }
                            }
                        }
                        is AttachPhase.Failed -> Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.danger.copy(alpha = 0.1f)).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.Warning, null, Modifier.size(16.dp), tint = c.danger)
                                Text(ph.message, style = lkFont(13, FontWeight.Bold), color = c.danger)
                            }
                            lastFile?.let { f ->
                                Row(Modifier.heightIn(min = 44.dp).lkPress({ pick(f) }, 0.97f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Rounded.Refresh, null, Modifier.size(16.dp), tint = c.accent)
                                    Text("Повторить", style = lkFont(13, FontWeight.Bold), color = c.accent)
                                }
                            }
                        }
                        AttachPhase.Done -> Row(
                            Modifier.fillMaxWidth().heightIn(min = 44.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.CheckCircle, null, Modifier.size(18.dp), tint = c.accent)
                            Text("Отправлено", style = lkFont(14, FontWeight.ExtraBold), color = c.accent)
                        }
                    }
                    // файлы
                    when {
                        loading -> SkeletonRows(Modifier, count = 3)
                        files.isEmpty() -> Text("В этом кейсе нет файлов.", Modifier.fillMaxWidth().padding(top = 20.dp), style = lkFont(14, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center)
                        else -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            files.forEach { f ->
                                val big = f.bytes > MAX_ATTACH
                                Row(
                                    Modifier.fillMaxWidth().alpha(if (big) 0.4f else 1f).heightIn(min = 56.dp)
                                        .lkPress({ pick(f) }, 0.97f, enabled = !busy && !big)
                                        .clip(RoundedCornerShape(16.dp)).background(c.raised).padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    val tint = f.kind.tint(c)
                                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                                        Icon(f.kind.icon(), null, Modifier.size(20.dp), tint = tint)
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                        Text(f.name, style = lkFont(15, FontWeight.Bold), color = c.text, maxLines = 1)
                                        Text(if (big) "Больше 5 МБ" else LkFormat.bytes(f.bytes), style = lkFont(12, FontWeight.Medium), color = c.muted)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.wrapV(): Modifier = this.then(Modifier.wrapContentHeight(Alignment.CenterVertically))
