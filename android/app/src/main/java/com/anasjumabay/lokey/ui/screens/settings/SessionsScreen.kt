package com.anasjumabay.lokey.ui.screens.settings

import android.text.format.DateUtils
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
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhoneIphone
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anasjumabay.lokey.domain.DeviceSession
import com.anasjumabay.lokey.domain.VaultError
import com.anasjumabay.lokey.ui.components.LkTopBar
import com.anasjumabay.lokey.ui.components.SecondaryButton
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRepository
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Устройства и сеансы (iOS SessionsView). */
@Composable
fun SessionsScreen() {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val repo = LocalRepository.current
    val router = LocalRouter.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()

    var sessions by remember { mutableStateOf<List<DeviceSession>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var busyID by remember { mutableStateOf<String?>(null) }
    var confirmAll by remember { mutableStateOf(false) }
    var revoking by remember { mutableStateOf<DeviceSession?>(null) }
    val others = sessions.filter { !it.isCurrent }

    fun load() {
        loading = true; loadError = null
        scope.launch {
            try { sessions = repo.listSessions() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { loadError = (e as? VaultError)?.message ?: "Не удалось загрузить устройства" }
            finally { loading = false }
        }
    }
    LaunchedEffect(Unit) { load() }

    Column(Modifier.lkScreen().statusBarsPadding()) {
        LkTopBar(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp), title = "Устройства", onBack = { router.pop() })
        if (loading && sessions.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = c.accent) }
        } else if (loadError != null && sessions.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
                Icon(Icons.Rounded.Warning, null, Modifier.size(34.dp), tint = c.warn)
                Text(loadError!!, style = lkFont(15, FontWeight.Medium), color = c.text2, textAlign = TextAlign.Center)
                SecondaryButton("Повторить", { load() }, Modifier.padding(horizontal = 60.dp))
            }
        } else {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("Здесь все устройства, где выполнен вход в ваш аккаунт. Не узнаёте устройство — завершите сеанс и смените пароль.", style = lkFont(13, FontWeight.Medium), color = c.muted)
                Column(Modifier.fillMaxWidth().lkCard(22.dp).padding(horizontal = 16.dp)) {
                    sessions.forEachIndexed { i, s ->
                        if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.ink.copy(alpha = 0.05f)))
                        SessionRow(s, busy = busyID == s.id, onRevoke = { revoking = s })
                    }
                }
                if (others.isNotEmpty()) {
                    SecondaryButton("Завершить все другие сеансы", { confirmAll = true }, enabled = busyID == null, tint = c.danger)
                }
            }
        }
    }

    if (confirmAll) {
        AlertDialog(
            onDismissRequest = { confirmAll = false }, containerColor = c.card,
            title = { Text("Завершить все другие сеансы?", style = lkFont(18, FontWeight.ExtraBold), color = c.text) },
            text = { Text("На этих устройствах придётся войти заново. Ключи кейсов не затрагиваются.", style = lkFont(14, FontWeight.Medium), color = c.sub) },
            confirmButton = {
                TextButton({
                    confirmAll = false
                    busyID = "all"
                    scope.launch {
                        try {
                            repo.revokeOtherSessions()
                            sessions = sessions.filter { it.isCurrent }
                            haptics.success(); store.showToast("Другие сеансы завершены")
                        } catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
                        finally { busyID = null }
                    }
                }) { Text("Завершить на ${others.size} устр.", color = c.danger, style = lkFont(15, FontWeight.Bold)) }
            },
            dismissButton = { TextButton({ confirmAll = false }) { Text("Отмена", color = c.accent, style = lkFont(15, FontWeight.Bold)) } },
        )
    }
    revoking?.let { s ->
        AlertDialog(
            onDismissRequest = { revoking = null }, containerColor = c.card,
            title = { Text("Завершить сеанс?", style = lkFont(18, FontWeight.ExtraBold), color = c.text) },
            confirmButton = {
                TextButton({
                    revoking = null
                    busyID = s.id
                    scope.launch {
                        try {
                            repo.revokeSession(s.id)
                            sessions = sessions.filter { it.id != s.id }
                            haptics.success(); store.showToast("Сеанс завершён")
                        } catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
                        finally { busyID = null }
                    }
                }) { Text("Завершить «${s.deviceName}»", color = c.danger, style = lkFont(15, FontWeight.Bold)) }
            },
            dismissButton = { TextButton({ revoking = null }) { Text("Отмена", color = c.accent, style = lkFont(15, FontWeight.Bold)) } },
        )
    }
}

@Composable
private fun SessionRow(s: DeviceSession, busy: Boolean, onRevoke: () -> Unit) {
    val c = LocalLk.current
    val icon = when (s.platform) {
        "web" -> Icons.Rounded.Public
        "android" -> Icons.Rounded.PhoneAndroid
        "macos", "windows" -> Icons.Rounded.Computer
        else -> Icons.Rounded.PhoneIphone
    }
    val parts = mutableListOf<String>()
    if (s.isCurrent) parts += "Активен сейчас"
    else parts += "Был(а) " + DateUtils.getRelativeTimeSpanString(s.lastActiveAt.toEpochMilli(), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE)
    s.approxLocation?.let { parts += it }
    s.appVersion?.let { parts += "v$it" }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 66.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val tint = if (s.isCurrent) c.accent else c.text2
        Box(
            Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(if (s.isCurrent) c.accent.copy(alpha = 0.14f) else c.ink.copy(alpha = 0.06f)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, Modifier.size(20.dp), tint = tint) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(s.deviceName, Modifier.weight(1f, fill = false), style = lkFont(15, FontWeight.Bold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (s.isCurrent) {
                    Text(
                        "ЭТО УСТРОЙСТВО", Modifier.clip(CircleShape).background(c.accent.copy(alpha = 0.14f)).padding(horizontal = 6.dp, vertical = 2.dp),
                        style = lkFont(10, FontWeight.ExtraBold).copy(letterSpacing = 0.5.sp), color = c.accent,
                    )
                }
            }
            Text(parts.joinToString(" · "), style = lkFont(12, FontWeight.Medium), color = c.muted, maxLines = 2)
        }
        if (!s.isCurrent) {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = c.accent, strokeWidth = 2.dp)
            else Box(
                Modifier.size(44.dp).clickable(remember { MutableInteractionSource() }, null, onClick = onRevoke),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Logout, "Завершить сеанс ${s.deviceName}", Modifier.size(20.dp), tint = c.danger) }
        }
    }
}
