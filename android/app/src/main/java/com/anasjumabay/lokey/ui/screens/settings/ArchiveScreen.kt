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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.ui.components.LkTopBar
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.nav.Route
import com.anasjumabay.lokey.ui.screens.home.tint
import com.anasjumabay.lokey.ui.screens.home.vector
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont

/** Архив: кейсы, скрытые с главной. Остаются зашифрованными, их можно открыть или вернуть (iOS ArchiveView). */
@Composable
fun ArchiveScreen() {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val router = LocalRouter.current
    val haptics = LocalHaptics.current
    val all by store.cases.collectAsState()
    val archivedIds by store.archivedCaseIDs.collectAsState()
    val list = all.filter { it.id in archivedIds }.sortedByDescending { it.updatedAt }

    Column(Modifier.lkScreen(strength = 0.12f).statusBarsPadding()) {
        LkTopBar(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp), title = "Архив", onBack = { router.pop() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 60.dp)) {
            if (list.isEmpty()) {
                SettingsEmptyState(
                    Icons.Rounded.Archive, "Архив пуст",
                    "Уберите редкий кейс с главной: удерживайте карточку кейса и выберите «В архив». Он останется зашифрованным.",
                )
            } else {
                SettingsFootnote("Эти кейсы скрыты с главной. Они по-прежнему зашифрованы, их можно открыть или вернуть.")
                Column(Modifier.fillMaxWidth().lkCard(22.dp)) {
                    list.forEachIndexed { i, cs ->
                        if (i > 0) Box(Modifier.padding(start = 74.dp).fillMaxWidth().height(1.dp).background(c.ink.copy(alpha = 0.05f)))
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Row(
                                Modifier.weight(1f).heightIn(min = 56.dp)
                                    .clickable(remember { MutableInteractionSource() }, null) {
                                        router.push(if (cs.isUnlocked) Route.VaultCase(cs.id) else Route.Unlock(cs.id))
                                    },
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                val tint = cs.level.tint(c)
                                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                                    Icon(cs.icon.vector(), null, Modifier.size(20.dp), tint = tint)
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(cs.name, style = lkFont(16, FontWeight.SemiBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Icon(if (cs.isUnlocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock, null, Modifier.size(12.dp), tint = c.muted)
                                        Text("Файлов: ${cs.fileCount}", style = lkFont(13, FontWeight.Medium), color = c.muted)
                                    }
                                }
                            }
                            Box(
                                Modifier.heightIn(min = 44.dp).clickable(remember { MutableInteractionSource() }, null) {
                                    haptics.soft()
                                    store.setArchived(cs.id, false)
                                    store.showToast("«${cs.name}» снова на главной")
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "Вернуть", Modifier.clip(RoundedCornerShape(10.dp)).background(c.raised).heightIn(min = 36.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                                    style = lkFont(14, FontWeight.Bold), color = c.text,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Пояснение под карточкой. */
@Composable
internal fun SettingsFootnote(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 0.dp, bottom = 10.dp), style = lkFont(13, FontWeight.Normal), color = LocalLk.current.muted)
}

/** Пустое состояние вложенного экрана настроек. */
@Composable
internal fun SettingsEmptyState(icon: ImageVector, title: String, text: String) {
    val c = LocalLk.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 60.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(76.dp).clip(RoundedCornerShape(22.dp)).background(c.accent), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(32.dp), tint = c.bg)
        }
        Text(title, style = lkFont(20, FontWeight.ExtraBold), color = c.text)
        Text(text, style = lkFont(14, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center)
    }
}
