package com.anasjumabay.lokey.ui.screens.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.core.shared.SharedCaseService
import com.anasjumabay.lokey.core.shared.SharedInvite
import com.anasjumabay.lokey.core.shared.SharedMemberStatus
import com.anasjumabay.lokey.core.shared.SharedModule
import com.anasjumabay.lokey.ui.components.LkTopBar
import com.anasjumabay.lokey.ui.components.PrimaryButton
import com.anasjumabay.lokey.ui.components.SecondaryButton
import com.anasjumabay.lokey.ui.components.SkeletonRows
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.components.lkPress
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRepository
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.nav.Route
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private data class SharedRow(val id: String, val name: String, val count: Int)

/** Входящие приглашения и мои общие кейсы (iOS SharedCasesView). */
@Composable
fun SharedCasesScreen() {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val repo = LocalRepository.current
    val router = LocalRouter.current
    val scope = rememberCoroutineScope()
    val svc: SharedCaseService = remember { SharedModule.service }

    var invites by remember { mutableStateOf<List<SharedInvite>>(emptyList()) }
    var rows by remember { mutableStateOf<List<SharedRow>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<Set<String>>(emptySet()) }
    var error by remember { mutableStateOf<String?>(null) }

    suspend fun reload() {
        val inv = try { svc.pendingInvites() } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
        val cases = try { repo.listCases() } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
        val ids = cases.map { it.id }.toMutableList()
        for (j in svc.joinedCaseIds()) if (j !in ids) ids.add(j)
        val out = ArrayList<SharedRow>()
        for (id in ids) {
            val m = try { svc.members(id) } catch (e: CancellationException) { throw e } catch (_: Exception) { continue }
            if (!svc.isShared(id)) continue
            out.add(SharedRow(id, cases.firstOrNull { it.id == id }?.name ?: "Общий кейс", m.count { it.status != SharedMemberStatus.Revoked }))
        }
        invites = inv; rows = out; loaded = true
    }
    LaunchedEffect(Unit) { reload() }

    fun act(inv: SharedInvite, accept: Boolean) {
        busy = busy + inv.id
        scope.launch {
            try {
                if (accept) svc.accept(inv.id) else svc.decline(inv.id)
                invites = invites.filter { it.id != inv.id }
                store.showToast(if (accept) "Вы в кейсе" else "Приглашение скрыто")
                reload()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message; store.showToast(e.message ?: "Что-то пошло не так", isError = true) }
            busy = busy - inv.id
        }
    }

    Column(Modifier.lkScreen().statusBarsPadding()) {
        LkTopBar(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp), title = "Общие кейсы", subtitle = "Для двоих", onBack = { router.pop() })
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            error?.let {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Warning, null, Modifier.size(14.dp), tint = c.danger)
                    Text(it, style = lkFont(13, FontWeight.SemiBold), color = c.danger)
                }
            }
            if (!loaded) SkeletonRows(count = 3, height = 80.dp)
            else {
                Section("Приглашения") {
                    if (invites.isEmpty()) Hint("Новых приглашений нет.")
                    invites.forEach { inv -> InviteCard(inv, busy = inv.id in busy, onAccept = { act(inv, true) }, onDecline = { act(inv, false) }) }
                }
                Section("Мои общие кейсы") {
                    if (rows.isEmpty()) Hint("Пока нет. Откройте кейс и выберите «Поделиться кейсом».")
                    rows.forEach { r ->
                        Row(
                            Modifier.fillMaxWidth().lkPress({ router.push(Route.CaseMembers(r.id)) }, scale = 0.97f).lkCard().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            androidx.compose.foundation.layout.Box(
                                Modifier.size(44.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.12f)), contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Rounded.Group, null, Modifier.size(22.dp), tint = c.accent) }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(r.name, style = lkFont(16, FontWeight.Bold), color = c.text)
                                Text("Участников: ${r.count}", style = lkFont(13, FontWeight.Medium), color = c.muted)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = c.muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    val c = LocalLk.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title.uppercase(), style = lkFont(13, FontWeight.Bold), color = c.muted)
        content()
    }
}

@Composable
private fun Hint(text: String) {
    val c = LocalLk.current
    Text(text, style = lkFont(14, FontWeight.Medium), color = c.muted, modifier = Modifier.fillMaxWidth().lkCard().padding(16.dp))
}

@Composable
private fun InviteCard(inv: SharedInvite, busy: Boolean, onAccept: () -> Unit, onDecline: () -> Unit) {
    val c = LocalLk.current
    Column(Modifier.fillMaxWidth().lkCard().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SharedAvatar(inv.fromName)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(inv.caseName ?: "Общий кейс", style = lkFont(16, FontWeight.Bold), color = c.text)
                Text("От: ${inv.fromName}", style = lkFont(13, FontWeight.Medium), color = c.muted)
            }
        }
        if (!inv.fromVerified) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Shield, null, Modifier.size(14.dp), tint = c.warn)
                Text("Контакт не проверен. Сверьте код безопасности, прежде чем принимать.", style = lkFont(12, FontWeight.SemiBold), color = c.warn)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton("Принять", onAccept, Modifier.weight(1f), enabled = !busy)
            SecondaryButton("Отклонить", onDecline, Modifier.weight(1f), enabled = !busy)
        }
    }
}
