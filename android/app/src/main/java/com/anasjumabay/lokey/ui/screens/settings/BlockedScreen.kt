package com.anasjumabay.lokey.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.domain.ChatContact
import com.anasjumabay.lokey.ui.components.LkTopBar
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import kotlinx.coroutines.CancellationException

/** Заблокированные в чате. Блокировка на этом устройстве; сервер о ней не знает (iOS BlockedView). */
@Composable
fun BlockedScreen() {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val router = LocalRouter.current
    val haptics = LocalHaptics.current
    val blocked by store.blockedContactIDs.collectAsState()
    var contacts by remember { mutableStateOf<Map<String, ChatContact>>(emptyMap()) }
    var unblockTarget by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(blocked) {
        val map = HashMap<String, ChatContact>()
        for (id in blocked) {
            try { store.chat?.contact(id)?.let { map[id] = it } } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
        contacts = map
    }
    fun name(id: String) = contacts[id]?.name ?: "Удалённый контакт"
    val ids = blocked.sortedWith { a, b -> name(a).compareTo(name(b), ignoreCase = true) }

    Column(Modifier.lkScreen(strength = 0.12f).statusBarsPadding()) {
        LkTopBar(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp), title = "Заблокированные", onBack = { router.pop() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 60.dp)) {
            if (ids.isEmpty()) {
                SettingsEmptyState(
                    Icons.Rounded.PanTool, "Никого нет",
                    "Заблокировать можно в меню чата «⋯». Чат исчезнет из списка, новые сообщения не будут попадать в счётчик. Контакт не узнает о блокировке.",
                )
            } else {
                SettingsFootnote("Чаты с этими контактами скрыты, а их сообщения не попадают в счётчик непрочитанных. Они не узнают о блокировке.")
                Column(Modifier.fillMaxWidth().lkCard(22.dp)) {
                    ids.forEachIndexed { i, id ->
                        if (i > 0) Box(Modifier.padding(start = 78.dp).fillMaxWidth().height(1.dp).background(c.ink.copy(alpha = 0.05f)))
                        val title = name(id)
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Box(Modifier.size(48.dp).clip(CircleShape).background(c.raised), contentAlignment = Alignment.Center) {
                                Text(title.take(1).uppercase(), style = lkFont(18, FontWeight.ExtraBold), color = c.text2)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(title, style = lkFont(16, FontWeight.SemiBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                contacts[id]?.username?.let { Text("@$it", style = lkFont(13, FontWeight.Medium), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                            Box(Modifier.heightIn(min = 44.dp).clickable(remember { MutableInteractionSource() }, null) { unblockTarget = id }, contentAlignment = Alignment.Center) {
                                Text(
                                    "Разблокировать", Modifier.clip(RoundedCornerShape(10.dp)).background(c.accent).heightIn(min = 36.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                                    style = lkFont(14, FontWeight.Bold), color = c.bg,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    unblockTarget?.let { id ->
        AlertDialog(
            onDismissRequest = { unblockTarget = null }, containerColor = c.card,
            title = { Text("Разблокировать ${name(id)}?", style = lkFont(18, FontWeight.ExtraBold), color = c.text) },
            text = { Text("Снова увидите чат и новые сообщения. Он не узнает, что был заблокирован.", style = lkFont(14, FontWeight.Medium), color = c.sub) },
            confirmButton = { TextButton({ unblockTarget = null; haptics.soft(); store.setBlocked(id, false) }) { Text("Разблокировать", color = c.accent, style = lkFont(15, FontWeight.Bold)) } },
            dismissButton = { TextButton({ unblockTarget = null }) { Text("Отмена", color = c.accent, style = lkFont(15, FontWeight.Bold)) } },
        )
    }
}
