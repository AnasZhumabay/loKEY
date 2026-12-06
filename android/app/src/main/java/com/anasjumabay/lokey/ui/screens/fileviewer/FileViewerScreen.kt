package com.anasjumabay.lokey.ui.screens.fileviewer

import android.graphics.Bitmap
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anasjumabay.lokey.domain.FileKind
import com.anasjumabay.lokey.domain.VaultError
import com.anasjumabay.lokey.domain.VaultFile
import com.anasjumabay.lokey.ui.components.LkFormat
import com.anasjumabay.lokey.ui.components.LkIconButton
import com.anasjumabay.lokey.ui.components.LkLockToggle
import com.anasjumabay.lokey.ui.components.PrimaryButton
import com.anasjumabay.lokey.ui.components.SecondaryButton
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRepository
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.screens.casedetail.LkConfirmDialog
import com.anasjumabay.lokey.ui.screens.casedetail.MenuItem
import com.anasjumabay.lokey.ui.screens.casedetail.MoveSheet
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

private sealed interface LoadState {
    data object Loading : LoadState
    data object Ready : LoadState
    data object Corrupted : LoadState
    data class Failed(val message: String) : LoadState
}

/** Просмотр файла: расшифровка только в память. */
@Composable
fun FileViewerScreen(fileID: String, caseID: String) {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val repo = LocalRepository.current
    val router = LocalRouter.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val noteFocus = remember { FocusRequester() }

    val cases by store.cases.collectAsState()
    val vaultCase = cases.firstOrNull { it.id == caseID }

    var state by remember { mutableStateOf<LoadState>(LoadState.Loading) }
    var file by remember { mutableStateOf<VaultFile?>(null) }
    var data by remember { mutableStateOf<ByteArray?>(null) }
    var revealed by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var confirmTrash by remember { mutableStateOf(false) }
    var showMove by remember { mutableStateOf(false) }
    var shareWarning by remember { mutableStateOf(false) }
    var showVersions by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    suspend fun load() {
        state = LoadState.Loading
        data = null
        try {
            file = repo.listFiles(caseID).firstOrNull { it.id == fileID }
            note = file?.note ?: ""
            data = repo.openFile(fileID)
            state = LoadState.Ready
            store.noteActivity()
        } catch (e: CancellationException) {
            throw e
        } catch (e: VaultError) {
            when (e) {
                is VaultError.IntegrityFailed -> state = LoadState.Corrupted
                is VaultError.NotUnlocked -> router.popToRoot()
                else -> state = LoadState.Failed(e.message)
            }
        } catch (_: Exception) {
            state = LoadState.Failed("Не удалось открыть файл")
        }
    }

    LaunchedEffect(fileID) { load() }
    LaunchedEffect(vaultCase?.isUnlocked) { if (vaultCase?.isUnlocked == false) { data = null; router.popToRoot() } }
    DisposableEffect(Unit) { onDispose { data = null } }

    fun saveNote() {
        val f = file ?: return
        val new = note.trim()
        if (new == (f.note ?: "")) return
        scope.launch {
            try { file = repo.updateFile(fileID, note = new); store.refreshCases() }
            catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
        }
    }

    fun toggleFav() {
        val f = file ?: return
        store.noteActivity()
        scope.launch {
            try { file = repo.updateFile(fileID, favorite = !f.favorite); haptics.soft() }
            catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
        }
    }

    fun setOffline(on: Boolean) {
        store.noteActivity()
        scope.launch {
            try { file = repo.updateFile(fileID, offline = on) }
            catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
        }
    }

    fun trash() {
        scope.launch {
            try {
                repo.trashFiles(listOf(fileID))
                store.refreshCases()
                store.showToast("Перемещено в корзину")
                router.pop()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
        }
    }

    Column(Modifier.lkScreen().statusBarsPadding()) {
        // Top bar
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LkIconButton(Icons.Rounded.ChevronLeft, "Назад", { router.pop() })
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(file?.name ?: "Файл", style = lkFont(17, FontWeight.ExtraBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                file?.let { f ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (vaultCase != null) {
                            Icon(Icons.Rounded.Folder, null, Modifier.size(11.dp), tint = c.muted)
                            Text(vaultCase.name, style = lkFont(12, FontWeight.SemiBold), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(11.dp), tint = c.muted)
                        }
                        Text("${f.kind.label} · ${LkFormat.bytes(f.bytes)}", style = lkFont(12, FontWeight.SemiBold), color = c.muted, maxLines = 1)
                    }
                }
            }
            if (state is LoadState.Ready) {
                Box {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(c.card).border(1.dp, c.border, CircleShape)
                            .clickable(remember { MutableInteractionSource() }, null) { menu = true }.semantics { contentDescription = "Ещё" },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.MoreHoriz, null, Modifier.size(20.dp), tint = c.text) }
                    DropdownMenu(menu, { menu = false }, containerColor = c.card2) {
                        MenuItem("Версии файла", Icons.Rounded.History) { menu = false; store.noteActivity(); showVersions = true }
                        MenuItem("Поделиться", Icons.Rounded.Share) { menu = false; shareWarning = true }
                    }
                }
            }
        }

        when (val st = state) {
            LoadState.Loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = c.accent) }
            LoadState.Corrupted -> Corrupted({ scope.launch { load() } }, { trash() }, Modifier.weight(1f))
            is LoadState.Failed -> Column(
                Modifier.weight(1f).fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Rounded.Warning, null, Modifier.size(38.dp), tint = c.warn)
                Text(st.message, Modifier.padding(vertical = 14.dp), style = lkFont(15, FontWeight.Medium), color = c.text2, textAlign = TextAlign.Center)
                SecondaryButton("Повторить", { scope.launch { load() } }, Modifier.fillMaxWidth(0.6f))
            }
            LoadState.Ready -> Column(Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = 320.dp).clip(RoundedCornerShape(22.dp)).background(c.card),
                        contentAlignment = Alignment.Center,
                    ) {
                        Preview(file, data, revealed, { revealed = !revealed; store.noteActivity() })
                        Row(
                            Modifier.align(Alignment.TopStart).padding(10.dp).height(26.dp).clip(CircleShape).background(c.bg.copy(alpha = 0.85f)).padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Rounded.Memory, null, Modifier.size(13.dp), tint = c.accent)
                            Text("Открыт только в памяти", style = lkFont(11, FontWeight.ExtraBold), color = c.accent)
                        }
                    }
                    // Info
                    Column(Modifier.fillMaxWidth().lkCard(20.dp)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Подпись", style = lkFont(12, FontWeight.ExtraBold).copy(letterSpacing = 0.8.sp), color = c.muted)
                            val style = lkFont(15, FontWeight.Medium).copy(color = c.text)
                            var wasFocused by remember { mutableStateOf(false) }
                            Box(Modifier.fillMaxWidth()) {
                                if (note.isEmpty()) Text("Добавить подпись", style = style.copy(color = c.muted))
                                BasicTextField(
                                    note, { note = it },
                                    Modifier.fillMaxWidth().focusRequester(noteFocus).onFocusChanged {
                                        if (wasFocused && !it.isFocused) saveNote()
                                        wasFocused = it.isFocused
                                    },
                                    textStyle = style, maxLines = 5, cursorBrush = SolidColor(c.accent),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                                )
                            }
                        }
                        Divider()
                        InfoRow("Размер", file?.let { LkFormat.bytes(it.bytes) } ?: "")
                        Divider()
                        InfoRow("Целостность", "Не изменён", c.accent)
                        Divider()
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Доступ офлайн", Modifier.weight(1f), style = lkFont(15, FontWeight.SemiBold), color = c.text2)
                            LkLockToggle(file?.offline ?: false, { setOffline(it) })
                        }
                    }
                }
                // Bottom bar
                Row(
                    Modifier.fillMaxWidth().background(c.bg.copy(alpha = 0.92f)).navigationBarsPadding()
                        .padding(horizontal = 12.dp).padding(top = 8.dp, bottom = 6.dp),
                ) {
                    BarButton(if (file?.favorite == true) Icons.Rounded.Star else Icons.Rounded.StarBorder, "Избранное", if (file?.favorite == true) c.accent else c.text) { toggleFav() }
                    BarButton(Icons.Rounded.Notes, "Описание") { noteFocus.requestFocus() }
                    BarButton(Icons.Rounded.Folder, "Переместить") { store.noteActivity(); showMove = true }
                    BarButton(Icons.Rounded.Delete, "В корзину", c.danger) { confirmTrash = true }
                }
            }
        }
    }

    if (confirmTrash) LkConfirmDialog(
        "Переместить в корзину?", "Файл можно будет восстановить в течение 30 дней.", "В корзину",
        { confirmTrash = false; trash() }, { confirmTrash = false }, destructive = true,
    )
    if (shareWarning) LkConfirmDialog(
        "Файл покинет защищённое хранилище",
        "Расшифрованный файл будет передан другому приложению. loKEY больше не сможет его защитить.",
        "Поделиться",
        { shareWarning = false; store.showToast("Поделиться будет в следующей версии") }, { shareWarning = false }, destructive = true,
    )
    if (showMove) MoveSheet(caseID, listOf(fileID), { showMove = false }) {
        store.refreshCases()
        router.pop()
    }
    if (showVersions) VersionsSheet(fileID, { showVersions = false }) { scope.launch { load() } }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(LocalLk.current.border))
}

@Composable
private fun InfoRow(title: String, value: String, color: Color = LocalLk.current.text) {
    val c = LocalLk.current
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = lkFont(15, FontWeight.SemiBold), color = c.text2)
        Text(value, style = lkFont(15, FontWeight.Bold), color = color)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.BarButton(icon: ImageVector, title: String, tint: Color = LocalLk.current.text, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).heightIn(min = 50.dp).clickable(remember { MutableInteractionSource() }, null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = tint)
        Text(title, Modifier.padding(top = 4.dp), style = lkFont(11, FontWeight.Bold), color = tint, maxLines = 1)
    }
}

@Composable
private fun Preview(file: VaultFile?, data: ByteArray?, revealed: Boolean, onToggleReveal: () -> Unit) {
    val c = LocalLk.current
    if (file == null || data == null) return
    when (file.kind) {
        FileKind.Jpg, FileKind.Png, FileKind.Heic -> {
            val bmp by produceState<Bitmap?>(null, data) { value = withContext(Dispatchers.Default) { decodeScaled(data, 2048) } }
            val b = bmp
            if (b != null) Image(b.asImageBitmap(), file.name, Modifier.fillMaxWidth().padding(8.dp), contentScale = ContentScale.Fit)
            else Generic(file.kind.icon(), "Не удалось показать изображение")
        }
        FileKind.Pdf -> PdfPreview(data, Modifier.fillMaxWidth())
        FileKind.Note -> SelectionContainer {
            Text(String(data, Charsets.UTF_8), Modifier.fillMaxWidth().padding(20.dp).padding(top = 20.dp), style = lkFont(16, FontWeight.Medium), color = c.text)
        }
        FileKind.Password, FileKind.Card -> {
            val text = remember(data) { String(data, Charsets.UTF_8) }
            Column(Modifier.fillMaxWidth().padding(20.dp).padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (revealed) SelectionContainer { Text(text, style = lkMono(16, FontWeight.SemiBold), color = c.text) }
                else Text("•".repeat(text.length.coerceIn(8, 24)), style = lkMono(16, FontWeight.SemiBold), color = c.text)
                Row(
                    Modifier.heightIn(min = 44.dp).clickable(remember { MutableInteractionSource() }, null, onClick = onToggleReveal),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null, Modifier.size(20.dp), tint = c.accent)
                    Text(if (revealed) "Скрыть" else "Показать", style = lkFont(14, FontWeight.Bold), color = c.accent)
                }
            }
        }
        else -> Generic(file.kind.icon(), if (file.kind == FileKind.Video) "Предпросмотр видео недоступен" else "Предпросмотр недоступен")
    }
}

@Composable
private fun Generic(icon: ImageVector, text: String) {
    val c = LocalLk.current
    Column(Modifier.padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, Modifier.size(54.dp), tint = c.muted)
        Text(text, style = lkFont(14, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Corrupted(onRetry: () -> Unit, onTrash: () -> Unit, modifier: Modifier) {
    val c = LocalLk.current
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Spacer(Modifier.height(6.dp))
        Box(Modifier.size(110.dp).clip(CircleShape).background(c.danger.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.GppBad, null, Modifier.size(50.dp), tint = c.danger)
        }
        Text("ФАЙЛ НЕ ПРОШЁЛ ПРОВЕРКУ", style = lkFont(11, FontWeight.ExtraBold).copy(letterSpacing = 1.2.sp), color = c.danger)
        Text("Файл изменён\nили повреждён", style = lkFont(26, FontWeight.ExtraBold), color = c.text, textAlign = TextAlign.Center)
        Text(
            "Контрольная метка не совпала. Мы не открываем такие файлы, чтобы вы не работали с подменённым документом.",
            style = lkFont(15, FontWeight.Medium), color = c.text2, textAlign = TextAlign.Center,
        )
        PrimaryButton("Попробовать снова", onRetry)
        SecondaryButton("В корзину", onTrash)
    }
}
