package com.anasjumabay.lokey.ui.screens.newcase

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anasjumabay.lokey.domain.CaseIcon
import com.anasjumabay.lokey.domain.NewCaseResult
import com.anasjumabay.lokey.domain.SecurityLevel
import com.anasjumabay.lokey.domain.VaultError
import com.anasjumabay.lokey.ui.components.BrandMark
import com.anasjumabay.lokey.ui.components.LkTextField
import com.anasjumabay.lokey.ui.components.PrimaryButton
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRepository
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.nav.Route
import com.anasjumabay.lokey.ui.screens.home.tint
import com.anasjumabay.lokey.ui.screens.home.vector
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import com.anasjumabay.lokey.ui.theme.lkMono
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Очистка буфера обмена живёт дольше экрана. */
private val clipboardScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

private fun levelText(l: SecurityLevel) = when (l) {
    SecurityLevel.Standard -> "Обычные документы. Открывается по биометрии или ключу."
    SecurityLevel.Sensitive -> "Финансы и здоровье. Дополнительная проверка при открытии."
    SecurityLevel.Critical -> "Самое важное. Строгие лимиты попыток и короткая автоблокировка."
}

/** Создание кейса: шаг 1 — параметры, шаг 2 — ключ и 12 слов (iOS NewCaseFlowView). */
@Composable
fun NewCaseScreen() {
    val c = LocalLk.current
    val ctx = LocalContext.current
    val store = LocalAppStore.current
    val repo = LocalRepository.current
    val router = LocalRouter.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf(CaseIcon.Document) }
    var level by remember { mutableStateOf(SecurityLevel.Standard) }
    var isCreating by remember { mutableStateOf(false) }
    var createError by remember { mutableStateOf<String?>(null) }

    var result by remember { mutableStateOf<NewCaseResult?>(null) }
    var copied by remember { mutableStateOf(false) }
    var confirmed by remember { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }
    var isFinishing by remember { mutableStateOf(false) }

    val trimmed = name.trim()
    val canCreate = trimmed.isNotEmpty() && trimmed.length <= 40 && !isCreating

    val saveKey = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val r = result ?: return@rememberLauncherForActivityResult
        if (uri != null) scope.launch {
            try {
                withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri)?.use { it.write(r.keyFileData) } }
                store.showToast("Ключ сохранён")
            } catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
        }
    }

    // Ключ и слова не должны жить дольше экрана.
    DisposableEffect(Unit) { onDispose { result = null } }

    fun close(openCase: Boolean) {
        if (isFinishing) return
        isFinishing = true
        val id = result?.vaultCase?.id
        scope.launch {
            store.refreshCases()
            result = null
            router.dismissOverlay()
            if (openCase && id != null) router.push(Route.VaultCase(id))
        }
    }

    fun requestClose() {
        if (result != null && !confirmed) confirmClose = true
        else if (result != null) close(false)
        else router.dismissOverlay()
    }
    BackHandler { requestClose() }

    fun create() {
        if (!canCreate) return
        isCreating = true; createError = null
        scope.launch {
            try {
                result = repo.createCase(trimmed, icon, level)
                haptics.success()
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                createError = (e as? VaultError)?.message ?: "Не удалось создать кейс"
                store.showError(e)
            } finally { isCreating = false }
        }
    }

    fun copyKey(key: String) {
        com.anasjumabay.lokey.core.secure.ClipboardGuard.copySensitive(ctx, "loKEY key", key)
        haptics.success()
        copied = true
    }

    Column(
        Modifier.lkScreen().statusBarsPadding().imePadding().navigationBarsPadding()
            .padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Верхняя панель
        Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(c.card).border(1.dp, c.border, CircleShape)
                    .clickable(remember { MutableInteractionSource() }, null) { requestClose() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Close, "Закрыть", Modifier.size(20.dp), tint = c.text) }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(28.dp, 6.dp).clip(CircleShape).background(c.accent))
                Box(Modifier.size(28.dp, 6.dp).clip(CircleShape).background(if (result == null) c.track else c.accent))
            }
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.size(44.dp))
        }

        val r = result
        if (r == null) {
            // Шаг 1
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Новый кейс", style = lkFont(28, FontWeight.ExtraBold), color = c.text)
                    Text("У каждого кейса свой ключ. Файлы шифруются на телефоне.", style = lkFont(14, FontWeight.Medium), color = c.sub)
                }
                LkTextField("Название", name, { name = it; createError = null }, placeholder = "Например, Поездки", error = createError)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Значок", style = lkFont(13, FontWeight.Bold), color = c.text2)
                    CaseIcon.entries.chunked(4).forEach { rowIcons ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            rowIcons.forEach { ic ->
                                val on = icon == ic
                                val shape = RoundedCornerShape(16.dp)
                                Column(
                                    Modifier.weight(1f).heightIn(min = 64.dp).clip(shape)
                                        .background(if (on) c.accent.copy(alpha = 0.12f) else c.card)
                                        .border(if (on) 1.5.dp else 1.dp, if (on) c.accent else c.ink.copy(alpha = 0.08f), shape)
                                        .clickable(remember { MutableInteractionSource() }, null) { icon = ic; haptics.soft() }
                                        .padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                                ) {
                                    Icon(ic.vector(), null, Modifier.size(22.dp), tint = if (on) c.accent else c.text2)
                                    Text(ic.title, style = lkFont(10, FontWeight.SemiBold), color = if (on) c.accent else c.text2, maxLines = 1, overflow = TextOverflow.Clip)
                                }
                            }
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Уровень защиты", style = lkFont(13, FontWeight.Bold), color = c.text2)
                    SecurityLevel.entries.forEach { lv ->
                        val on = level == lv
                        val tint = lv.tint(c)
                        val shape = RoundedCornerShape(16.dp)
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(shape).background(c.card)
                                .border(if (on) 1.5.dp else 1.dp, if (on) tint else c.ink.copy(alpha = 0.08f), shape)
                                .clickable(remember { MutableInteractionSource() }, null) { level = lv; haptics.soft() }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(tint))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(lv.title, style = lkFont(12, FontWeight.ExtraBold).copy(letterSpacing = 1.sp), color = tint)
                                Text(levelText(lv), style = lkFont(13, FontWeight.Medium), color = c.text2)
                            }
                            Icon(if (on) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null, Modifier.size(22.dp), tint = if (on) c.accent else c.muted)
                        }
                    }
                }
            }
            PrimaryButton("Создать ключ", onClick = { create() }, enabled = canCreate, loading = isCreating)
        } else {
            KeyStep(
                r, copied, confirmed, isFinishing,
                onCopy = { copyKey(r.keyString) },
                onSave = { saveKey.launch(r.keyFileName) },
                onToggleConfirm = { confirmed = !confirmed; haptics.soft() },
                onDone = { close(true) },
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (confirmClose) {
        AlertDialog(
            onDismissRequest = { confirmClose = false },
            containerColor = c.card,
            title = { Text("Закрыть без подтверждения?", style = lkFont(18, FontWeight.ExtraBold), color = c.text) },
            text = { Text("Кейс уже создан. Ключ можно будет выгрузить позже из меню кейса, но фразу восстановления вы больше не увидите.", style = lkFont(14, FontWeight.Medium), color = c.sub) },
            confirmButton = { TextButton({ confirmClose = false; close(false) }) { Text("Закрыть", color = c.danger, style = lkFont(15, FontWeight.Bold)) } },
            dismissButton = { TextButton({ confirmClose = false }) { Text("Остаться", color = c.accent, style = lkFont(15, FontWeight.Bold)) } },
        )
    }
}

@Composable
private fun KeyStep(
    r: NewCaseResult, copied: Boolean, confirmed: Boolean, isFinishing: Boolean,
    onCopy: () -> Unit, onSave: () -> Unit, onToggleConfirm: () -> Unit, onDone: () -> Unit, modifier: Modifier,
) {
    val c = LocalLk.current
    val groups = r.keyString.split("-")
    val half = (groups.size + 1) / 2
    val line1 = groups.take(half).joinToString("-")
    val line2 = groups.drop(half).joinToString("-")

    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Ключ кейса\n«${r.vaultCase.name}» готов", style = lkFont(28, FontWeight.ExtraBold), color = c.text)
                Text("Сохранён в защищённом хранилище телефона. Сделайте запасную копию — мы её не храним.", style = lkFont(14, FontWeight.Medium), color = c.sub)
            }
            // Карточка ключа
            val cardShape = RoundedCornerShape(24.dp)
            Box(Modifier.fillMaxWidth().clip(cardShape).background(c.card, cardShape).border(1.dp, c.accent.copy(alpha = 0.35f), cardShape)) {
                BrandMark(Modifier.align(Alignment.TopEnd).offset(40.dp, (-18).dp).alpha(0.07f), height = 100.dp, stem = c.accent, ring = c.accent)
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("КЛЮЧ · AES-256", style = lkFont(11, FontWeight.ExtraBold).copy(letterSpacing = 1.1.sp), color = c.accent)
                    Column {
                        Text(line1, style = lkMono(17, FontWeight.SemiBold).copy(letterSpacing = 0.7.sp), color = c.text, maxLines = 1)
                        Text(line2, style = lkMono(17, FontWeight.SemiBold).copy(letterSpacing = 0.7.sp), color = c.text, maxLines = 1)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val s = RoundedCornerShape(14.dp)
                        Row(
                            Modifier.weight(1f).heightIn(min = 44.dp).clip(s).background(c.accent)
                                .clickable(remember { MutableInteractionSource() }, null, onClick = onCopy),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        ) {
                            Icon(if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy, null, Modifier.size(16.dp), tint = c.bg)
                            Text(if (copied) "Скопировано" else "Скопировать", style = lkFont(14, FontWeight.ExtraBold), color = c.bg)
                        }
                        Row(
                            Modifier.weight(1f).heightIn(min = 44.dp).clip(s).border(1.dp, c.ink.copy(alpha = 0.12f), s)
                                .clickable(remember { MutableInteractionSource() }, null, onClick = onSave),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        ) {
                            Icon(Icons.Rounded.Download, null, Modifier.size(16.dp), tint = c.text)
                            Text("Сохранить .key", style = lkFont(14, FontWeight.Bold), color = c.text)
                        }
                    }
                }
            }
            // Фраза восстановления
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    Text("Фраза восстановления", style = lkFont(16, FontWeight.ExtraBold), color = c.text)
                    Spacer(Modifier.weight(1f))
                    Text("12 слов", style = lkFont(12, FontWeight.SemiBold), color = c.muted)
                }
                r.recoveryWords.chunked(3).forEachIndexed { row, words ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        words.forEachIndexed { col, w ->
                            val i = row * 3 + col
                            val s = RoundedCornerShape(10.dp)
                            Row(
                                Modifier.weight(1f).heightIn(min = 32.dp).clip(s).background(c.card).border(1.dp, c.ink.copy(alpha = 0.05f), s).padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text("${i + 1}", Modifier.width(16.dp), style = lkMono(11, FontWeight.SemiBold), color = c.muted)
                                Text(w, style = lkFont(13, FontWeight.Bold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            // Предупреждение
            val ws = RoundedCornerShape(18.dp)
            Row(
                Modifier.fillMaxWidth().clip(ws).background(c.warn.copy(alpha = 0.1f)).border(1.dp, c.warn.copy(alpha = 0.3f), ws).padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.Warning, null, Modifier.padding(top = 1.dp).size(18.dp), tint = c.warn)
                Text("Без ключа и фразы файлы этого кейса не восстановить никому — даже поддержке loKEY.", style = lkFont(13, FontWeight.SemiBold), color = c.warnText)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(remember { MutableInteractionSource() }, null, onClick = onToggleConfirm),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val bs = RoundedCornerShape(8.dp)
                Box(
                    Modifier.size(24.dp).clip(bs).background(if (confirmed) c.accent else androidx.compose.ui.graphics.Color.Transparent)
                        .border(2.dp, if (confirmed) c.accent else (if (c.isDark) androidx.compose.ui.graphics.Color(0xFF4A515B) else androidx.compose.ui.graphics.Color(0xFFB8BEC6)), bs),
                    contentAlignment = Alignment.Center,
                ) { if (confirmed) Icon(Icons.Rounded.Check, null, Modifier.size(15.dp), tint = c.bg) }
                Text("Я сохранил ключ и фразу в надёжном месте", style = lkFont(14, FontWeight.SemiBold), color = c.text)
            }
            PrimaryButton("Готово", onClick = onDone, enabled = confirmed, loading = isFinishing)
        }
    }
}
