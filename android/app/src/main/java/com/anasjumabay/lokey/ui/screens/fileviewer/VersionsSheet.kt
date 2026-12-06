package com.anasjumabay.lokey.ui.screens.fileviewer

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.domain.FileVersion
import com.anasjumabay.lokey.domain.VaultError
import com.anasjumabay.lokey.ui.components.LkFormat
import com.anasjumabay.lokey.ui.components.PrimaryButton
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRepository
import com.anasjumabay.lokey.ui.screens.casedetail.Fmt
import com.anasjumabay.lokey.ui.screens.casedetail.LkConfirmDialog
import com.anasjumabay.lokey.ui.screens.casedetail.LkErrorBlock
import com.anasjumabay.lokey.ui.screens.casedetail.LkSheet
import com.anasjumabay.lokey.ui.screens.casedetail.decodeScaled
import com.anasjumabay.lokey.ui.screens.casedetail.icon
import com.anasjumabay.lokey.ui.screens.casedetail.strictUtf8
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import com.anasjumabay.lokey.ui.theme.lkMono
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class VersionPreviewItem(val version: FileVersion, val data: ByteArray)

/** История версий файла: посмотреть, восстановить, загрузить новую. Всё расшифровывается в памяти. */
@Composable
fun VersionsSheet(fileID: String, onDismiss: () -> Unit, onChanged: () -> Unit) {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val repo = LocalRepository.current
    val haptics = LocalHaptics.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var versions by remember { mutableStateOf<List<FileVersion>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var busyID by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<Double?>(null) }
    var confirmRestore by remember { mutableStateOf<FileVersion?>(null) }
    var preview by remember { mutableStateOf<VersionPreviewItem?>(null) }

    suspend fun load() {
        loading = true; loadError = null
        try { versions = repo.listVersions(fileID) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { loadError = (e as? VaultError)?.message ?: "Не удалось загрузить версии" }
        loading = false
    }

    LaunchedEffect(fileID) { load() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val data = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() }
            if (data == null) { store.showToast("Не удалось прочитать файл", isError = true); return@launch }
            progress = 0.0
            try {
                repo.replaceFileContent(fileID, data) { p -> progress = p.fraction }
                store.refreshCases(); haptics.success(); store.showToast("Новая версия сохранена")
                onChanged(); load()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
            progress = null
        }
    }

    fun open(v: FileVersion) {
        busyID = v.id
        scope.launch {
            try {
                preview = VersionPreviewItem(v, repo.openVersion(fileID, v.id))
                store.noteActivity()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
            busyID = null
        }
    }

    fun restore(v: FileVersion) {
        busyID = v.id
        scope.launch {
            try {
                repo.restoreVersion(fileID, v.id)
                store.refreshCases(); haptics.success(); store.showToast("Версия восстановлена")
                onChanged(); load()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
            busyID = null
        }
    }

    LkSheet(onDismiss) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Версии файла", Modifier.weight(1f), style = lkFont(20, FontWeight.ExtraBold), color = c.text)
            TextButton(onDismiss, Modifier.heightIn(min = 44.dp)) { Text("Готово", style = lkFont(16, FontWeight.Bold), color = c.accent) }
        }
        when {
            loading && versions.isEmpty() -> Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.accent)
            }
            loadError != null && versions.isEmpty() -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Warning, null, Modifier.size(34.dp), tint = c.warn)
                LkErrorBlock(loadError ?: "", { scope.launch { load() } })
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Прежние версии хранятся зашифрованными тем же ключом кейса. Занимают место в хранилище.", style = lkFont(13, FontWeight.Medium), color = c.muted)
                Column(Modifier.fillMaxWidth().lkCard(22.dp).padding(horizontal = 16.dp)) {
                    versions.forEachIndexed { i, v ->
                        if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.ink.copy(alpha = 0.05f)))
                        VersionRow(v, versions.size - i, busyID == v.id, { open(v) }, { confirmRestore = v })
                    }
                }
                progress?.let { p ->
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(c.track)) {
                        Box(Modifier.fillMaxWidth(p.toFloat().coerceIn(0f, 1f)).height(4.dp).clip(CircleShape).background(c.accent))
                    }
                }
                PrimaryButton("Загрузить новую версию", { picker.launch(arrayOf("*/*")) }, enabled = busyID == null && progress == null)
            }
        }
    }

    confirmRestore?.let { v ->
        LkConfirmDialog(
            "Восстановить эту версию?", "Текущая версия сохранится в истории — её можно будет вернуть.", "Восстановить",
            { confirmRestore = null; restore(v) }, { confirmRestore = null },
        )
    }
    preview?.let { p -> VersionPreview(p) { preview = null } }
}

@Composable
private fun VersionRow(v: FileVersion, number: Int, busy: Boolean, onOpen: () -> Unit, onRestore: () -> Unit) {
    val c = LocalLk.current
    Row(Modifier.fillMaxWidth().heightIn(min = 62.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(if (v.isCurrent) c.accent else c.ink.copy(alpha = 0.07f)),
            contentAlignment = Alignment.Center,
        ) { Text("v$number", style = lkMono(13, FontWeight.Bold), color = if (v.isCurrent) c.bg else c.text2) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(if (v.isCurrent) "Текущая" else "Версия $number", style = lkFont(15, FontWeight.Bold), color = c.text)
            Text("${Fmt.dateTime(v.createdAt)} · ${LkFormat.bytes(v.bytes)}", style = lkFont(12, FontWeight.Medium), color = c.muted)
        }
        if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = c.accent, strokeWidth = 2.dp)
        else {
            Box(
                Modifier.size(44.dp).clickable(remember { MutableInteractionSource() }, null, onClick = onOpen)
                    .semantics { contentDescription = "Посмотреть версию $number" },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Visibility, null, Modifier.size(20.dp), tint = c.text) }
            if (!v.isCurrent) Box(
                Modifier.size(44.dp).clickable(remember { MutableInteractionSource() }, null, onClick = onRestore)
                    .semantics { contentDescription = "Восстановить версию $number" },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Undo, null, Modifier.size(20.dp), tint = c.accent) }
        }
    }
}

@Composable
private fun VersionPreview(item: VersionPreviewItem, onClose: () -> Unit) {
    val c = LocalLk.current
    val bmp by produceState<Bitmap?>(null, item) { value = withContext(Dispatchers.Default) { decodeScaled(item.data, 2048) } }
    val text = remember(item) { if (item.data.size < 200_000) strictUtf8(item.data) else null }
    LkSheet(onClose) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (item.version.isCurrent) "Текущая версия" else "Прежняя версия", Modifier.weight(1f), style = lkFont(18, FontWeight.ExtraBold), color = c.text)
            TextButton(onClose, Modifier.heightIn(min = 44.dp)) { Text("Закрыть", style = lkFont(16, FontWeight.Bold), color = c.accent) }
        }
        val b = bmp
        when {
            b != null -> Image(b.asImageBitmap(), null, Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.FillWidth)
            text != null -> Text(text, Modifier.fillMaxWidth(), style = lkMono(13), color = c.text)
            else -> Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(item.version.kind.icon(), null, Modifier.size(40.dp), tint = c.muted)
                Text("Предпросмотр недоступен · ${LkFormat.bytes(item.data.size.toLong())}", style = lkFont(14, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.Memory, null, Modifier.size(14.dp), tint = c.muted)
            Text("Открыто только в памяти", style = lkFont(12, FontWeight.SemiBold), color = c.muted)
        }
    }
}
