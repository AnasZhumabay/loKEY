package com.anasjumabay.lokey.ui.screens.casedetail

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.PersistableBundle
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.domain.FileKind
import com.anasjumabay.lokey.domain.VaultCase
import com.anasjumabay.lokey.domain.VaultError
import com.anasjumabay.lokey.domain.VaultFile
import com.anasjumabay.lokey.ui.components.LkIconButton
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.rounded.ChevronLeft
import com.anasjumabay.lokey.ui.components.LevelTag
import com.anasjumabay.lokey.ui.components.LkFormat
import com.anasjumabay.lokey.ui.components.LkHintBanner
import com.anasjumabay.lokey.ui.components.LkTextField
import com.anasjumabay.lokey.ui.components.SecondaryButton
import com.anasjumabay.lokey.ui.components.SkeletonRows
import com.anasjumabay.lokey.ui.components.lkPress
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRepository
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.nav.Overlay
import com.anasjumabay.lokey.ui.nav.Route
import com.anasjumabay.lokey.ui.theme.LkColors
import com.anasjumabay.lokey.ui.theme.LkMotion
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkFont
import com.anasjumabay.lokey.ui.theme.lkMono
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private enum class Extra(val title: String) { All("Все"), Fav("Избранное"), Offline("Офлайн") }

private fun kindForExt(ext: String): FileKind = when (ext.lowercase()) {
    "pdf" -> FileKind.Pdf
    "jpg", "jpeg" -> FileKind.Jpg
    "png" -> FileKind.Png
    "heic", "heif" -> FileKind.Heic
    "mov", "mp4", "m4v" -> FileKind.Video
    "txt", "md" -> FileKind.Note
    else -> FileKind.Other
}

private fun displayName(ctx: Context, uri: Uri): String {
    runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0)?.let { n -> if (n.isNotEmpty()) return n }
        }
    }
    return uri.lastPathSegment ?: "Файл"
}

private fun readBytes(ctx: Context, uri: Uri): ByteArray? =
    runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CaseScreen(caseID: String) {
    val store = LocalAppStore.current
    val repo = LocalRepository.current
    val router = LocalRouter.current
    val c = LocalLk.current
    val haptics = LocalHaptics.current
    val reduce = LocalReduceMotion.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val cases by store.cases.collectAsState()
    val secondsLeft by store.secondsUntilAutoLock.collectAsState()
    val autoMinutes by store.autoLockMinutes.collectAsState()
    val vaultCase: VaultCase? = cases.firstOrNull { it.id == caseID }
    val isUnlocked = vaultCase?.isUnlocked

    var files by remember { mutableStateOf<List<VaultFile>>(emptyList()) }
    var crumpling by remember { mutableStateOf(setOf<String>()) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(Extra.All) }
    var category by remember { mutableStateOf(CaseCategory.All) }
    var rev by remember { mutableStateOf(1f) }
    var revealStarted by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var confirmTrash by remember { mutableStateOf(false) }
    var showMove by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var showNote by remember { mutableStateOf(false) }
    var showSecret by remember { mutableStateOf(false) }
    var upload by remember { mutableStateOf<UploadModel?>(null) }
    var highlighted by remember { mutableStateOf(setOf<String>()) }
    var hintDismissed by rememberSaveable { mutableStateOf(false) }
    var headerMenu by remember { mutableStateOf(false) }
    var uploadMenu by remember { mutableStateOf(false) }
    // Общий доступ: число активных участников (0 — кейс не общий). Ошибки сети/чата просто скрывают значок.
    var membersCount by remember { mutableStateOf(0) }
    LaunchedEffect(caseID) {
        membersCount = try {
            val svc = com.anasjumabay.lokey.core.shared.SharedModule.service
            val m = svc.members(caseID)
            if (svc.isShared(caseID)) m.count { it.status != com.anasjumabay.lokey.core.shared.SharedMemberStatus.Revoked } else 0
        } catch (e: CancellationException) { throw e } catch (_: Exception) { 0 }
    }
    var pendingKey by remember { mutableStateOf<ByteArray?>(null) }

    // ---- действия ----
    suspend fun reload() {
        try {
            val new = repo.listFiles(caseID).sortedByDescending { it.createdAt }
            val old = files.map { it.id }.toSet()
            val added = if (old.isEmpty()) emptySet() else new.map { it.id }.toSet() - old
            files = new
            loadError = null
            if (added.isNotEmpty()) {
                highlighted = added
                haptics.success()
                scope.launch { delay(1800); highlighted = emptySet() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: VaultError) {
            if (e is VaultError.NotUnlocked) router.popToRoot() else loadError = e.message
        } catch (_: Exception) {
            loadError = "Не удалось загрузить файлы"
        }
        loading = false
    }

    fun startUpload(items: List<UploadItem>) {
        if (items.isEmpty()) return
        store.noteActivity()
        val m = UploadModel(caseID, vaultCase?.name ?: "Кейс", items)
        upload = m
        m.started = true
        scope.launch { m.run(store, repo) }
    }

    fun importUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            val items = withContext(Dispatchers.IO) {
                uris.mapNotNull { u ->
                    val name = displayName(ctx, u)
                    val d = readBytes(ctx, u)
                    if (d == null) { null to name } else UploadItem(name, kindForExt(name.substringAfterLast('.', "")), d, d.size.toLong()) to name
                }
            }
            items.filter { it.first == null }.forEach { store.showToast("Не удалось прочитать «${it.second}»", isError = true) }
            startUpload(items.mapNotNull { it.first })
        }
    }

    fun importPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            val stamp = Fmt.stamp()
            val items = withContext(Dispatchers.IO) {
                uris.mapIndexedNotNull { i, u ->
                    val d = readBytes(ctx, u) ?: return@mapIndexedNotNull null
                    val mime = ctx.contentResolver.getType(u).orEmpty()
                    val (kind, ext) = when {
                        mime.contains("png") -> FileKind.Png to "png"
                        mime.contains("heic") || mime.contains("heif") -> FileKind.Heic to "heic"
                        else -> FileKind.Jpg to "jpg"
                    }
                    UploadItem("Фото $stamp-${i + 1}.$ext", kind, d, d.size.toLong())
                }
            }
            startUpload(items)
        }
    }

    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { importUris(it) }
    val photoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { importPhotos(it) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) scope.launch {
            val d = withContext(Dispatchers.Default) {
                ByteArrayOutputStream().also { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
            }
            startUpload(listOf(UploadItem("Снимок ${Fmt.stamp()}.jpg", FileKind.Jpg, d, d.size.toLong())))
        }
    }
    val keyExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val data = pendingKey
        pendingKey = null
        if (uri != null && data != null) scope.launch {
            try {
                withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri)?.use { it.write(data) } }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
        }
    }

    fun openCamera() {
        store.noteActivity()
        try { cameraLauncher.launch(null) } catch (_: Exception) {
            photoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }

    fun toggleFav(f: VaultFile) {
        store.noteActivity()
        scope.launch {
            try {
                repo.updateFile(f.id, favorite = !f.favorite)
                haptics.soft()
                files = files.map { if (it.id == f.id) it.copy(favorite = !it.favorite) else it }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
        }
    }

    fun trashOne(f: VaultFile) {
        store.noteActivity()
        scope.launch {
            try {
                repo.trashFiles(listOf(f.id))
                haptics.warning()
                crumpling = crumpling + f.id
                delay(450)
                files = files.filterNot { it.id == f.id }
                crumpling = crumpling - f.id
                store.refreshCases()
                store.showToast("Файл в корзине")
            } catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
        }
    }

    fun trashSelected() {
        val ids = selected.toList()
        scope.launch {
            try {
                repo.trashFiles(ids)
                haptics.warning()
                crumpling = crumpling + ids
                delay(450)
                crumpling = crumpling - ids.toSet()
                store.refreshCases()
                selected = emptySet(); selecting = false
                reload()
                store.showToast("Перемещено в корзину")
            } catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
        }
    }

    fun copyKey() {
        scope.launch {
            try {
                val k = repo.exportKey(caseID)
                com.anasjumabay.lokey.core.secure.ClipboardGuard.copySensitive(ctx, "key", k.keyString)
                store.showToast("Ключ скопирован на 60 секунд")
            } catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
        }
    }

    fun saveKey() {
        scope.launch {
            try {
                val k = repo.exportKey(caseID)
                pendingKey = k.fileData
                keyExporter.launch(k.fileName)
            } catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
        }
    }

    fun rename() {
        val n = newName.trim()
        if (n.isEmpty()) return
        scope.launch {
            try { repo.updateCase(caseID, name = n); store.refreshCases() }
            catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
        }
    }

    fun toggleFavCase() {
        val fav = !(vaultCase?.favorite ?: false)
        scope.launch {
            try { repo.updateCase(caseID, favorite = fav); store.refreshCases() }
            catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
        }
    }

    fun activate(f: VaultFile) {
        store.noteActivity()
        if (selecting) {
            selected = if (f.id in selected) selected - f.id else selected + f.id
            haptics.soft()
        } else router.push(Route.FileViewer(f.id, caseID))
    }

    val actions = remember {
        FileActions(
            onToggleFav = { toggleFav(it) },
            onSelect = { selecting = true; selected = setOf(it.id); haptics.soft() },
            onTrash = { trashOne(it) },
        )
    }

    // ---- эффекты ----
    LaunchedEffect(caseID) {
        reload()
        if (!revealStarted) {
            revealStarted = true
            if (!reduce && files.isNotEmpty()) {
                rev = 0f
                while (rev < 1f) { delay(45); rev = minOf(1f, rev + 0.05f) }
            }
        }
    }
    LaunchedEffect(isUnlocked) {
        if (isUnlocked == false) { ThumbCache.clear(); router.popToRoot() }
    }
    BackHandler(selecting) { selecting = false; selected = emptySet() }

    // ---- вычисляемое ----
    val shown by remember {
        derivedStateOf {
            val q = search.trim()
            files.filter { f ->
                if (category != CaseCategory.All && CaseCategory.of(f.kind) != category) return@filter false
                when (filter) {
                    Extra.All -> {}
                    Extra.Fav -> if (!f.favorite) return@filter false
                    Extra.Offline -> if (!f.offline) return@filter false
                }
                q.isEmpty() || f.name.contains(q, true) || (f.note ?: "").contains(q, true) || (f.ocr ?: "").contains(q, true)
            }
        }
    }
    val counts by remember {
        derivedStateOf {
            val m = mutableMapOf(CaseCategory.All to files.size)
            files.forEach { m[CaseCategory.of(it.kind)] = (m[CaseCategory.of(it.kind)] ?: 0) + 1 }
            m.toMap()
        }
    }

    // ---- разметка ----
    @Composable
    fun Cell(cat: CaseCategory, f: VaultFile, modifier: Modifier = Modifier) {
        val sel = f.id in selected
        when (cat) {
            CaseCategory.Photos -> FileCell(f, selecting, sel, f.id in crumpling, actions, { activate(f) }, modifier) { PhotoThumb(f) }
            CaseCategory.Videos -> FileCell(f, selecting, sel, f.id in crumpling, actions, { activate(f) }, modifier) { VideoCard(f) }
            CaseCategory.Notes -> FileCell(f, selecting, sel, f.id in crumpling, actions, { activate(f) }, modifier) { NoteCard(f) }
            else -> FileRow(f, selecting, sel, f.id in highlighted, f.id in crumpling, rev, actions, { activate(f) }, modifier)
        }
    }

    @Composable
    fun Chunk(cat: CaseCategory, chunk: List<VaultFile>) {
        val cols = chunkSize(cat)
        if (cols == 1) { Cell(cat, chunk[0]); return }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (cat == CaseCategory.Photos) 6.dp else 10.dp), verticalAlignment = Alignment.Top) {
            chunk.forEach { Cell(cat, it, Modifier.weight(1f)) }
            repeat(cols - chunk.size) { Spacer(Modifier.weight(1f)) }
        }
    }

    Box(Modifier.lkScreen()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            // Header
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LkIconButton(Icons.Rounded.ChevronLeft, "Назад", { router.pop() })
                Spacer(Modifier.weight(1f))
                if (selecting) {
                    TextButton(onClick = { selecting = false; selected = emptySet() }, Modifier.heightIn(min = 44.dp)) {
                        Text("Готово", style = lkFont(15, FontWeight.Bold), color = c.accent)
                    }
                } else {
                    val warn = (secondsLeft ?: 99) <= 30
                    if (membersCount > 1) {
                        Row(
                            Modifier.height(44.dp).lkPress({ router.push(Route.CaseMembers(caseID)) }, scale = 0.94f)
                                .clip(CircleShape).background(c.card).border(1.dp, c.border, CircleShape)
                                .padding(horizontal = 12.dp).semantics { contentDescription = "Участники: $membersCount" },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Rounded.Group, null, Modifier.size(15.dp), tint = c.accent)
                            Text("$membersCount", style = lkMono(13, FontWeight.SemiBold), color = c.accent)
                        }
                    }
                    Row(
                        Modifier.height(44.dp).lkPress({
                            scope.launch {
                                try { store.lock(caseID); router.popToRoot() }
                                catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
                            }
                        }, scale = 0.94f)
                            .clip(CircleShape).background(c.card).border(1.dp, c.border, CircleShape)
                            .padding(horizontal = 14.dp).semantics { contentDescription = "Закрыть кейс" },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Rounded.Lock, null, Modifier.size(13.dp), tint = if (warn) c.warn else c.accent)
                        Text("Закрыть · ${secondsLeft?.let { LkFormat.clock(it) } ?: "—"}", style = lkMono(13, FontWeight.SemiBold), color = if (warn) c.warn else c.accent)
                    }
                    Box {
                        Box(
                            Modifier.size(44.dp).lkPress({ headerMenu = true }, scale = 0.9f).clip(CircleShape).background(c.card)
                                .border(1.dp, c.border, CircleShape).semantics { contentDescription = "Меню кейса" },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.MoreHoriz, null, Modifier.size(20.dp), tint = c.text) }
                        DropdownMenu(headerMenu, { headerMenu = false }, containerColor = c.card2) {
                            MenuItem("Переименовать", Icons.Rounded.Edit) { headerMenu = false; newName = vaultCase?.name ?: ""; renaming = true }
                            MenuItem("Скопировать ключ", Icons.Rounded.ContentCopy) { headerMenu = false; copyKey() }
                            MenuItem("Сохранить .key", Icons.Rounded.SaveAlt) { headerMenu = false; saveKey() }
                            MenuItem(if (vaultCase?.favorite == true) "Убрать из избранного" else "В избранное", Icons.Rounded.StarBorder) { headerMenu = false; toggleFavCase() }
                            MenuItem("Поделиться кейсом", Icons.Rounded.PersonAdd) { headerMenu = false; router.push(Route.ShareCase(caseID)) }
                            MenuItem("Выбрать", Icons.Rounded.CheckCircleOutline) { headerMenu = false; selecting = true }
                            MenuItem("Корзина", Icons.Rounded.Delete) { headerMenu = false; router.push(Route.Trash) }
                            MenuItem("Удалить кейс", Icons.Rounded.DeleteForever, danger = true) { headerMenu = false; router.present(Overlay.DeleteCase(caseID)) }
                        }
                    }
                }
            }

            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 150.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item("hero") {
                    Box(Modifier.padding(horizontal = 20.dp).padding(top = 2.dp)) {
                        Hero(vaultCase, files.size, secondsLeft, autoMinutes, reduce)
                    }
                }
                if (files.isNotEmpty() && !hintDismissed) {
                    item("hint") {
                        LkHintBanner("Зажмите файл, чтобы открыть меню: избранное, выбор, корзина.", Icons.Rounded.TouchApp, { hintDismissed = true },
                            Modifier.padding(horizontal = 20.dp))
                    }
                }
                stickyHeader("bar") {
                    StickyBar(search, { search = it; store.noteActivity() }, filter, { filter = it }, counts, category, { category = it })
                }
                when {
                    loading && files.isEmpty() -> item("skeleton") { SkeletonRows(Modifier.padding(horizontal = 20.dp), count = 4, height = 72.dp) }
                    loadError != null && files.isEmpty() -> item("error") {
                        LkErrorBlock(loadError ?: "", { scope.launch { reload() } }, Modifier.padding(top = 30.dp))
                    }
                    shown.isEmpty() -> item("empty") {
                        EmptyBlock(files.isEmpty(), if (files.isEmpty()) "" else if (search.isEmpty() && filter == Extra.All) category.emptyTitle else "Ничего не найдено", reduce)
                    }
                    category == CaseCategory.All -> {
                        CaseCategory.entries.filter { it != CaseCategory.All }.forEach { cat ->
                            val items = shown.filter { CaseCategory.of(it.kind) == cat }
                            if (items.isNotEmpty()) item("sec-${cat.name}") {
                                val limit = sectionLimit(cat)
                                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, null) { category = cat; haptics.soft() },
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(cat.icon, null, Modifier.size(15.dp), tint = cat.tint(c))
                                        Text(cat.title, style = lkFont(17, FontWeight.ExtraBold), color = c.text)
                                        Text("${items.size}", style = lkMono(12, FontWeight.Bold), color = c.muted)
                                        Spacer(Modifier.weight(1f))
                                        if (items.size > limit) {
                                            Text("Все", style = lkFont(13, FontWeight.Bold), color = cat.tint(c))
                                            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(14.dp), tint = cat.tint(c))
                                        }
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(if (cat == CaseCategory.Photos) 6.dp else if (chunkSize(cat) == 1) 8.dp else 10.dp)) {
                                        items.take(limit).chunked(chunkSize(cat)).forEach { Chunk(cat, it) }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        val chunks = shown.chunked(chunkSize(category))
                        items(chunks, key = { ch -> ch.joinToString { it.id } }) { ch ->
                            Box(Modifier.padding(horizontal = 20.dp)) { Chunk(category, ch) }
                        }
                    }
                }
            }
        }

        // Нижняя панель
        Box(Modifier.align(Alignment.BottomCenter)) {
            if (selecting) SelectBar(selected.size, { showMove = true }, { confirmTrash = true })
            else Floating(
                onCamera = { openCamera() },
                menu = uploadMenu, onMenu = { uploadMenu = it },
                onFiles = { uploadMenu = false; store.noteActivity(); fileLauncher.launch(arrayOf("*/*")) },
                onPhotos = { uploadMenu = false; store.noteActivity(); photoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onNote = { uploadMenu = false; showNote = true },
                onSecret = { uploadMenu = false; showSecret = true },
            )
        }
    }

    // ---- диалоги и шторки ----
    if (renaming) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { renaming = false },
            containerColor = c.card, shape = RoundedCornerShape(24.dp),
            title = { Text("Переименовать кейс", style = lkFont(18, FontWeight.ExtraBold), color = c.text) },
            text = { LkTextField("Название", newName, { newName = it }) },
            confirmButton = { TextButton({ renaming = false; rename() }) { Text("Сохранить", style = lkFont(15, FontWeight.Bold), color = c.accent) } },
            dismissButton = { TextButton({ renaming = false }) { Text("Отмена", style = lkFont(15, FontWeight.Bold), color = c.text2) } },
        )
    }
    if (confirmTrash) {
        LkConfirmDialog(
            "Переместить в корзину?", "Файлы можно восстановить в течение 30 дней.", "В корзину (${selected.size})",
            { confirmTrash = false; trashSelected() }, { confirmTrash = false }, destructive = true,
        )
    }
    if (showNote) NoteSheet({ showNote = false }) { name, text ->
        val d = text.toByteArray(Charsets.UTF_8)
        startUpload(listOf(UploadItem(name, FileKind.Note, d, d.size.toLong())))
    }
    if (showSecret) SecretSheet({ showSecret = false }) { kind, name, body ->
        val d = body.toByteArray(Charsets.UTF_8)
        startUpload(listOf(UploadItem(name, kind, d, d.size.toLong())))
    }
    if (showMove) MoveSheet(caseID, selected.toList(), { showMove = false }) {
        selected = emptySet(); selecting = false; reload()
    }
    upload?.let { m ->
        UploadSheet(m) { upload = null; scope.launch { reload() } }
    }
}

private fun chunkSize(c: CaseCategory) = when (c) { CaseCategory.Photos -> 3; CaseCategory.Videos, CaseCategory.Notes -> 2; else -> 1 }
private fun sectionLimit(c: CaseCategory) = when (c) { CaseCategory.Photos -> 6; CaseCategory.Videos, CaseCategory.Notes -> 2; else -> 3 }

// ---------------- Hero ----------------

@Composable
private fun Hero(vaultCase: VaultCase?, fileCount: Int, left: Int?, autoMinutes: Int, reduce: Boolean) {
    val c = LocalLk.current
    val tint = vaultCase?.level?.tint(c) ?: c.accent
    val total = maxOf(autoMinutes, 1) * 60
    val warn = (left ?: 99) <= 30
    val barColor = if (warn) c.warn else tint
    val fraction by animateFloatAsState(left?.let { (it.toFloat() / total).coerceIn(0f, 1f) } ?: 0f, tween(1000, easing = LinearEasing), label = "autolock")
    val pulse = if (reduce) 0f else {
        val t = rememberInfiniteTransition(label = "pulse")
        val v by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800), RepeatMode.Restart), label = "p")
        v
    }
    val shape = RoundedCornerShape(26.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.16f), c.card, c.card)))
            .border(1.dp, tint.copy(alpha = 0.22f), shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(66.dp), contentAlignment = Alignment.Center) {
                if (!reduce) Box(Modifier.size(66.dp).scale(1f + 0.35f * pulse).alpha(0.9f * (1f - pulse)).border(1.5.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(22.dp)))
                Box(
                    Modifier.size(66.dp).clip(RoundedCornerShape(22.dp))
                        .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.28f), tint.copy(alpha = 0.08f))))
                        .border(1.dp, tint.copy(alpha = 0.4f), RoundedCornerShape(22.dp)),
                    contentAlignment = Alignment.Center,
                ) { Icon((vaultCase?.icon ?: com.anasjumabay.lokey.domain.CaseIcon.Key).icon(), null, Modifier.size(27.dp), tint = tint) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                vaultCase?.level?.let { LevelTag(it.title, tint) }
                Text(vaultCase?.name ?: "Кейс", style = lkFont(28, FontWeight.ExtraBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("$fileCount", Fmt.plural(fileCount), Icons.Rounded.FileCopy, tint, Modifier.weight(1f))
            StatTile(LkFormat.bytes(vaultCase?.bytes ?: 0), "в шифртексте", Icons.Rounded.Storage, tint, Modifier.weight(1f))
            StatTile("OK", "целостность", Icons.Rounded.VerifiedUser, c.accent, Modifier.weight(1f))
        }
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Timer, null, Modifier.size(14.dp), tint = c.muted)
                Text("Автоблокировка", Modifier.padding(start = 5.dp), style = lkFont(12, FontWeight.SemiBold), color = c.muted)
                Spacer(Modifier.weight(1f))
                Text(left?.let { LkFormat.clock(it) } ?: "—", style = lkMono(13, FontWeight.Bold), color = barColor)
            }
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(c.ink.copy(alpha = 0.08f))) {
                Box(
                    Modifier.fillMaxWidth(fraction).widthIn(min = 6.dp).height(6.dp).clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(barColor.copy(alpha = 0.6f), barColor))),
                )
            }
        }
    }
}

@Composable
private fun StatTile(value: String, label: String, icon: ImageVector, tint: Color, modifier: Modifier) {
    val c = LocalLk.current
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.fillMaxSize().clip(shape).background(if (c.isDark) Color(0xFF0A0C0F) else Color(0xFFE9ECEF))
            .border(1.dp, c.ink.copy(alpha = 0.05f), shape).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, Modifier.size(14.dp), tint = tint)
        Text(value, style = lkFont(18, FontWeight.ExtraBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, style = lkFont(11, FontWeight.SemiBold), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------------- Закреплённая панель ----------------

@Composable
private fun StickyBar(
    search: String, onSearch: (String) -> Unit,
    filter: Extra, onFilter: (Extra) -> Unit,
    counts: Map<CaseCategory, Int>, category: CaseCategory, onCategory: (CaseCategory) -> Unit,
) {
    val c = LocalLk.current
    var focused by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val border by animateColorAsState(if (focused) c.accent.copy(alpha = 0.7f) else c.ink.copy(alpha = 0.1f), tween(200), label = "sb")
    Column(Modifier.fillMaxWidth().background(c.bg.copy(alpha = 0.94f)).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape).background(c.card)
                    .border(if (focused) 1.5.dp else 1.dp, border, CircleShape).padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), tint = if (focused) c.accent else c.muted)
                Box(Modifier.weight(1f)) {
                    val style = lkFont(16, FontWeight.Medium).copy(color = c.text)
                    if (search.isEmpty()) Text("Поиск в кейсе", style = style.copy(color = c.muted))
                    BasicTextField(
                        search, onSearch, Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
                        textStyle = style, singleLine = true, cursorBrush = SolidColor(c.accent),
                    )
                }
                if (search.isNotEmpty()) {
                    Box(
                        Modifier.size(44.dp).clickable(remember { MutableInteractionSource() }, null) { onSearch("") }.semantics { contentDescription = "Очистить" },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.Close, null, Modifier.size(18.dp), tint = c.muted) }
                } else Spacer(Modifier.width(14.dp))
            }
            Box {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(c.card).border(1.dp, c.ink.copy(alpha = 0.1f), CircleShape)
                        .clickable(remember { MutableInteractionSource() }, null) { menu = true }.semantics { contentDescription = "Фильтр" },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.FilterList, null, Modifier.size(20.dp), tint = if (filter == Extra.All) c.text2 else c.accent) }
                DropdownMenu(menu, { menu = false }, containerColor = c.card2) {
                    Text("Показывать", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = lkFont(12, FontWeight.Bold), color = c.muted)
                    Extra.entries.forEach { e ->
                        DropdownMenuItem(
                            text = { Text(e.title, style = lkFont(15, FontWeight.SemiBold), color = c.text) },
                            trailingIcon = { if (e == filter) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = c.accent) },
                            onClick = { menu = false; onFilter(e) },
                        )
                    }
                }
            }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(CaseCategory.entries.toList()) { cat ->
                val n = counts[cat] ?: 0
                val on = cat == category
                val bg by animateColorAsState(if (on) cat.tint(c) else c.ink.copy(alpha = 0.06f), tween(200), label = "chip")
                val fg = if (on) c.bg else if (n == 0 && cat != CaseCategory.All) c.muted.copy(alpha = 0.6f) else c.text2
                Row(
                    Modifier.height(40.dp).lkPress({ onCategory(cat) }, scale = 0.94f, role = androidx.compose.ui.semantics.Role.Tab)
                        .clip(CircleShape).background(bg).padding(horizontal = 13.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(cat.icon, null, Modifier.size(16.dp), tint = fg)
                    Text(cat.title, style = lkFont(13, if (on) FontWeight.ExtraBold else FontWeight.Bold), color = fg)
                    if (n > 0) Text("$n", Modifier.alpha(0.75f), style = lkMono(11, FontWeight.Bold), color = fg)
                }
            }
        }
    }
}

// ---------------- Состояния и нижние панели ----------------

@Composable
private fun EmptyBlock(noFiles: Boolean, title: String, reduce: Boolean) {
    val c = LocalLk.current
    val dy = if (reduce) 0f else {
        val t = rememberInfiniteTransition(label = "float")
        val v by t.animateFloat(0f, -6f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "y")
        v
    }
    Column(Modifier.fillMaxWidth().padding(top = 22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(110.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
            Icon(if (noFiles) Icons.Rounded.Inbox else Icons.Rounded.Search, null, Modifier.size(40.dp).androidxOffset(dy), tint = c.accent)
        }
        Text(if (noFiles) "В кейсе пока нет файлов" else title, style = lkFont(18, FontWeight.ExtraBold), color = c.text, textAlign = TextAlign.Center)
        Text(
            if (noFiles) "Снимите документ или загрузите файл: он сразу зашифруется на телефоне." else "Попробуйте другой запрос или фильтр.",
            Modifier.padding(horizontal = 40.dp), style = lkFont(14, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center,
        )
    }
}

private fun Modifier.androidxOffset(dy: Float): Modifier = this.graphicsLayer { translationY = dy.dp.toPx() }

@Composable
private fun Floating(
    onCamera: () -> Unit, menu: Boolean, onMenu: (Boolean) -> Unit,
    onFiles: () -> Unit, onPhotos: () -> Unit, onNote: () -> Unit, onSecret: () -> Unit,
) {
    val c = LocalLk.current
    Box(
        Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, c.bg.copy(alpha = 0.9f), c.bg)))
            .navigationBarsPadding().padding(horizontal = 20.dp).padding(top = 28.dp, bottom = 12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).heightIn(min = 56.dp).lkPress(onCamera).clip(CircleShape).background(c.card)
                    .border(1.dp, c.ink.copy(alpha = 0.12f), CircleShape),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(20.dp), tint = c.text)
                Text("Снять", Modifier.padding(start = 8.dp), style = lkFont(16, FontWeight.Bold), color = c.text)
            }
            Box(Modifier.weight(1f)) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).lkPress({ onMenu(true) }).clip(CircleShape).background(c.accent),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.UploadFile, null, Modifier.size(20.dp), tint = c.bg)
                    Text("Загрузить", Modifier.padding(start = 8.dp), style = lkFont(17, FontWeight.ExtraBold), color = c.bg)
                }
                DropdownMenu(menu, { onMenu(false) }, containerColor = c.card2) {
                    MenuItem("Файлы", Icons.Rounded.Folder, onClick = onFiles)
                    MenuItem("Фото", com.anasjumabay.lokey.domain.FileKind.Jpg.icon(), onClick = onPhotos)
                    MenuItem("Заметка", com.anasjumabay.lokey.domain.FileKind.Note.icon(), onClick = onNote)
                    MenuItem("Пароль / карта", com.anasjumabay.lokey.domain.FileKind.Password.icon(), onClick = onSecret)
                }
            }
        }
    }
}

@Composable
private fun SelectBar(count: Int, onMove: () -> Unit, onTrash: () -> Unit) {
    val c = LocalLk.current
    Column(
        Modifier.fillMaxWidth().background(c.bg.copy(alpha = 0.96f)).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Выбрано: $count", style = lkFont(13, FontWeight.Bold), color = c.accent)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SecondaryButton("Переместить", onMove, Modifier.weight(1f), enabled = count > 0)
            SecondaryButton("В корзину", onTrash, Modifier.weight(1f), enabled = count > 0, tint = c.danger)
        }
    }
}
