package com.anasjumabay.lokey.ui.screens.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anasjumabay.lokey.domain.ChatThread
import com.anasjumabay.lokey.ui.components.LkChip
import com.anasjumabay.lokey.ui.components.LkIconButton
import com.anasjumabay.lokey.ui.components.PrimaryButton
import com.anasjumabay.lokey.ui.components.SkeletonRows
import com.anasjumabay.lokey.ui.components.lkPress
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.nav.Route
import com.anasjumabay.lokey.ui.theme.LkMotion
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkFont
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class ChatFilter(val title: String) { All("Все"), Unread("Непрочитанные"), Verified("Проверенные") }

/** Строка превью последнего сообщения (общая для списка и главного экрана). */
internal fun threadPreview(t: ChatThread): String {
    val l = t.last ?: return "Нажмите, чтобы написать"
    val st = ChatSticker.by(l.sticker)
    val body = when {
        l.deleted -> "Сообщение удалено"
        st != null -> st.emoji + " Стикер"
        l.attachment != null -> "📎 " + l.attachment!!.name
        else -> l.text
    }
    return (if (l.fromMe) "Вы: " else "") + body
}

/** Список чатов (iOS ChatListView). */
@Composable
fun ChatListScreen() {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val repo = LocalChatRepository.current
    val router = LocalRouter.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    val unreadTotal by store.chatUnread.collectAsState()

    var threads by remember { mutableStateOf<List<ChatThread>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(ChatFilter.All) }
    var removeTarget by remember { mutableStateOf<ChatThread?>(null) }
    var searchFocused by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            try {
                store.refreshChat()
                val blocked = store.blockedContactIDs.value
                threads = repo.threads().filter { it.contact.id !in blocked }
                loaded = true
            } catch (e: CancellationException) { throw e } catch (_: Exception) { loaded = true }
            delay(1500)
        }
    }

    val q = query.trim()
    val filtered = threads.filter { t ->
        val okFilter = when (filter) {
            ChatFilter.All -> true
            ChatFilter.Unread -> t.unread > 0
            ChatFilter.Verified -> t.contact.verified
        }
        okFilter && (q.isEmpty() || t.contact.name.contains(q, true) || (t.last?.text ?: "").contains(q, true))
    }

    Column(Modifier.lkScreen().statusBarsPadding()) {
        // Шапка
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LkIconButton(Icons.Rounded.ChevronLeft, "Назад", { router.pop() })
            Text("Сообщения", style = lkFont(26f, FontWeight.ExtraBold, (-0.7).sp), color = c.text)
            AnimatedVisibility(unreadTotal > 0, enter = scaleIn(LkMotion.spring()) + fadeIn(), exit = scaleOut() + fadeOut()) {
                Box(
                    Modifier.clip(CircleShape).background(c.accent).widthIn(min = 24.dp).heightIn(min = 24.dp).padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("$unreadTotal", style = lkFont(13, FontWeight.ExtraBold), color = c.bg) }
            }
            Spacer(Modifier.weight(1f))
            LkIconButton(Icons.Rounded.Edit, "Добавить контакт", { router.push(Route.AddContact) })
        }

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 40.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Поиск
            Row(
                Modifier.fillMaxWidth().height(44.dp).clip(CircleShape).background(c.ink.copy(alpha = 0.07f))
                    .border(1.5.dp, if (searchFocused) c.accent.copy(alpha = 0.6f) else Color.Transparent, CircleShape)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), tint = if (searchFocused) c.accent else c.muted)
                Box(Modifier.weight(1f)) {
                    BasicTextField(
                        query, { query = it }, Modifier.fillMaxWidth().onFocusChanged { searchFocused = it.isFocused }, singleLine = true,
                        textStyle = lkFont(16, FontWeight.Medium).copy(color = c.text),
                        cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                        decorationBox = { inner -> if (query.isEmpty()) Text("Поиск", style = lkFont(16, FontWeight.Medium), color = c.muted); inner() },
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        Icons.Rounded.Cancel, "Очистить",
                        Modifier.size(24.dp).clickable(remember { MutableInteractionSource() }, null) { query = "" }, tint = c.muted,
                    )
                }
            }

            if (threads.isNotEmpty() && query.isEmpty()) ContactsStrip(threads, onAdd = { router.push(Route.AddContact) }) { router.push(Route.Chat(it)) }

            if (threads.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChatFilter.entries.forEach { f ->
                        val n = if (f == ChatFilter.Unread) threads.count { it.unread > 0 } else 0
                        LkChip(f.title, filter == f, { filter = f; haptics.soft() }, count = if (n > 0) n else null)
                    }
                }
            }

            when {
                !loaded -> SkeletonRows(Modifier.padding(horizontal = 0.dp), count = 4, height = 70.dp)
                threads.isEmpty() -> EmptyChats { router.push(Route.AddContact) }
                filtered.isEmpty() -> Text(
                    if (query.isEmpty()) "В этой категории пока пусто." else "Ничего не найдено",
                    Modifier.fillMaxWidth().padding(top = 30.dp), style = lkFont(14, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center,
                )
                else -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    filtered.forEach { t ->
                        key(t.contact.id) {
                            ThreadRow(
                                t,
                                onOpen = { router.push(Route.Chat(t.contact.id)) },
                                onPin = { scope.launch { try { repo.setPinned(!t.contact.pinned, t.contact.id) } catch (e: CancellationException) { throw e } catch (_: Exception) {} } },
                                onSafety = { router.push(Route.Safety(t.contact.id)) },
                                onRemove = { removeTarget = t },
                            )
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Lock, null, Modifier.size(12.dp), tint = c.muted)
                Text("Все чаты защищены сквозным шифрованием", style = lkFont(12, FontWeight.SemiBold), color = c.muted)
            }
        }
    }

    removeTarget?.let { t ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            containerColor = c.card,
            title = { Text("Удалить чат?", style = lkFont(18, FontWeight.ExtraBold), color = c.text) },
            text = { Text("Переписка и ключи этого чата будут стёрты с телефона.", style = lkFont(14, FontWeight.Medium), color = c.text2) },
            confirmButton = {
                TextButton({
                    removeTarget = null
                    scope.launch { try { repo.removeContact(t.contact.id); haptics.warning() } catch (e: CancellationException) { throw e } catch (_: Exception) {} }
                }) { Text("Удалить чат с ${t.contact.name}", color = c.danger, style = lkFont(15, FontWeight.Bold)) }
            },
            dismissButton = { TextButton({ removeTarget = null }) { Text("Отмена", color = c.muted, style = lkFont(15, FontWeight.SemiBold)) } },
        )
    }
}

@Composable
private fun ContactsStrip(threads: List<ChatThread>, onAdd: () -> Unit, onOpen: (String) -> Unit) {
    val c = LocalLk.current
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 2.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.lkPress(onAdd, 0.92f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier.size(64.dp).drawBehind {
                    drawCircle(
                        c.accent.copy(alpha = 0.5f),
                        style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))),
                        radius = size.minDimension / 2 - 1.dp.toPx(),
                    )
                },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Add, null, Modifier.size(24.dp), tint = c.accent) }
            Text("Новый", style = lkFont(11, FontWeight.SemiBold), color = c.muted)
        }
        threads.forEach { t ->
            val unread = t.unread > 0
            Column(Modifier.lkPress({ onOpen(t.contact.id) }, 0.92f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                    ChatAvatar(t.contact.name, 58.dp)
                    Box(
                        Modifier.size(64.dp).border(
                            2.5.dp,
                            if (unread) Brush.linearGradient(listOf(c.accent, c.purple)) else SolidColor(c.ink.copy(alpha = 0.1f)),
                            CircleShape,
                        ),
                    )
                    if (t.contact.verified) {
                        Icon(
                            Icons.Rounded.Verified, null,
                            Modifier.align(Alignment.BottomEnd).size(16.dp).background(c.bg, CircleShape), tint = c.accent,
                        )
                    }
                }
                Text(
                    t.contact.name, Modifier.width(70.dp), style = lkFont(11, if (unread) FontWeight.Bold else FontWeight.SemiBold),
                    color = if (unread) c.text else c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ThreadRow(t: ChatThread, onOpen: () -> Unit, onPin: () -> Unit, onSafety: () -> Unit, onRemove: () -> Unit) {
    val c = LocalLk.current
    val unread = t.unread > 0
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 72.dp).lkPress(onOpen, 0.98f, onLongClick = { menu = true })
                .padding(vertical = 10.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ChatAvatar(t.contact.name, 56.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        t.contact.name, Modifier.weight(1f, fill = false), style = lkFont(16, if (unread) FontWeight.ExtraBold else FontWeight.Bold),
                        color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (t.contact.verified) Icon(Icons.Rounded.Verified, null, Modifier.size(14.dp), tint = c.accent)
                    if (t.contact.pinned) Icon(Icons.Rounded.PushPin, null, Modifier.size(12.dp), tint = c.muted)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        threadPreview(t), Modifier.weight(1f, fill = false), style = lkFont(14, if (unread) FontWeight.SemiBold else FontWeight.Medium),
                        color = if (unread) c.text else c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    t.last?.let { Text("· " + listTime(it.at), style = lkFont(13, FontWeight.Medium), color = c.muted, maxLines = 1, softWrap = false) }
                }
            }
            if (unread) {
                Box(Modifier.size(11.dp).shadow(4.dp, CircleShape, ambientColor = c.accent, spotColor = c.accent).clip(CircleShape).background(c.accent))
            } else if (t.last?.fromMe == true) {
                Icon(Icons.Rounded.Send, null, Modifier.size(14.dp), tint = c.muted)
            }
        }
        DropdownMenu(menu, { menu = false }, containerColor = c.card2) {
            DropdownMenuItem(
                text = { Text(if (t.contact.pinned) "Открепить" else "Закрепить", style = lkFont(15, FontWeight.Medium), color = c.text) },
                leadingIcon = { Icon(Icons.Rounded.PushPin, null, Modifier.size(18.dp), tint = c.text) },
                onClick = { menu = false; onPin() },
            )
            DropdownMenuItem(
                text = { Text("Код безопасности", style = lkFont(15, FontWeight.Medium), color = c.text) },
                leadingIcon = { Icon(Icons.Rounded.VerifiedUser, null, Modifier.size(18.dp), tint = c.text) },
                onClick = { menu = false; onSafety() },
            )
            DropdownMenuItem(
                text = { Text("Удалить чат", style = lkFont(15, FontWeight.Medium), color = c.danger) },
                leadingIcon = { Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp), tint = c.danger) },
                onClick = { menu = false; onRemove() },
            )
        }
    }
}

@Composable
private fun EmptyChats(onAdd: () -> Unit) {
    val c = LocalLk.current
    val reduce = LocalReduceMotion.current
    val dy = if (reduce) 0f else {
        val t = rememberInfiniteTransition(label = "empty")
        val v by t.animateFloat(0f, -6f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "dy")
        v
    }
    Column(Modifier.fillMaxWidth().padding(top = 36.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(110.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Forum, null, Modifier.size(38.dp).offset(y = dy.dp), tint = c.accent)
        }
        Text("Пока нет чатов", style = lkFont(20, FontWeight.ExtraBold), color = c.text)
        Text(
            "Добавьте собеседника: покажите ему свой QR-код или отсканируйте его код. Так никто посторонний не окажется в чате.",
            Modifier.padding(horizontal = 12.dp), style = lkFont(14, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center,
        )
        PrimaryButton("Добавить контакт", onAdd, Modifier.padding(top = 6.dp))
    }
}
