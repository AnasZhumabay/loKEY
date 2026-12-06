package com.anasjumabay.lokey.ui.screens.shared

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.core.shared.SharedModule
import com.anasjumabay.lokey.core.shared.SharedRole
import com.anasjumabay.lokey.core.shared.SharedRolePolicy
import com.anasjumabay.lokey.domain.ChatContact
import com.anasjumabay.lokey.ui.components.LkTopBar
import com.anasjumabay.lokey.ui.components.PrimaryButton
import com.anasjumabay.lokey.ui.components.SkeletonRows
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.components.lkPress
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Выбор контакта и роли для общего кейса (iOS ShareCaseSheet). */
@Composable
fun ShareCaseScreen(caseID: String) {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val router = LocalRouter.current
    val scope = rememberCoroutineScope()
    val svc = remember { SharedModule.service }

    var contacts by remember { mutableStateOf<List<ChatContact>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<String?>(null) }
    var role by remember { mutableStateOf(SharedRole.Viewer) }
    var sending by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val contact = contacts.firstOrNull { it.id == selected }

    LaunchedEffect(Unit) {
        contacts = try { store.chat?.threads()?.map { it.contact } ?: emptyList() }
        catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
        loaded = true
    }

    fun send(cn: ChatContact) {
        sending = true; error = null
        scope.launch {
            try {
                svc.invite(caseID, cn.id, role)
                done = true
                store.showToast("Приглашение отправлено")
                delay(900); router.pop()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Что-то пошло не так" }
            sending = false
        }
    }

    Column(Modifier.lkScreen().statusBarsPadding()) {
        LkTopBar(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp), title = "Поделиться кейсом", onBack = { router.pop() })
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Выберите контакт из чата. Ключ кейса оборачивается общим ключом с этим человеком: сервер его не видит.", style = lkFont(14, FontWeight.Medium), color = c.text2)
            if (!loaded) SkeletonRows(count = 3, height = 64.dp)
            else if (contacts.isEmpty()) {
                Text("Контактов пока нет. Добавьте человека в чате через QR при встрече.", style = lkFont(14, FontWeight.Medium), color = c.muted, modifier = Modifier.fillMaxWidth().lkCard().padding(16.dp))
            }
            contacts.forEach { cn ->
                val sel = selected == cn.id
                Row(
                    Modifier.fillMaxWidth().lkPress({ selected = cn.id }, scale = 0.97f).lkCard(stroke = if (sel) c.accent else c.borderSoft).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SharedAvatar(cn.name)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(cn.name, style = lkFont(16, FontWeight.Bold), color = c.text)
                        Text(if (cn.verified) "Проверен" else "Не проверен", style = lkFont(12, FontWeight.SemiBold), color = if (cn.verified) c.accent else c.warn)
                    }
                    Icon(if (sel) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null, tint = if (sel) c.accent else c.muted)
                }
            }
            if (contact != null) {
                if (!contact.verified) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.warn.copy(alpha = 0.1f)).padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.Warning, null, Modifier.size(16.dp), tint = c.warn)
                        Text("Вы не сверяли код безопасности с этим контактом. Если ключ подменён, приглашение получит чужой человек. Сверьте код в чате до отправки.", style = lkFont(13, FontWeight.SemiBold), color = c.warn)
                    }
                }
                // Сегментированный выбор роли
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.raised).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    SharedRolePolicy.assignable.forEach { r ->
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (r == role) c.card2 else androidx.compose.ui.graphics.Color.Transparent)
                                .lkPress({ role = r }, scale = 0.97f).padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text(r.title, style = lkFont(14, FontWeight.Bold), color = if (r == role) c.text else c.muted, textAlign = TextAlign.Center) }
                    }
                }
                Text(
                    if (role == SharedRole.Editor) "Редактор сможет открывать файлы, добавлять, менять и удалять их."
                    else "Просмотр: человек сможет открывать файлы, но не менять. Это правило приложения: уже открытое он может сохранить или сфотографировать.",
                    style = lkFont(13, FontWeight.Medium), color = c.muted,
                )
                error?.let { Text(it, style = lkFont(13, FontWeight.SemiBold), color = c.danger) }
                PrimaryButton(if (done) "Приглашение отправлено" else "Отправить приглашение", { send(contact) }, enabled = !sending && !done, loading = sending)
            }
        }
    }
}
