package com.anasjumabay.lokey.ui.screens.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.core.shared.SharedCaseError
import com.anasjumabay.lokey.core.shared.SharedMember
import com.anasjumabay.lokey.core.shared.SharedMemberStatus
import com.anasjumabay.lokey.core.shared.SharedModule
import com.anasjumabay.lokey.core.shared.SharedRolePolicy
import com.anasjumabay.lokey.ui.components.LkTopBar
import com.anasjumabay.lokey.ui.components.SecondaryButton
import com.anasjumabay.lokey.ui.components.SkeletonRows
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.components.lkPress
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Участники кейса: роли, статусы, отзыв доступа (владелец) или выход (участник) (iOS CaseMembersView). */
@Composable
fun CaseMembersScreen(caseID: String) {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val router = LocalRouter.current
    val scope = rememberCoroutineScope()
    val svc = remember { SharedModule.service }

    var members by remember { mutableStateOf<List<SharedMember>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var revokeTarget by remember { mutableStateOf<SharedMember?>(null) }
    var confirmLeave by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    val me = members.firstOrNull { it.isMe }
    val iAmOwner = me?.let { SharedRolePolicy.canManage(it.role) } ?: true

    suspend fun reload() {
        members = try { svc.members(caseID) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
        loaded = true
    }
    LaunchedEffect(caseID) { reload() }

    Column(Modifier.lkScreen().statusBarsPadding()) {
        LkTopBar(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp), title = "Участники", onBack = { router.pop() })
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!loaded) SkeletonRows(count = 2, height = 70.dp)
            members.forEach { m ->
                val revoked = m.status == SharedMemberStatus.Revoked
                Row(
                    Modifier.fillMaxWidth().alpha(if (revoked) 0.6f else 1f).lkCard().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SharedAvatar(m.name, tint = if (revoked) c.muted else c.accent)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(m.name, style = lkFont(16, FontWeight.Bold), color = c.text)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SharedRoleTag(m.role)
                            Text(m.status.title, style = lkFont(12, FontWeight.SemiBold), color = if (m.status == SharedMemberStatus.Active) c.accent else c.muted)
                        }
                    }
                    if (iAmOwner && !m.isMe && m.role != com.anasjumabay.lokey.core.shared.SharedRole.Owner && !revoked) {
                        Box(Modifier.size(44.dp).lkPress({ revokeTarget = m }, scale = 0.9f), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.PersonRemove, "Отозвать доступ: ${m.name}", tint = c.danger)
                        }
                    }
                }
            }
            note?.let { Text(it, style = lkFont(13, FontWeight.Medium), color = c.warn, modifier = Modifier.fillMaxWidth().lkCard().padding(12.dp)) }
            Text(
                "Отзыв доступа не стирает то, что человек уже видел или скопировал. Если вы отозвали доступ, лучше сменить ключ кейса.",
                style = lkFont(12, FontWeight.Medium), color = c.muted, modifier = Modifier.padding(top = 6.dp),
            )
            if (iAmOwner && members.any { it.status == SharedMemberStatus.Revoked }) {
                SecondaryButton("Сменить ключ кейса", {
                    scope.launch {
                        try { svc.rotateKeyAfterRevoke(caseID) }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { note = "Смена ключа пока недоступна: нужна поддержка сервера. Пока считайте, что отозванный участник мог сохранить копию." }
                    }
                })
            }
            if (!iAmOwner) SecondaryButton("Выйти из кейса", { confirmLeave = true }, Modifier.padding(top = 8.dp), tint = c.danger)
        }
    }

    revokeTarget?.let { t ->
        AlertDialog(
            onDismissRequest = { revokeTarget = null }, containerColor = c.card,
            title = { Text("Отозвать доступ у «${t.name}»?", style = lkFont(18, FontWeight.ExtraBold), color = c.text) },
            text = { Text("Человек не сможет открывать кейс дальше, но то, что он уже видел или скопировал, останется у него. Рекомендуем сменить ключ кейса.", style = lkFont(14, FontWeight.Medium), color = c.sub) },
            confirmButton = {
                TextButton({
                    revokeTarget = null
                    scope.launch {
                        try { svc.revoke(caseID, t.id); store.showToast("Доступ отозван"); reload() }
                        catch (e: CancellationException) { throw e }
                        catch (e: Exception) { store.showToast(e.message ?: "Что-то пошло не так", isError = true) }
                    }
                }) { Text("Отозвать доступ", color = c.danger, style = lkFont(15, FontWeight.Bold)) }
            },
            dismissButton = { TextButton({ revokeTarget = null }) { Text("Отмена", color = c.accent, style = lkFont(15, FontWeight.Bold)) } },
        )
    }
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false }, containerColor = c.card,
            title = { Text("Выйти из кейса?", style = lkFont(18, FontWeight.ExtraBold), color = c.text) },
            confirmButton = {
                TextButton({
                    confirmLeave = false
                    scope.launch {
                        try { svc.leave(caseID); store.showToast("Вы вышли из кейса"); router.pop() }
                        catch (e: CancellationException) { throw e }
                        catch (e: Exception) { store.showToast(e.message ?: "Что-то пошло не так", isError = true) }
                    }
                }) { Text("Выйти", color = c.danger, style = lkFont(15, FontWeight.Bold)) }
            },
            dismissButton = { TextButton({ confirmLeave = false }) { Text("Отмена", color = c.accent, style = lkFont(15, FontWeight.Bold)) } },
        )
    }
}
