package com.anasjumabay.lokey.ui.screens.backup

import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.core.backup.BackupDestination
import com.anasjumabay.lokey.core.backup.BackupError
import com.anasjumabay.lokey.core.backup.BackupModule
import com.anasjumabay.lokey.core.backup.BackupSummary
import com.anasjumabay.lokey.core.backup.PassphraseRules
import com.anasjumabay.lokey.core.backup.RestoreReport
import com.anasjumabay.lokey.ui.components.LkField
import com.anasjumabay.lokey.ui.components.LkPasswordField
import com.anasjumabay.lokey.ui.components.LkTopBar
import com.anasjumabay.lokey.ui.components.PrimaryButton
import com.anasjumabay.lokey.ui.components.SecondaryButton
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.components.lkPress
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val dateFmt: DateTimeFormatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
private fun fmt(i: Instant): String = dateFmt.format(i.atZone(ZoneId.systemDefault()))

private fun destIcon(d: BackupDestination): ImageVector = when (d) {
    BackupDestination.Phone -> Icons.Rounded.PhoneAndroid
    BackupDestination.Server -> Icons.Rounded.Dns
    BackupDestination.File -> Icons.Rounded.FolderZip
}

private fun destTitle(d: BackupDestination): String = when (d) {
    BackupDestination.Phone -> "На телефоне"
    BackupDestination.Server -> "Сервер"
    BackupDestination.File -> "Файл"
}

/** Экран «Резервная копия» (iOS BackupSettingsView). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen() {
    val c = LocalLk.current
    val ctx = LocalContext.current
    val router = LocalRouter.current
    val scope = rememberCoroutineScope()
    val service = remember { BackupModule.service }

    var destination by remember { mutableStateOf(BackupDestination.Phone) }
    var pass by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var last by remember { mutableStateOf<Instant?>(null) }
    var auto by remember { mutableStateOf(false) }
    var backups by remember { mutableStateOf<List<BackupSummary>>(emptyList()) }
    var progress by remember { mutableStateOf(0.0) }
    var running by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var created by remember { mutableStateOf<BackupSummary?>(null) }
    var restoring by remember { mutableStateOf<BackupSummary?>(null) }
    var restorePass by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<RestoreReport?>(null) }
    var importedData by remember { mutableStateOf<ByteArray?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }

    val strength = PassphraseRules.strength(pass)
    val passLen = PassphraseRules.length(pass)
    val canCreate = passLen >= 10 && pass == confirm && !running

    fun msg(e: Throwable) = (e as? BackupError)?.message ?: "Не удалось выполнить операцию"

    suspend fun refresh() {
        last = service.lastBackupDate()
        auto = service.autoBackupEnabled()
        backups = service.listBackups()
    }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        val bytes = created?.fileBytes
        if (uri != null && bytes != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: throw java.io.IOException()
                }
            } catch (e: Exception) { error = "Не удалось выполнить операцию" }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val d = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() }
            if (d != null) {
                importedData = d
                restorePass = ""; error = null
                restoring = BackupSummary("import", BackupDestination.File, Instant.now(), d.size.toLong(), "", "", 1, uri.lastPathSegment ?: "backup")
            }
        }
    }

    LaunchedEffect(Unit) { refresh() }

    fun startCreate() {
        error = null; created = null; running = true; progress = 0.0
        val d = destination; val p = pass
        job = scope.launch {
            try {
                val s = service.createBackup(d, p) { v -> progress = v }
                created = s; pass = ""; confirm = ""
                if (s.fileBytes != null) saver.launch(s.remoteName)
                refresh()
            } catch (e: CancellationException) { error = BackupError.Cancelled.message
            } catch (e: Exception) { error = msg(e) }
            running = false
        }
    }

    fun startRestore(s: BackupSummary) {
        error = null; running = true; progress = 0.0
        val p = restorePass; val data = importedData
        job = scope.launch {
            try {
                val r = if (s.id == "import" && data != null) service.restore(data, p) { v -> progress = v }
                else service.restore(s, p) { v -> progress = v }
                restoring = null; importedData = null; restorePass = ""
                report = r
                refresh()
            } catch (e: CancellationException) { error = BackupError.Cancelled.message
            } catch (e: Exception) { error = msg(e) }
            running = false
        }
    }

    Column(Modifier.lkScreen().statusBarsPadding()) {
        LkTopBar(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp), title = "Резервная копия", onBack = { router.pop() })
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Статус
            Row(Modifier.fillMaxWidth().lkCard().padding(18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                    val frac = if (running) progress.toFloat() else if (last == null) 0f else 1f
                    Canvas(Modifier.size(72.dp)) {
                        val sw = 8.dp.toPx()
                        val sz = Size(size.width - sw, size.height - sw)
                        drawArc(c.track, 0f, 360f, false, Offset(sw / 2, sw / 2), sz, style = Stroke(sw))
                        drawArc(c.accent, -90f, 360f * frac, false, Offset(sw / 2, sw / 2), sz, style = Stroke(sw, cap = StrokeCap.Round))
                    }
                    Icon(if (running) Icons.Rounded.CloudUpload else Icons.Rounded.Backup, null, Modifier.size(24.dp), tint = c.accent)
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(if (running) "Идёт копирование" else "Последняя копия", style = lkFont(13, FontWeight.Bold), color = c.muted)
                    Text(
                        if (running) "${(progress * 100).toInt()}%" else (last?.let { fmt(it) } ?: "Ещё не создавалась"),
                        style = lkFont(18, FontWeight.ExtraBold), color = c.text,
                    )
                }
            }

            // Куда сохранить
            Column(Modifier.fillMaxWidth().lkCard().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Куда сохранить", style = lkFont(13, FontWeight.Bold), color = c.text2)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BackupDestination.entries.forEach { d ->
                        val sel = destination == d
                        Column(
                            Modifier.weight(1f).heightIn(min = 64.dp).clip(RoundedCornerShape(16.dp))
                                .background(if (sel) c.accent else c.card2)
                                .lkPress({ destination = d }),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(destIcon(d), destTitle(d), Modifier.size(22.dp), tint = if (sel) c.bg else c.text2)
                            Spacer6()
                            Text(destTitle(d), style = lkFont(13, FontWeight.Bold), color = if (sel) c.bg else c.text2)
                        }
                    }
                }
            }

            // Фраза
            Column(Modifier.fillMaxWidth().lkCard().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                LkPasswordField("Фраза для копии", pass, { pass = it }, placeholder = "Не менее 10 символов")
                val meter = if (strength <= 1) c.danger else if (strength == 2) c.warn else c.accent
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (i in 0 until 4) {
                        Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(if (i < strength) meter else c.track))
                    }
                }
                if (pass.isNotEmpty() && passLen < 10) {
                    Warn("Фраза слишком короткая: нужно не менее 10 символов")
                } else if (pass.isNotEmpty() && strength < 2) {
                    Warn("Слабая фраза: добавьте длину, цифры и символы")
                }
                LkPasswordField("Повторите фразу", confirm, { confirm = it },
                    error = if (confirm.isNotEmpty() && confirm != pass) "Фразы не совпадают" else null)
            }

            // Кнопка создания
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                error?.let { if (restoring == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(16.dp), tint = c.danger)
                        Text(it, style = lkFont(13, FontWeight.SemiBold), color = c.danger)
                    }
                } }
                val cr = created
                if (cr?.fileBytes != null) {
                    SecondaryButton("Сохранить файл", { saver.launch(cr.remoteName) })
                }
                PrimaryButton(if (running) "Отмена" else "Создать копию", { if (running) job?.cancel() else startCreate() },
                    enabled = running || canCreate)
            }

            // Список
            Column(Modifier.fillMaxWidth().lkCard().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Копии", style = lkFont(13, FontWeight.Bold), color = c.text2, modifier = Modifier.weight(1f))
                    Text("Восстановить из файла", style = lkFont(13, FontWeight.Bold), color = c.accent,
                        modifier = Modifier.lkPress({ picker.launch(arrayOf("*/*")) }, haptic = false))
                }
                if (backups.isEmpty()) {
                    Text("Копий пока нет", style = lkFont(14), color = c.muted, modifier = Modifier.padding(vertical = 6.dp))
                }
                backups.forEach { b ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(destIcon(b.destination), null, Modifier.width(28.dp), tint = c.accent)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(fmt(b.createdAt), style = lkFont(15, FontWeight.Bold), color = c.text)
                            Text("${destTitle(b.destination)} · ${Formatter.formatFileSize(ctx, b.sizeBytes)}",
                                style = lkFont(12, FontWeight.SemiBold), color = c.muted)
                        }
                        Box(Modifier.size(44.dp).lkPress({ restorePass = ""; error = null; importedData = null; restoring = b }), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Replay, "Восстановить", tint = c.text)
                        }
                        Box(Modifier.size(44.dp).lkPress({
                            scope.launch {
                                try { service.delete(b) } catch (e: CancellationException) { throw e } catch (e: Exception) { error = msg(e) }
                                refresh()
                            }
                        }), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Delete, "Удалить", tint = c.danger)
                        }
                    }
                }
            }

            // Автокопия
            Row(Modifier.fillMaxWidth().lkCard().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Автокопия", style = lkFont(15, FontWeight.Bold), color = c.text, modifier = Modifier.weight(1f))
                Switch(auto, { v -> auto = v; scope.launch { service.setAutoBackup(v) } },
                    colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = c.bg))
            }

            // Ограничения
            Column(Modifier.fillMaxWidth().lkCard().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Info, null, Modifier.size(18.dp), tint = c.text)
                    Text("Что важно знать", style = lkFont(14, FontWeight.ExtraBold), color = c.text)
                }
                listOf(
                    "Копия содержит только файлы открытых кейсов, перешифрованные вашей фразой. Закрытые кейсы в неё не попадают.",
                    "Потерянную фразу восстановить нельзя: мы её не храним.",
                    "При восстановлении создаются новые кейсы с новыми ключами; сохраните их и 12 слов заново.",
                    "Надёжность зависит от фразы: чем длиннее, тем лучше.",
                ).forEach { Text(it, style = lkFont(13), color = c.text2) }
            }
        }
    }

    // Лист восстановления
    restoring?.let { s ->
        ModalBottomSheet(onDismissRequest = { if (!running) { restoring = null; importedData = null } }, containerColor = c.bg) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Фраза восстановления копии", style = lkFont(18, FontWeight.ExtraBold), color = c.text, modifier = Modifier.padding(top = 8.dp))
                LkPasswordField("Фраза для копии", restorePass, { restorePass = it }, error = error)
                PrimaryButton(if (running) "${(progress * 100).toInt()}%" else "Восстановить", { startRestore(s) },
                    enabled = restorePass.isNotEmpty() && !running)
                if (running) LinearProgressIndicator(progress = { progress.toFloat() }, Modifier.fillMaxWidth(), color = c.accent, trackColor = c.track)
            }
        }
    }

    // Отчёт
    report?.let { r ->
        ModalBottomSheet(onDismissRequest = { report = null }, containerColor = c.bg) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Icon(Icons.Rounded.Verified, null, tint = c.text)
                    Text("Отчёт о восстановлении", style = lkFont(18, FontWeight.ExtraBold), color = c.text)
                }
                Text("Кейсов: ${r.restoredCases}", style = lkFont(15, FontWeight.Bold), color = c.text)
                Text("Файлов: ${r.restoredFiles}", style = lkFont(15, FontWeight.Bold), color = c.text)
                Text("Пропущено: ${r.skippedFiles.size + r.skippedLockedCases.size}", style = lkFont(15, FontWeight.Bold), color = c.text)
                r.warnings.forEach { Warn(it, 13) }
                PrimaryButton("Готово", { report = null })
            }
        }
    }
}

@Composable
private fun Spacer6() { Box(Modifier.height(6.dp)) }

@Composable
private fun Warn(text: String, size: Int = 13) {
    val c = LocalLk.current
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Rounded.Warning, null, Modifier.size(16.dp), tint = c.warn)
        Text(text, style = lkFont(size, FontWeight.SemiBold), color = c.warn)
    }
}
