package com.anasjumabay.lokey.ui.screens.chat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.SentimentSatisfied
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anasjumabay.lokey.domain.ChatAttachment
import com.anasjumabay.lokey.domain.ChatContact
import com.anasjumabay.lokey.domain.ChatMessage
import com.anasjumabay.lokey.domain.ChatSystemLine
import com.anasjumabay.lokey.ui.components.DustOut
import com.anasjumabay.lokey.ui.components.LkIconButton
import com.anasjumabay.lokey.ui.components.lkPress
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.nav.Route
import com.anasjumabay.lokey.ui.theme.LkMotion
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant

private enum class Panel { Emoji, Stickers }

private sealed interface Item {
    val key: String
    data object Banner : Item { override val key = "banner" }
    class Day(val at: Instant) : Item { override val key = "day-" + localDate(at) }
    class System(val m: ChatMessage) : Item { override val key = m.id }
    class Msg(val m: ChatMessage, val first: Boolean, val last: Boolean, val gap: Boolean) : Item { override val key = m.id }
    data object End : Item { override val key = "end" }
}

private fun buildItems(list: List<ChatMessage>): List<Item> {
    val out = ArrayList<Item>(list.size + 8)
    out += Item.Banner
    list.forEachIndexed { i, m ->
        val prev = list.getOrNull(i - 1)
        val next = list.getOrNull(i + 1)
        if (prev == null || !sameDay(prev.at, m.at)) out += Item.Day(m.at)
        val first = prev == null || prev.fromMe != m.fromMe || !sameDay(prev.at, m.at) || m.at.epochSecond - prev.at.epochSecond > 300
        val last = next == null || next.fromMe != m.fromMe || next.at.epochSecond - m.at.epochSecond > 300
        if (m.system != null) out += Item.System(m) else out += Item.Msg(m, first, last, first && prev != null)
    }
    out += Item.End
    return out
}

/** Переписка (iOS ChatView). */
@Composable
fun ChatScreen(contactID: String) {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val repo = LocalChatRepository.current
    val router = LocalRouter.current
    val haptics = LocalHaptics.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val blockedSet by store.blockedContactIDs.collectAsState()
    val blocked = contactID in blockedSet

    var contact by remember { mutableStateOf<ChatContact?>(null) }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var showAttach by remember { mutableStateOf(false) }
    var showTheme by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var confirmBlock by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var menuMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var editing by remember { mutableStateOf<ChatMessage?>(null) }
    var replyingTo by remember { mutableStateOf<ChatMessage?>(null) }
    var infoMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var deleteTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var msgTTLSet by remember { mutableStateOf(false) }
    var msgTTL by remember { mutableStateOf<Double?>(null) }
    var focused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    val effectiveTTL: Double? = if (msgTTLSet) msgTTL else contact?.disappearAfter
    val palette = chatPalette(contact?.theme)

    suspend fun reload() { messages = try { repo.messages(contactID) } catch (e: CancellationException) { throw e } catch (_: Exception) { messages } }
    fun focusInput() { scope.launch { delay(60); try { focusRequester.requestFocus() } catch (_: Exception) {} } }

    // Опрос, как на iOS (1 с)
    LaunchedEffect(contactID) {
        while (true) {
            try {
                repo.expireDue(Instant.now())
                contact = repo.contact(contactID)
                val m = repo.messages(contactID)
                if (m != messages) messages = m
                loaded = true
                repo.markRead(contactID)
                store.refreshChat()
            } catch (e: CancellationException) { throw e } catch (_: Exception) {}
            delay(1500)
        }
    }

    // Лента с «призраками» уходящих сообщений (пыль 0,9 с)
    var shown by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    val dying = remember { mutableStateListOf<String>() }
    var primed by remember { mutableStateOf(false) }
    LaunchedEffect(messages, loaded) {
        if (!loaded) return@LaunchedEffect
        if (!primed) { primed = true; shown = messages; return@LaunchedEffect }
        val old = shown
        val newIds = messages.mapTo(HashSet()) { it.id }
        val result = messages.toMutableList()
        old.forEachIndexed { idx, g ->
            if (g.id in newIds) return@forEachIndexed
            val prevId = old.subList(0, idx).lastOrNull { it.id in result.map { r -> r.id }.toSet() }?.id
            val at = if (prevId == null) 0 else result.indexOfFirst { it.id == prevId } + 1
            result.add(at.coerceIn(0, result.size), g)
            if (g.id !in dying) {
                dying += g.id
                scope.launch {
                    delay(1000)
                    dying.remove(g.id)
                    shown = shown.filter { it.id != g.id }
                }
            }
        }
        shown = result
    }

    val items = remember(shown) { buildItems(shown) }
    val listState = rememberLazyListState()
    LaunchedEffect(shown.size, panel) {
        if (items.isNotEmpty()) {
            if (listState.layoutInfo.totalItemsCount == 0) listState.scrollToItem(items.lastIndex)
            else listState.animateScrollToItem(items.lastIndex)
        }
    }

    fun canEdit(m: ChatMessage) =
        m.fromMe && !m.deleted && m.sticker == null && m.attachment == null && Instant.now().epochSecond - m.at.epochSecond <= 15 * 60

    fun toggleReaction(m: ChatMessage, emoji: String) {
        val mine = m.reactions.firstOrNull { it.fromMe }?.emoji
        haptics.soft()
        menuMessage = null
        scope.launch {
            try { repo.react(m.id, if (mine == emoji) null else emoji, contactID) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
            reload()
        }
    }

    fun send(text: String, attachment: ChatAttachment?, sticker: String?) {
        val opts = if (msgTTLSet) sendOptions(true, msgTTL) else sendOptions(false)
        msgTTLSet = false
        val t = text.trim()
        if ((t.isEmpty() && attachment == null && sticker == null) || sending) return
        sending = true
        val reply = replyingTo?.id
        if (sticker == null && attachment == null) draft = ""
        replyingTo = null
        haptics.soft()
        scope.launch {
            try { repo.send(t, attachment, sticker, reply, opts, contactID) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { store.showToast(e.message?.takeIf { it.isNotBlank() } ?: "Не удалось отправить", isError = true) }
            finally { sending = false }
            reload()
        }
    }

    fun submit() {
        val t = draft.trim()
        if (t.isEmpty()) return
        val e = editing
        if (e != null) {
            editing = null; draft = ""
            scope.launch {
                try { repo.edit(e.id, t, contactID); haptics.success() }
                catch (ex: CancellationException) { throw ex }
                catch (ex: Exception) { store.showToast(ex.message?.takeIf { it.isNotBlank() } ?: "Не удалось изменить", isError = true) }
                reload()
            }
        } else send(t, null, null)
    }

    fun setBlocked(on: Boolean) {
        haptics.soft()
        store.setBlocked(contactID, on)
        if (on) { panel = null; focusManager.clearFocus() }
        val n = contact?.name ?: ""
        store.showToast(if (on) "$n заблокирован(а)" else "$n разблокирован(а)")
        scope.launch { store.refreshChat() }
    }

    BackHandler(enabled = menuMessage != null) { menuMessage = null }
    BackHandler(enabled = menuMessage == null && panel != null) { panel = null }

    val w0 by animateColorAsState(palette.wallpaper[0], tween(500), label = "w0")
    val w1 by animateColorAsState(palette.wallpaper[1], tween(500), label = "w1")
    val vc = LocalViewConfiguration.current
    val vc350 = remember(vc) { object : ViewConfiguration by vc { override val longPressTimeoutMillis: Long get() = 350L } }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(w0, w1)))) {
        Column(Modifier.fillMaxSize()) {
            TopBar(contact, palette, blocked,
                onBack = { router.pop() },
                onTheme = { showTheme = true },
                onSafety = { router.push(Route.Safety(contactID)) },
                onDisappear = { v -> scope.launch { try { repo.setDisappear(v, contactID); contact = repo.contact(contactID) } catch (e: CancellationException) { throw e } catch (_: Exception) {} } },
                onClear = { confirmClear = true },
                onBlock = { if (blocked) setBlocked(false) else confirmBlock = true },
                onRemove = { confirmRemove = true },
            )

            CompositionLocalProvider(LocalViewConfiguration provides vc350) {
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(), state = listState,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(items, key = { it.key }) { it ->
                        when (it) {
                            Item.Banner -> Banner(contact, palette, Modifier.padding(bottom = 10.dp)) { router.push(Route.Safety(contactID)) }
                            is Item.Day -> DaySeparator(it.at)
                            is Item.System -> SystemRow(it.m, palette)
                            is Item.Msg -> {
                                val m = it.m
                                DustOut(visible = m.id !in dying, modifier = Modifier.padding(top = if (it.gap) 8.dp else 0.dp)) {
                                    MessageRow(
                                        m, palette, it.first, it.last,
                                        onLongPress = { haptics.rigid(); menuMessage = m },
                                        onDoubleTap = { toggleReaction(m, "❤️") },
                                        onReplyTap = { id ->
                                            val idx = items.indexOfFirst { x -> x.key == id }
                                            if (idx >= 0) scope.launch { listState.animateScrollToItem(idx) }
                                        },
                                        onSwipeReply = { replyingTo = m; editing = null; focusInput() },
                                        onShown = {
                                            if (!m.fromMe && m.ttl != null && m.expiresAt == null) {
                                                scope.launch {
                                                    try { repo.messageShown(listOf(m.id), contactID) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
                                                    reload()
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                            Item.End -> Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }

            if (blocked) {
                BlockedBar(contact?.name ?: "", palette) { setBlocked(false) }
            } else {
                InputArea(
                    palette = palette, contact = contact, draft = draft, onDraft = { draft = it },
                    editing = editing, replyingTo = replyingTo, panel = panel, focused = focused,
                    msgTTLSet = msgTTLSet, effectiveTTL = effectiveTTL, focusRequester = focusRequester,
                    onFocus = { f -> focused = f; if (f) panel = null },
                    onCancelEdit = { editing = null; draft = "" }, onCancelReply = { replyingTo = null },
                    onTTLDefault = { msgTTLSet = false }, onTTLPick = { msgTTLSet = true; msgTTL = it },
                    onAttach = { focusManager.clearFocus(); panel = null; showAttach = true },
                    onTogglePanel = {
                        if (panel == null) { focusManager.clearFocus(); panel = Panel.Emoji } else { panel = null; focusInput() }
                        haptics.soft()
                    },
                    onPanelMode = { panel = if (it) Panel.Stickers else Panel.Emoji },
                    onEmoji = { draft += it; haptics.soft() },
                    onBackspace = { if (draft.isNotEmpty()) draft = draft.dropLast(draft.offsetByCodePointsSafe()) },
                    onSticker = { id -> send("", null, id) },
                    onSubmit = { submit() },
                    onHeart = { send("", null, "heart") },
                )
            }
        }

        menuMessage?.let { m ->
            MessageMenu(
                m, palette, canEdit(m),
                onReact = { toggleReaction(m, it) },
                onReply = { replyingTo = m; editing = null; focusInput() },
                onCopy = { com.anasjumabay.lokey.core.secure.ClipboardGuard.copySensitive(ctx, "message", m.text); haptics.success(); store.showToast("Скопировано") },
                onEdit = { editing = m; replyingTo = null; draft = m.text; panel = null; focusInput() },
                onInfo = { infoMessage = m },
                onDelete = { deleteTarget = m },
                onClose = { menuMessage = null },
            )
        }
    }

    if (showAttach) {
        ChatAttachSheet(contact?.disappearAfter, onSend = { att, opts ->
            val reply = replyingTo?.id
            repo.send("", att, null, reply, opts, contactID)
            replyingTo = null
            reload()
        }) { showAttach = false }
    }
    if (showTheme) {
        ChatThemeSheet(palette.id, onPick = { id ->
            scope.launch {
                try { repo.setTheme(id, contactID); contact = repo.contact(contactID); haptics.success() } catch (e: CancellationException) { throw e } catch (_: Exception) {}
            }
        }) { showTheme = false }
    }
    infoMessage?.let { MessageInfoSheet(it, palette, contact?.name ?: "") { infoMessage = null } }

    deleteTarget?.let { m ->
        val actions = buildList {
            add(DialogAction("Удалить у меня", true) {
                scope.launch { try { repo.delete(m.id, false, contactID) } catch (e: CancellationException) { throw e } catch (_: Exception) {}; reload() }
            })
            if (m.fromMe) add(DialogAction("Удалить у всех", true) {
                scope.launch {
                    try { repo.delete(m.id, true, contactID) }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { store.showToast(e.message?.takeIf { it.isNotBlank() } ?: "Не удалось удалить", isError = true) }
                    reload()
                }
            })
        }
        ConfirmDialog(
            "Удалить сообщение?",
            if (m.fromMe) "«Удалить у всех» заменит сообщение у собеседника пометкой об удалении." else "Сообщение исчезнет только на этом телефоне.",
            actions, onDismiss = { deleteTarget = null },
        )
    }
    if (confirmClear) ConfirmDialog(
        "Очистить историю?", "Сообщения удалятся только на этом телефоне.",
        listOf(DialogAction("Очистить у меня", true) { scope.launch { try { repo.clearHistory(contactID) } catch (e: CancellationException) { throw e } catch (_: Exception) {}; messages = emptyList() } }),
        onDismiss = { confirmClear = false },
    )
    if (confirmRemove) ConfirmDialog(
        "Удалить контакт?", "Переписка и ключи этого чата будут стёрты с телефона.",
        listOf(DialogAction("Удалить", true) { scope.launch { try { repo.removeContact(contactID) } catch (e: CancellationException) { throw e } catch (_: Exception) {}; router.pop() } }),
        onDismiss = { confirmRemove = false },
    )
    if (confirmBlock) ConfirmDialog(
        "Заблокировать ${contact?.name ?: ""}?", "Чат исчезнет из списка, писать в него будет нельзя. Контакт не узнает о блокировке. Разблокировать можно в настройках.",
        listOf(DialogAction("Заблокировать", true) { setBlocked(true) }),
        onDismiss = { confirmBlock = false },
    )
}

private fun String.offsetByCodePointsSafe(): Int {
    if (isEmpty()) return 0
    val end = length
    return if (end >= 2 && Character.isLowSurrogate(this[end - 1]) && Character.isHighSurrogate(this[end - 2])) 2 else 1
}

private class DialogAction(val title: String, val destructive: Boolean, val run: () -> Unit)

@Composable
private fun ConfirmDialog(title: String, message: String, actions: List<DialogAction>, onDismiss: () -> Unit) {
    val c = LocalLk.current
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = c.card,
        title = { Text(title, style = lkFont(18, FontWeight.ExtraBold), color = c.text) },
        text = { Text(message, style = lkFont(14, FontWeight.Medium), color = c.text2) },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                actions.forEach { a ->
                    TextButton({ onDismiss(); a.run() }) {
                        Text(a.title, color = if (a.destructive) c.danger else c.accent, style = lkFont(15, FontWeight.Bold))
                    }
                }
                TextButton(onDismiss) { Text("Отмена", color = c.muted, style = lkFont(15, FontWeight.SemiBold)) }
            }
        },
    )
}

// ---------- Шапка ----------

@Composable
private fun TopBar(
    contact: ChatContact?, p: ChatPalette, blocked: Boolean,
    onBack: () -> Unit, onTheme: () -> Unit, onSafety: () -> Unit, onDisappear: (Double?) -> Unit,
    onClear: () -> Unit, onBlock: () -> Unit, onRemove: () -> Unit,
) {
    val c = LocalLk.current
    var menu by remember { mutableStateOf(false) }
    var sub by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().background(c.bg.copy(alpha = 0.6f)).statusBarsPadding().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LkIconButton(Icons.Rounded.ChevronLeft, "Назад", onBack)
        if (contact != null) {
            ChatAvatar(contact.name, 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(contact.name, Modifier.weight(1f, fill = false), style = lkFont(16, FontWeight.ExtraBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (contact.verified) Icon(Icons.Rounded.Verified, null, Modifier.size(14.dp), tint = p.accent)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(if (contact.disappearAfter == null) Icons.Rounded.Lock else Icons.Rounded.Timer, null, Modifier.size(11.dp), tint = p.accent)
                    Text(if (contact.disappearAfter == null) "Защищённый чат" else "Сообщения исчезают", style = lkFont(11, FontWeight.SemiBold), color = p.accent)
                }
            }
        } else Spacer(Modifier.weight(1f))
        Box {
            Box(
                Modifier.size(44.dp).lkPress({ sub = false; menu = true }, 0.9f).clip(CircleShape).background(c.card.copy(alpha = 0.8f)).border(1.dp, c.border, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.MoreHoriz, "Меню чата", Modifier.size(22.dp), tint = c.text) }
            DropdownMenu(menu, { menu = false }, containerColor = c.card2) {
                if (!sub) {
                    MenuItem("Тема чата", Icons.Rounded.Palette) { menu = false; onTheme() }
                    MenuItem("Код безопасности", Icons.Rounded.VerifiedUser) { menu = false; onSafety() }
                    MenuItem("Исчезающие сообщения", Icons.Rounded.Timer, keepOpen = true) { sub = true }
                    MenuItem("Очистить историю", Icons.Rounded.Delete) { menu = false; onClear() }
                    if (blocked) MenuItem("Разблокировать", Icons.Rounded.PanTool) { menu = false; onBlock() }
                    else MenuItem("Заблокировать", Icons.Rounded.PanTool, destructive = true) { menu = false; onBlock() }
                    MenuItem("Удалить контакт", Icons.Rounded.PersonRemove, destructive = true) { menu = false; onRemove() }
                } else {
                    MenuItem("Исчезающие сообщения", Icons.Rounded.Undo, keepOpen = true) { sub = false }
                    DisappearOptions.forEach { o ->
                        val on = contact?.disappearAfter == o.seconds
                        DropdownMenuItem(
                            text = { Text(o.title, style = lkFont(15, if (on) FontWeight.Bold else FontWeight.Medium), color = if (on) c.accent else c.text) },
                            trailingIcon = { if (on) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = c.accent) },
                            onClick = { menu = false; onDisappear(o.seconds) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuItem(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, destructive: Boolean = false, keepOpen: Boolean = false, onClick: () -> Unit) {
    val c = LocalLk.current
    DropdownMenuItem(
        text = { Text(title, style = lkFont(15, FontWeight.Medium), color = if (destructive) c.danger else c.text) },
        leadingIcon = { Icon(icon, null, Modifier.size(18.dp), tint = if (destructive) c.danger else c.text) },
        onClick = onClick,
    )
}

// ---------- Лента ----------

@Composable
private fun Banner(contact: ChatContact?, p: ChatPalette, modifier: Modifier, onSafety: () -> Unit) {
    val c = LocalLk.current
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.accent.copy(alpha = 0.09f)).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.Lock, null, Modifier.size(12.dp), tint = p.accent)
            Text("Сообщения защищены сквозным шифрованием. Прочитать их можете только вы и собеседник.", style = lkFont(12, FontWeight.SemiBold), color = p.accent)
        }
        if (contact != null && !contact.verified) {
            Row(
                Modifier.height(34.dp).lkPress(onSafety, 0.96f).clip(CircleShape).background(c.warn.copy(alpha = 0.1f)).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Rounded.GppMaybe, null, Modifier.size(15.dp), tint = c.warn)
                Text("Контакт не проверен. Сверьте код безопасности", style = lkFont(12, FontWeight.Bold), color = c.warn)
            }
        }
    }
}

@Composable
private fun DaySeparator(at: Instant) {
    val c = LocalLk.current
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
        Text(
            dayLabel(at), Modifier.clip(CircleShape).background(c.ink.copy(alpha = 0.06f)).padding(horizontal = 10.dp, vertical = 4.dp),
            style = lkFont(11, FontWeight.Bold), color = c.muted,
        )
    }
}

@Composable
private fun SystemRow(m: ChatMessage, p: ChatPalette) {
    val sys = m.system
    val text = if (sys is ChatSystemLine.Disappear) {
        if (sys.seconds == null) "Исчезающие сообщения: выкл" else "Исчезающие сообщения: ${disappearTitle(sys.seconds)}"
    } else m.text
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.clip(CircleShape).background(p.accent.copy(alpha = 0.1f)).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(Icons.Rounded.Timer, null, Modifier.size(12.dp), tint = p.accent)
            Text(text, style = lkFont(11, FontWeight.Bold), color = p.accent)
        }
    }
}

@Composable
private fun BlockedBar(name: String, p: ChatPalette, onUnblock: () -> Unit) {
    val c = LocalLk.current
    Column(
        Modifier.fillMaxWidth().background(c.bg.copy(alpha = 0.6f)).navigationBarsPadding().padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Вы заблокировали $name", style = lkFont(14, FontWeight.SemiBold), color = c.text2)
        Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).lkPress(onUnblock, 0.97f), contentAlignment = Alignment.Center) {
            Text("Разблокировать", style = lkFont(15, FontWeight.Bold), color = p.accent)
        }
    }
}

// ---------- Ввод ----------

@Composable
private fun InputArea(
    palette: ChatPalette, contact: ChatContact?, draft: String, onDraft: (String) -> Unit,
    editing: ChatMessage?, replyingTo: ChatMessage?, panel: Panel?, focused: Boolean,
    msgTTLSet: Boolean, effectiveTTL: Double?, focusRequester: FocusRequester,
    onFocus: (Boolean) -> Unit, onCancelEdit: () -> Unit, onCancelReply: () -> Unit,
    onTTLDefault: () -> Unit, onTTLPick: (Double?) -> Unit,
    onAttach: () -> Unit, onTogglePanel: () -> Unit, onPanelMode: (Boolean) -> Unit,
    onEmoji: (String) -> Unit, onBackspace: () -> Unit, onSticker: (String) -> Unit, onSubmit: () -> Unit, onHeart: () -> Unit,
) {
    val c = LocalLk.current
    val p = palette
    val can = draft.isNotBlank()
    Column(Modifier.fillMaxWidth().background(c.bg.copy(alpha = 0.85f)).imePadding().navigationBarsPadding()) {
        AnimatedVisibility(editing != null || replyingTo != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            val e = editing
            val r = replyingTo
            if (e != null) ContextBar(Icons.Rounded.Edit, "Изменение сообщения", e.text, p, onCancelEdit)
            else if (r != null) ContextBar(
                Icons.AutoMirrored.Rounded.Reply, if (r.fromMe) "Ответ себе" else "Ответ ${contact?.name ?: ""}", replyPreview(r), p, onCancelReply,
            )
        }
        val showChip = editing == null && contact != null && (focused || draft.isNotEmpty() || msgTTLSet || effectiveTTL != null)
        AnimatedVisibility(showChip, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            TtlChip(effectiveTTL, p, onTTLDefault, onTTLPick)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.size(42.dp).lkPress(onAttach, 0.88f).clip(CircleShape).background(p.mineBrush),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Add, "Прикрепить файл из кейса", Modifier.size(22.dp), tint = p.onMine) }
            val shape = RoundedCornerShape(22.dp)
            Row(
                Modifier.weight(1f).clip(shape).background(c.ink.copy(alpha = 0.07f))
                    .border(1.2.dp, if (focused) p.accent.copy(alpha = 0.6f) else c.ink.copy(alpha = 0.08f), shape),
                verticalAlignment = Alignment.Bottom,
            ) {
                Box(Modifier.weight(1f).padding(start = 16.dp, top = 11.dp, bottom = 11.dp)) {
                    BasicTextField(
                        draft, onDraft, Modifier.fillMaxWidth().focusRequester(focusRequester).onFocusChanged { onFocus(it.isFocused) }, maxLines = 5,
                        textStyle = lkFont(16, FontWeight.Medium).copy(color = c.text), cursorBrush = SolidColor(p.accent),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        decorationBox = { inner -> if (draft.isEmpty()) Text("Сообщение", style = lkFont(16, FontWeight.Medium), color = c.muted); inner() },
                    )
                }
                Box(Modifier.size(42.dp).lkPress(onTogglePanel, 0.9f, haptic = false), contentAlignment = Alignment.Center) {
                    Icon(
                        if (panel == null) Icons.Rounded.SentimentSatisfied else Icons.Rounded.Keyboard, "Эмодзи и стикеры",
                        Modifier.size(24.dp), tint = if (panel == null) c.muted else p.accent,
                    )
                }
            }
            Box(
                Modifier.size(44.dp).lkPress({ if (can) onSubmit() else if (editing != null) onSubmit() else onHeart() }, 0.86f)
                    .clip(CircleShape).then(if (can) Modifier.background(p.mineBrush) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                if (can || editing != null) Icon(if (editing != null) Icons.Rounded.Check else Icons.Rounded.ArrowUpward, if (can) "Отправить" else "Отправить сердце", Modifier.size(22.dp), tint = p.onMine)
                else Text("❤️", fontSize = 24.sp)
            }
        }
        AnimatedVisibility(panel != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            EmojiPanel(
                stickers = panel == Panel.Stickers, accent = p.accent, onModeChange = onPanelMode,
                onEmoji = onEmoji, onBackspace = onBackspace, onSticker = onSticker, modifier = Modifier.height(300.dp),
            )
        }
    }
}

private fun replyPreview(m: ChatMessage): String = when {
    m.deleted -> "Сообщение удалено"
    m.sticker != null -> "Стикер"
    m.attachment != null -> "📎 " + m.attachment!!.name
    else -> m.text
}

@Composable
private fun ContextBar(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String, p: ChatPalette, onClose: () -> Unit) {
    val c = LocalLk.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(3.dp, 34.dp).clip(RoundedCornerShape(2.dp)).background(p.accent))
        Icon(icon, null, Modifier.size(20.dp), tint = p.accent)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = lkFont(12, FontWeight.ExtraBold), color = p.accent)
            Text(text, style = lkFont(13, FontWeight.Medium), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(40.dp).lkPress(onClose, 0.9f, haptic = false), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, "Отменить", Modifier.size(22.dp), tint = c.muted)
        }
    }
}

@Composable
private fun TtlChip(effectiveTTL: Double?, p: ChatPalette, onDefault: () -> Unit, onPick: (Double?) -> Unit) {
    val c = LocalLk.current
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Box {
            Box(Modifier.heightIn(min = 44.dp).clickable(remember { MutableInteractionSource() }, null) { menu = true }, contentAlignment = Alignment.CenterStart) {
                Row(
                    Modifier.height(30.dp).clip(CircleShape)
                        .background(if (effectiveTTL == null) c.ink.copy(alpha = 0.07f) else p.accent.copy(alpha = 0.14f)).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(Icons.Rounded.Timer, null, Modifier.size(13.dp), tint = if (effectiveTTL == null) c.muted else p.accent)
                    Text("Таймер: ${disappearTitle(effectiveTTL)}", style = lkFont(12, FontWeight.Bold), color = if (effectiveTTL == null) c.muted else p.accent)
                }
            }
            DropdownMenu(menu, { menu = false }, containerColor = c.card2) {
                DropdownMenuItem(
                    text = { Text("Как в чате", style = lkFont(15, FontWeight.Medium), color = c.text) },
                    leadingIcon = { Icon(Icons.Rounded.Undo, null, Modifier.size(18.dp), tint = c.text) },
                    onClick = { menu = false; onDefault() },
                )
                DisappearOptions.forEach { o ->
                    DropdownMenuItem(text = { Text(o.title, style = lkFont(15, FontWeight.Medium), color = c.text) }, onClick = { menu = false; onPick(o.seconds) })
                }
            }
        }
    }
}
