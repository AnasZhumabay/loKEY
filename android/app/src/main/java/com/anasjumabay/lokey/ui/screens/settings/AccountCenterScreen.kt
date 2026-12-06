package com.anasjumabay.lokey.ui.screens.settings

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.app.SecurityItem
import com.anasjumabay.lokey.app.applyFix
import com.anasjumabay.lokey.app.securityItems
import com.anasjumabay.lokey.app.securityScore
import com.anasjumabay.lokey.domain.MFAKind
import com.anasjumabay.lokey.domain.MFASetup
import com.anasjumabay.lokey.ui.components.LkTextField
import com.anasjumabay.lokey.ui.components.PrimaryButton
import com.anasjumabay.lokey.ui.components.SecondaryButton
import com.anasjumabay.lokey.ui.components.lkPress
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.nav.Route
import com.anasjumabay.lokey.ui.screens.chat.QrTile
import com.anasjumabay.lokey.ui.theme.LkMotion
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkFont
import com.anasjumabay.lokey.ui.theme.lkMono
import kotlinx.coroutines.launch

/** «Центр аккаунта»: профиль, степень защиты, вход и безопасность, устройства (iOS AccountCenterView). */
@Composable
fun AccountCenterScreen() {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val router = LocalRouter.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()

    val account by store.account.collectAsState()
    val bio by store.biometricsEnabled.collectAsState()
    val keysSaved by store.keysSaved.collectAsState()
    val autoMin by store.autoLockMinutes.collectAsState()
    val hideNames by store.hideNamesInWidgets.collectAsState()
    val items = remember(account, bio, keysSaved, autoMin, hideNames) { store.securityItems }
    val score = remember(items) { store.securityScore }

    var showAccount by remember { mutableStateOf(false) }
    var mfaSetup by remember { mutableStateOf<MFASetup?>(null) }
    var mfaBusy by remember { mutableStateOf(false) }
    var confirmDisableMFA by remember { mutableStateOf(false) }

    val mfaOn = account?.mfaEnabled ?: false
    val backup = account?.backupEmail.orEmpty()

    fun setMFA(on: Boolean) {
        if (mfaBusy) return
        mfaBusy = true
        scope.launch {
            try {
                val setup = store.repo.setMFA(on, MFAKind.Authenticator)
                val fresh = store.repo.restoreSession()
                if (fresh != null) store.updateAccount(fresh) else account?.let { store.updateAccount(it.copy(mfaEnabled = on)) }
                if (on) {
                    if (setup?.otpauthUri != null) mfaSetup = setup else store.showToast("Двухфакторный вход включён")
                } else store.showToast("Двухфакторный вход выключен")
            } catch (e: Exception) {
                store.showError(e)
            } finally { mfaBusy = false }
        }
    }

    fun fix(item: SecurityItem) {
        haptics.success()
        when (item.fix) {
            SecurityItem.Fix.Mfa -> setMFA(true)
            SecurityItem.Fix.BackupEmail -> showAccount = true
            else -> store.applyFix(item.fix)
        }
    }

    SettingsPage("Центр аккаунта") {
        Profile(account?.username ?: "username", account?.email ?: "—", Modifier.lkAppear(0))
        ScoreCard(items, score, Modifier.padding(horizontal = 16.dp).padding(top = 8.dp).lkAppear(1), ::fix)
        Box(Modifier.lkAppear(2)) {
            SettingsSectionView(SettingsSection("login", "Вход и безопасность", listOf(
                SettingsItem("faceid", "Биометрия для кейсов",
                    "Если снять блокировку экрана, Android удалит ключи кейсов с телефона: нужны ключ-файл или 12 слов",
                    checked = bio, onToggle = { store.setBiometricsEnabled(it) }),
                SettingsItem("mfa", "Двухфакторный вход", if (mfaOn) "Authenticator · включено" else "Authenticator или SMS",
                    checked = mfaOn, disabled = mfaBusy, onToggle = { if (it) setMFA(true) else confirmDisableMFA = true }),
                SettingsItem("email", "Запасной email", trailing = backup.ifEmpty { "Не добавлен" },
                    trailingColor = if (backup.isEmpty()) c.warn else c.muted, action = { showAccount = true }),
                SettingsItem("keys", "Ключи и 12 слов сохранены", "Без них доступ не вернуть",
                    checked = keysSaved, onToggle = { store.setKeysSaved(it) }),
            )))
        }
        Box(Modifier.lkAppear(3)) {
            SettingsSectionView(SettingsSection("devices", "Где выполнен вход", listOf(
                SettingsItem("sessions", "Устройства и сеансы", "Завершите сеанс на устройстве, которое не узнаёте",
                    action = { router.push(Route.Sessions) }),
            )))
        }
    }

    if (showAccount) AccountSheet { showAccount = false }
    mfaSetup?.let { MFASetupSheet(it) { mfaSetup = null } }
    if (confirmDisableMFA) {
        AlertDialog(
            onDismissRequest = { confirmDisableMFA = false }, containerColor = c.card,
            title = { Text("Выключить двухфакторный вход?", style = lkFont(18, FontWeight.ExtraBold), color = c.text) },
            confirmButton = { TextButton({ confirmDisableMFA = false; setMFA(false) }) { Text("Выключить", color = c.danger, style = lkFont(15, FontWeight.Bold)) } },
            dismissButton = { TextButton({ confirmDisableMFA = false }) { Text("Отмена", color = c.accent, style = lkFont(15, FontWeight.Bold)) } },
        )
    }
}

@Composable
private fun Profile(name: String, email: String, modifier: Modifier) {
    val c = LocalLk.current
    Column(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(86.dp).drawBehind {
                drawCircle(Brush.sweepGradient(listOf(c.accent, c.purple, c.accent)), radius = size.minDimension / 2 - 1.25.dp.toPx(), style = Stroke(2.5.dp.toPx()))
            },
            contentAlignment = Alignment.Center,
        ) { Avatar(name, 74) }
        Text("@$name", style = lkFont(20, FontWeight.ExtraBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(email, style = lkFont(14, FontWeight.Medium), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun iconFor(item: SecurityItem): ImageVector = when (item.fix) {
    SecurityItem.Fix.Biometrics -> Icons.Rounded.Fingerprint
    SecurityItem.Fix.Mfa -> Icons.Rounded.VerifiedUser
    SecurityItem.Fix.BackupEmail -> Icons.Rounded.Email
    SecurityItem.Fix.AutoLock -> Icons.Rounded.Timer
    SecurityItem.Fix.KeysSaved -> Icons.Rounded.Key
    SecurityItem.Fix.HideNames -> Icons.Rounded.VisibilityOff
}

@Composable
private fun ScoreCard(items: List<SecurityItem>, score: Float, modifier: Modifier, onFix: (SecurityItem) -> Unit) {
    val c = LocalLk.current
    val reduce = LocalReduceMotion.current
    val color = scoreColor(score)
    val done = items.count { it.done }
    val todo = items.filter { !it.done }
    val verdict = if (score >= 1f) "Защита на максимуме" else if (score >= 0.8f) "Защита хорошая" else if (score >= 0.5f) "Можно лучше" else "Защита слабая"
    // кольцо заполняется при появлении экрана (как ringIn на iOS), дальше следует за счётом
    val ringIn = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduce) { kotlinx.coroutines.delay(250); ringIn.animateTo(1f, tween(1100)) } }
    val animScore by animateFloatAsState(score, LkMotion.spring(), label = "score")
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(c.card, shape).border(1.dp, color.copy(alpha = 0.28f), shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(
                Modifier.size(74.dp).drawBehind {
                    val w = 7.dp.toPx()
                    drawCircle(c.ink.copy(alpha = 0.08f), radius = size.minDimension / 2 - w / 2, style = Stroke(w))
                    drawArc(Brush.sweepGradient(listOf(color.copy(alpha = 0.5f), color)), -90f, 360f * animScore * ringIn.value, false,
                        topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
                },
                contentAlignment = Alignment.Center,
            ) { Text("${(score * 100).toInt()}", style = lkFont(22, FontWeight.ExtraBold), color = c.text) }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(verdict, style = lkFont(18, FontWeight.ExtraBold), color = color)
                Text("Выполнено $done из ${items.size}", style = lkFont(13, FontWeight.Medium), color = c.muted)
            }
        }
        if (todo.isEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Verified, null, Modifier.size(16.dp), tint = c.accent)
                Text("Всё настроено. Так держать!", style = lkFont(13, FontWeight.Bold), color = c.accent)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { item ->
                    // скрытые пункты уезжают вправо (как transition на iOS); показываем максимум три
                    val visible = !item.done && todo.indexOf(item) in 0..2
                    AnimatedVisibility(visible, enter = fadeIn(), exit = slideOutHorizontally { it } + fadeOut()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(30.dp).clip(CircleShape).background(c.warn.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                                Icon(iconFor(item), null, Modifier.size(15.dp), tint = c.warn)
                            }
                            Text(item.title, Modifier.weight(1f), style = lkFont(13, FontWeight.SemiBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Box(
                                Modifier.height(30.dp).lkPress({ onFix(item) }, 0.9f).clip(CircleShape).background(c.accent).padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) { Text("Включить", style = lkFont(12, FontWeight.ExtraBold), color = c.bg) }
                        }
                    }
                }
            }
        }
    }
}

/** Аккаунт: запасной email. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountSheet(onDismiss: () -> Unit) {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val scope = rememberCoroutineScope()
    val account by store.account.collectAsState()
    var email by remember { mutableStateOf(account?.backupEmail.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    fun save() {
        val v = email.trim()
        if (v.isNotEmpty() && !Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}$").matches(v)) { error = "Введите корректный email"; return }
        saving = true
        scope.launch {
            try {
                val acc = store.repo.updateBackupEmail(v.ifEmpty { null })
                store.updateAccount(acc)
                store.showToast(if (v.isEmpty()) "Запасной email удалён" else "Запасной email сохранён")
                onDismiss()
            } catch (e: Exception) { store.showError(e) } finally { saving = false }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.card, contentColor = c.text) {
        Column(
            Modifier.fillMaxWidth().imePadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("@${account?.username.orEmpty()}", style = lkFont(24, FontWeight.ExtraBold), color = c.text)
                Text(account?.email.orEmpty(), style = lkFont(14, FontWeight.Medium), color = c.muted)
            }
            LkTextField("Запасной email", email, { email = it; error = null }, placeholder = "name@example.com", error = error,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            Text("Нужен, чтобы вернуть доступ к аккаунту. Оставьте поле пустым, чтобы удалить запасной email.", style = lkFont(13, FontWeight.Medium), color = c.muted)
            PrimaryButton("Сохранить", ::save, Modifier.fillMaxWidth(), enabled = !saving, loading = saving)
            SecondaryButton("Отмена", onDismiss, Modifier.fillMaxWidth())
        }
    }
}

/** 2FA: QR-код и ключ для ручного ввода. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MFASetupSheet(setup: MFASetup, onDismiss: () -> Unit) {
    val c = LocalLk.current
    val uri = setup.otpauthUri
    val secret = remember(uri) { uri?.let { runCatching { Uri.parse(it).getQueryParameter("secret") }.getOrNull() } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.card, contentColor = c.text) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Двухфакторный вход", style = lkFont(24, FontWeight.ExtraBold), color = c.text)
            Text("Отсканируйте код в Google Authenticator или другом приложении.", style = lkFont(14, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center)
            if (uri != null) QrTile(uri, 220.dp, 14.dp, 20.dp)
            if (secret != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("ИЛИ ВВЕДИТЕ КЛЮЧ ВРУЧНУЮ", style = lkFont(11, FontWeight.ExtraBold), color = c.muted)
                    SelectionContainer { Text(secret, style = lkMono(15, FontWeight.SemiBold), color = c.text, textAlign = TextAlign.Center) }
                }
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.warn.copy(alpha = 0.1f)).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.WarningAmber, null, Modifier.size(18.dp), tint = c.warn)
                Text("Никому не показывайте этот код. Сохраните его в надёжном месте: без него войти будет сложнее.", style = lkFont(13, FontWeight.SemiBold), color = c.warnText)
            }
            PrimaryButton("Готово", onDismiss, Modifier.fillMaxWidth())
        }
    }
}
