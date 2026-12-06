package com.anasjumabay.lokey.ui.screens.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anasjumabay.lokey.domain.ChatThread
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.components.lkPress
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.nav.Route
import com.anasjumabay.lokey.ui.theme.LkMotion
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Кнопка «Защищённый чат» в шапке главной с бейджем непрочитанных (iOS HomeView). */
@Composable
fun ChatHeaderButton() {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val router = LocalRouter.current
    val unread by store.chatUnread.collectAsState()
    Box {
        Box(
            Modifier.size(44.dp).lkPress({ router.push(Route.Chats) }, 0.9f).clip(CircleShape).background(c.card).border(1.dp, c.border, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Forum, "Защищённый чат", Modifier.size(20.dp), tint = c.text) }
        AnimatedVisibility(
            unread > 0, Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp),
            enter = scaleIn(LkMotion.spring()) + fadeIn(), exit = scaleOut() + fadeOut(),
        ) {
            Box(
                Modifier.clip(CircleShape).background(c.accent).widthIn(min = 18.dp).heightIn(min = 18.dp).padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center,
            ) { Text("$unread", style = lkFont(10, FontWeight.ExtraBold), color = c.bg) }
        }
    }
}

/** Карточка «Сообщения» на главной: аватары собеседников, непрочитанные и последняя реплика. */
@Composable
fun ChatStripCard() {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val repo = LocalChatRepository.current
    val router = LocalRouter.current
    val unread by store.chatUnread.collectAsState()
    var threads by remember { mutableStateOf<List<ChatThread>>(emptyList()) }

    LaunchedEffect(Unit) {
        while (true) {
            try {
                val blocked = store.blockedContactIDs.value
                val t = repo.threads().filter { it.contact.id !in blocked }
                if (t != threads) threads = t
            } catch (e: CancellationException) { throw e } catch (_: Exception) {}
            delay(2000)
        }
    }

    val subtitle = run {
        val t = threads.firstOrNull { it.unread > 0 } ?: threads.firstOrNull()
        val l = t?.last
        if (t != null && l != null) {
            val body = when {
                l.deleted -> "Сообщение удалено"
                l.sticker != null -> "Стикер"
                l.attachment != null -> "📎 " + l.attachment.name
                else -> l.text
            }
            t.contact.name + ": " + body
        } else if (threads.isEmpty()) "Защищённый чат. Добавьте первого собеседника" else "Защищённый чат"
    }

    Row(
        Modifier.fillMaxWidth().lkPress({ router.push(Route.Chats) }, 0.98f)
            .lkCard(22.dp, stroke = if (unread > 0) c.accent.copy(alpha = 0.45f) else c.borderSoft)
            .heightIn(min = 66.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (threads.isEmpty()) {
            Box(Modifier.size(46.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Forum, null, Modifier.size(20.dp), tint = c.accent)
            }
        } else {
            val shown = threads.take(3)
            Box(Modifier.size(width = (40 + (shown.size - 1) * 24).dp, height = 44.dp)) {
                shown.forEachIndexed { i, t ->
                    ChatAvatar(
                        t.contact.name, 40.dp,
                        Modifier.offset(x = (i * 24).dp).align(Alignment.CenterStart).border(2.5.dp, c.card, CircleShape),
                    )
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Сообщения", style = lkFont(16f, FontWeight.ExtraBold, (-0.2).sp), color = c.text)
            Text(subtitle, style = lkFont(13, FontWeight.Medium), color = if (unread > 0) c.text2 else c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (unread > 0) {
            Box(
                Modifier.shadow(5.dp, CircleShape, ambientColor = c.accent, spotColor = c.accent).clip(CircleShape).background(c.accent)
                    .widthIn(min = 24.dp).heightIn(min = 24.dp).padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) { Text("$unread", style = lkFont(12, FontWeight.ExtraBold), color = c.bg) }
        } else {
            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(16.dp), tint = c.muted)
        }
    }
}
