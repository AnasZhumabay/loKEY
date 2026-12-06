package com.anasjumabay.lokey.ui.screens.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import android.content.ClipData
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.graphics.graphicsLayer
import com.anasjumabay.lokey.ui.components.LockWaveStamp
import com.anasjumabay.lokey.ui.components.PullKeyRefreshBox
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anasjumabay.lokey.domain.SecurityLevel
import com.anasjumabay.lokey.domain.VaultCase
import com.anasjumabay.lokey.domain.VaultFile
import com.anasjumabay.lokey.ui.components.AutoLockPill
import com.anasjumabay.lokey.ui.components.BrandMark
import com.anasjumabay.lokey.ui.components.BrandWordmark
import com.anasjumabay.lokey.ui.components.LevelTag
import com.anasjumabay.lokey.ui.components.LkChip
import com.anasjumabay.lokey.ui.components.LkFormat
import com.anasjumabay.lokey.ui.components.LkIconButton
import com.anasjumabay.lokey.ui.components.PrimaryButton
import com.anasjumabay.lokey.ui.components.SecondaryButton
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.components.lkPress
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.components.lkShimmer
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRepository
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.nav.AppTab
import com.anasjumabay.lokey.ui.nav.Overlay
import com.anasjumabay.lokey.ui.nav.Route
import com.anasjumabay.lokey.app.securityItems
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkFont
import com.anasjumabay.lokey.ui.theme.lkMono
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

private enum class CaseFilter(val title: String) { All("Все"), Open("Открытые"), Locked("Закрытые"), Favorites("Избранное") }
private enum class CaseSort(val title: String) { Name("По имени"), Date("По дате"), Size("По размеру"), Level("По уровню защиты") }
private enum class Chooser(val title: String) { Quick("В какой кейс?"), Unlock("Какой кейс открыть?") }
private data class RecentFile(val file: VaultFile, val caseName: String)

/** Вкладка «Кейсы» (iOS HomeView). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen() {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val repo = LocalRepository.current
    val router = LocalRouter.current
    val scope = rememberCoroutineScope()

    val allCases by store.cases.collectAsState()
    val archivedIds by store.archivedCaseIDs.collectAsState()
    // Сетка и счётчики — только активные кейсы; архивные видны в Настройки → Архив.
    val cases = remember(allCases, archivedIds) { allCases.filter { it.id !in archivedIds } }
    val storage by store.storage.collectAsState()
    val secs by store.secondsUntilAutoLock.collectAsState()
    val autoMin by store.autoLockMinutes.collectAsState()
    val account by store.account.collectAsState()
    val lockWave by store.lockWave.collectAsState()
    val biometrics by store.biometricsEnabled.collectAsState()
    val keysSaved by store.keysSaved.collectAsState()

    var filter by remember { mutableStateOf(CaseFilter.All) }
    var sort by remember { mutableStateOf(CaseSort.Date) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var chooser by remember { mutableStateOf<Chooser?>(null) }
    var chooserIsUpload by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<VaultCase?>(null) }
    var renameText by remember { mutableStateOf("") }
    var recents by remember { mutableStateOf<List<RecentFile>>(emptyList()) }
    var fileHits by remember { mutableStateOf<List<RecentFile>>(emptyList()) }
    var plateHidden by remember { mutableStateOf(false) }
    var draggedFileId by remember { mutableStateOf<String?>(null) }


    val unlocked = cases.filter { it.isUnlocked }
    val openIds = unlocked.map { it.id }

    suspend fun loadRecents() {
        val out = mutableListOf<RecentFile>()
        for (cs in store.unlockedCases) {
            try { repo.listFiles(cs.id).forEach { out += RecentFile(it, cs.name) } }
            catch (e: CancellationException) { throw e } catch (_: Exception) {}
        }
        recents = out.sortedByDescending { it.file.createdAt }.take(8)
    }

    fun dropOn(cs: VaultCase, fileId: String): Boolean {
        draggedFileId = null
        if (!cs.isUnlocked) { store.showToast("Сначала откройте «${cs.name}»", isError = true); return false }
        scope.launch {
            try {
                repo.moveFiles(listOf(fileId), cs.id)
                store.refreshCases(); loadRecents()
                store.showToast("Перемещено в «${cs.name}»")
            } catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
        }
        return true
    }

    LaunchedEffect(Unit) { store.refreshCases(); loaded = true }
    LaunchedEffect(openIds) { loadRecents() }
    LaunchedEffect(query, openIds) {
        val t = query.trim()
        if (t.isEmpty()) { fileHits = emptyList(); return@LaunchedEffect }
        delay(250)
        val out = mutableListOf<RecentFile>()
        for (cs in store.unlockedCases) {
            try {
                repo.listFiles(cs.id).filter { it.name.contains(t, true) || (it.note ?: "").contains(t, true) }
                    .forEach { out += RecentFile(it, cs.name) }
            } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        }
        fileHits = out
    }

    fun matches(cs: VaultCase, f: CaseFilter) = when (f) {
        CaseFilter.All -> true
        CaseFilter.Open -> cs.isUnlocked
        CaseFilter.Locked -> !cs.isUnlocked
        CaseFilter.Favorites -> cs.favorite
    }
    val visible = run {
        val q = query.trim()
        val list = cases.filter { matches(it, filter) && (q.isEmpty() || it.name.contains(q, true)) }
        when (sort) {
            CaseSort.Name -> list.sortedBy { it.name.lowercase() }
            CaseSort.Date -> list.sortedByDescending { it.updatedAt }
            CaseSort.Size -> list.sortedByDescending { it.bytes }
            CaseSort.Level -> {
                fun rank(l: SecurityLevel) = when (l) { SecurityLevel.Critical -> 0; SecurityLevel.Sensitive -> 1; else -> 2 }
                list.sortedWith(compareBy({ rank(it.level) }, { it.name }))
            }
        }
    }

    fun chooseUnlock() {
        val locked = cases.filter { !it.isUnlocked }
        if (locked.size == 1) router.push(Route.Unlock(locked[0].id))
        else if (locked.size > 1) chooser = Chooser.Unlock
    }
    fun quickTarget(upload: Boolean) {
        val open = store.unlockedCases
        when (open.size) {
            0 -> store.showToast("Сначала откройте кейс", isError = true)
            1 -> router.push(Route.VaultCase(open[0].id))
            else -> { chooserIsUpload = upload; chooser = Chooser.Quick }
        }
    }
    fun toggleFavorite(cs: VaultCase) {
        scope.launch {
            try { repo.updateCase(cs.id, favorite = !cs.favorite); store.refreshCases() }
            catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
        }
    }

    Box(Modifier.lkScreen()) {
        PullKeyRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                scope.launch {
                    refreshing = true
                    store.refreshCases(); loadRecents()
                    delay(400)
                    refreshing = false
                }
            },
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
        ) {
            if (loaded && cases.isEmpty()) {
                EmptyHome(onAccount = { router.selectTab(AppTab.Settings) }, onNew = { router.present(Overlay.NewCase) })
            } else {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 124.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Шапка
                    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            BrandMark(height = 36.dp)
                            BrandWordmark(size = 22f)
                        }
                        Spacer(Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LkIconButton(
                                if (searching) Icons.Rounded.Close else Icons.Rounded.Search,
                                if (searching) "Закрыть поиск" else "Поиск",
                                onClick = { searching = !searching; if (!searching) query = "" },
                            )
                            com.anasjumabay.lokey.ui.screens.chat.ChatHeaderButton()
                            LkIconButton(Icons.Rounded.Person, "Аккаунт", onClick = { router.selectTab(AppTab.Settings) })
                        }
                    }

                    // Приветствие
                    val h = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
                    val greeting = if (h < 5) "Доброй ночи" else if (h < 12) "Доброе утро" else if (h < 18) "Добрый день" else "Добрый вечер"
                    Row(Modifier.padding(horizontal = 2.dp).offset(y = (-4).dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(greeting, style = lkFont(14, FontWeight.SemiBold), color = c.text2)
                        account?.username?.let { Text("@$it", style = lkFont(14, FontWeight.Bold), color = c.accent) }
                    }

                    if (searching) {
                        SearchField(query, { query = it })
                        if (query.isNotEmpty()) FileResults(fileHits, store.unlockedCases.isEmpty()) { r ->
                            router.push(Route.FileViewer(r.file.id, r.file.caseID))
                        }
                    }

                    Hero(
                        cases = cases, unlocked = unlocked.size, secs = secs, autoMin = autoMin,
                        used = storage?.usedBytes ?: 0L, limit = storage?.limitBytes ?: 0L,
                        segments = storage?.perCase?.filter { it.bytes > 0 }?.map { it.bytes } ?: emptyList(),
                        onLockAll = { scope.launch { try { store.lockAll() } catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) } } },
                        onUnlock = { chooseUnlock() },
                    )

                    // Быстрые действия
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        QuickTile(Icons.Rounded.PhotoCamera, "Камера", Modifier.weight(1f)) { quickTarget(false) }
                        QuickTile(Icons.Rounded.FileUpload, "Загрузить", Modifier.weight(1f)) { quickTarget(true) }
                        QuickTile(Icons.Rounded.CreateNewFolder, "Новый кейс", Modifier.weight(1f)) { router.present(Overlay.NewCase) }
                    }

                    if (!searching) com.anasjumabay.lokey.ui.screens.chat.ChatStripCard()

                    if (!searching) {
                        val hideNames by store.hideNamesInWidgets.collectAsState()
                        val secItems = remember(biometrics, keysSaved, account, autoMin, hideNames) { store.securityItems }
                        val todo = secItems.count { !it.done }
                        if (todo > 0 && !plateHidden) {
                            SecurityPlate(todo, secItems.size, onOpen = { router.push(Route.AccountCenter) }, onHide = { plateHidden = true })
                        }
                        if (com.anasjumabay.lokey.ui.screens.recap.RecapSeason.isOpen()) {
                            com.anasjumabay.lokey.ui.screens.recap.RecapHomeCard { router.present(Overlay.Recap) }
                        }
                        if (recents.isNotEmpty()) RecentRibbon(recents, onDragStart = { draggedFileId = it }, onDragEnd = { draggedFileId = null }) { router.push(Route.FileViewer(it.file.id, it.file.caseID)) }
                    }

                    // Заголовок секции
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row {
                            Text("Кейсы ", style = lkFont(22, FontWeight.ExtraBold), color = c.text)
                            Text("${cases.size}", style = lkFont(22, FontWeight.ExtraBold), color = c.muted)
                        }
                        Spacer(Modifier.weight(1f))
                        var menu by remember { mutableStateOf(false) }
                        Box {
                            Box(
                                Modifier.heightIn(min = 44.dp).clickable(remember { MutableInteractionSource() }, null) { menu = true },
                                contentAlignment = Alignment.Center,
                            ) { Text("Сортировка", style = lkFont(14, FontWeight.SemiBold), color = c.accent) }
                            DropdownMenu(menu, { menu = false }, containerColor = c.card2) {
                                CaseSort.entries.forEach { s ->
                                    DropdownMenuItem(
                                        text = { Text(s.title, style = lkFont(15, if (s == sort) FontWeight.Bold else FontWeight.Medium), color = if (s == sort) c.accent else c.text) },
                                        onClick = { sort = s; menu = false },
                                    )
                                }
                            }
                        }
                    }

                    // Чипы
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CaseFilter.entries.forEach { f ->
                            LkChip(f.title, filter == f, { filter = f }, count = cases.count { matches(it, f) })
                        }
                    }

                    if (!loaded && cases.isEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            repeat(2) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    repeat(2) { Box(Modifier.weight(1f).height(156.dp).clip(RoundedCornerShape(24.dp)).background(c.card).lkShimmer()) }
                                }
                            }
                        }
                    } else if (visible.isEmpty()) {
                        Box(
                            Modifier.fillMaxWidth().padding(vertical = 0.dp).height(84.dp).dashedBorder(c.ink.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(if (query.isEmpty()) "Нет кейсов в этом фильтре" else "Ничего не найдено", style = lkFont(14, FontWeight.SemiBold), color = c.muted)
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            visible.chunked(2).forEachIndexed { row, pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    pair.forEachIndexed { col, cs ->
                                        CaseCard(
                                            cs, Modifier.weight(1f), secs, lockWave, delayIndex = row * 2 + col, draggedFileId = draggedFileId,
                                            onDropFile = { id -> dropOn(cs, id) },
                                            onOpen = { if (cs.isUnlocked) router.push(Route.VaultCase(cs.id)) else router.push(Route.Unlock(cs.id)) },
                                            onRename = { renameText = cs.name; renameTarget = cs },
                                            onFavorite = { toggleFavorite(cs) },
                                            onToggleLock = {
                                                if (cs.isUnlocked) scope.launch {
                                                    try { store.lock(cs.id) } catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
                                                } else router.push(Route.Unlock(cs.id))
                                            },
                                            onDelete = { router.present(Overlay.DeleteCase(cs.id)) },
                                            onArchive = {
                                                store.setArchived(cs.id, true)
                                                store.showToast("«${cs.name}» в архиве · Настройки → Архив")
                                            },
                                        )
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Выбор кейса
    chooser?.let { ch ->
        val list = if (ch == Chooser.Unlock) cases.filter { !it.isUnlocked } else store.unlockedCases
        AlertDialog(
            onDismissRequest = { chooser = null },
            containerColor = c.card,
            title = { Text(ch.title, style = lkFont(18, FontWeight.ExtraBold), color = c.text) },
            text = {
                Column {
                    list.forEach { cs ->
                        Text(
                            cs.name, Modifier.fillMaxWidth().heightIn(min = 44.dp)
                                .clickable(remember { MutableInteractionSource() }, null) {
                                    chooser = null
                                    if (ch == Chooser.Unlock) router.push(Route.Unlock(cs.id)) else router.push(Route.VaultCase(cs.id))
                                }.padding(vertical = 12.dp),
                            style = lkFont(16, FontWeight.SemiBold), color = c.text,
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton({ chooser = null }) { Text("Отмена", color = c.accent, style = lkFont(15, FontWeight.Bold)) } },
        )
    }

    // Переименование
    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = c.card,
            title = { Text("Переименовать кейс", style = lkFont(18, FontWeight.ExtraBold), color = c.text) },
            text = {
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp))
                        .border(1.dp, c.ink.copy(alpha = 0.1f), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        renameText, { renameText = it }, singleLine = true,
                        textStyle = lkFont(16, FontWeight.Medium).copy(color = c.text),
                        cursorBrush = SolidColor(c.accent),
                        decorationBox = { inner -> if (renameText.isEmpty()) Text("Название", style = lkFont(16, FontWeight.Medium), color = c.muted); inner() },
                    )
                }
            },
            confirmButton = {
                TextButton({
                    val name = renameText.trim()
                    renameTarget = null
                    if (name.isNotEmpty() && name != target.name) scope.launch {
                        try { repo.updateCase(target.id, name = name); store.refreshCases() }
                        catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
                    }
                }) { Text("Сохранить", color = c.accent, style = lkFont(15, FontWeight.Bold)) }
            },
            dismissButton = { TextButton({ renameTarget = null }) { Text("Отмена", color = c.muted, style = lkFont(15, FontWeight.SemiBold)) } },
        )
    }
}

private fun Modifier.dashedBorder(color: Color): Modifier = this.drawBehind {
    drawRoundRect(color, cornerRadius = CornerRadius(24.dp.toPx()), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val c = LocalLk.current
    Row(
        Modifier.fillMaxWidth().height(48.dp).lkCard(16.dp, stroke = c.ink.copy(alpha = 0.1f)).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), tint = c.muted)
        Box(Modifier.weight(1f)) {
            BasicTextField(
                query, onChange, Modifier.fillMaxWidth(), singleLine = true,
                textStyle = lkFont(16, FontWeight.Medium).copy(color = c.text),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
                decorationBox = { inner -> if (query.isEmpty()) Text("Поиск по кейсам и файлам", style = lkFont(16, FontWeight.Medium), color = c.muted); inner() },
            )
        }
        if (query.isNotEmpty()) {
            Icon(Icons.Rounded.Cancel, "Очистить", Modifier.size(20.dp).clickable(remember { MutableInteractionSource() }, null) { onChange("") }, tint = c.muted)
        }
    }
}

@Composable
private fun FileResults(hits: List<RecentFile>, noOpenCases: Boolean, onOpen: (RecentFile) -> Unit) {
    val c = LocalLk.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("ФАЙЛЫ В ОТКРЫТЫХ КЕЙСАХ", style = lkFont(11, FontWeight.ExtraBold).copy(letterSpacing = 1.sp), color = c.muted)
        if (hits.isEmpty()) {
            Text(
                if (noOpenCases) "Откройте кейс, чтобы искать по его файлам." else "Файлов с таким названием нет.",
                style = lkFont(13, FontWeight.Medium), color = c.muted,
            )
        } else {
            Column(Modifier.fillMaxWidth().lkCard(20.dp).padding(horizontal = 12.dp)) {
                hits.take(8).forEachIndexed { i, r ->
                    Row(
                        Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, null) { onOpen(r) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val tint = r.file.kind.tint(c)
                        Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                            Icon(r.file.kind.vector(), null, Modifier.size(16.dp), tint = tint)
                        }
                        Column {
                            Text(r.file.name, style = lkFont(14, FontWeight.Bold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(r.caseName, style = lkFont(12, FontWeight.Medium), color = c.muted)
                        }
                    }
                    if (i < minOf(hits.size, 8) - 1) Box(Modifier.padding(start = 46.dp).fillMaxWidth().height(1.dp).background(c.ink.copy(alpha = 0.06f)))
                }
            }
        }
    }
}

@Composable
private fun Hero(
    cases: List<VaultCase>, unlocked: Int, secs: Int?, autoMin: Int,
    used: Long, limit: Long, segments: List<Long>,
    onLockAll: () -> Unit, onUnlock: () -> Unit,
) {
    val c = LocalLk.current
    val ink = c.bg
    val sub = if (cases.isEmpty()) "Создайте первый кейс" else if (unlocked == 0) "Все кейсы защищены"
    else if (unlocked == cases.size) "Все кейсы открыты" else "Остальные защищены"
    val limitSafe = maxOf(if (limit > 0) limit else 1_000_000_000L, 1L)
    val barIn = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(300); barIn.animateTo(1f, tween(900)) }
    val shape = RoundedCornerShape(28.dp)

    Box(Modifier.fillMaxWidth().clip(shape).background(c.accent, shape)) {
        BrandMark(Modifier.align(Alignment.BottomEnd).offset(x = 70.dp, y = 52.dp).alpha(0.13f), height = 170.dp, stem = ink, ring = ink)
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.VerifiedUser, null, Modifier.size(16.dp), tint = ink)
                    Text("Защита активна · AES-256", style = lkFont(13, FontWeight.Bold), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp))
                AutoLockPill(secs, maxOf(autoMin, 1) * 60)
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("$unlocked", style = lkFont(68f, FontWeight.ExtraBold, (-3.4).sp), color = ink)
                        Text("из ${cases.size} открыто", Modifier.padding(bottom = 10.dp).alpha(0.72f), style = lkFont(18, FontWeight.Bold), color = ink, maxLines = 1)
                    }
                    Text(sub, Modifier.alpha(0.78f), style = lkFont(14, FontWeight.SemiBold), color = ink)
                }
                if (unlocked > 0) {
                    HeroButton("Закрыть все", Icons.Rounded.Lock, onLockAll)
                } else if (cases.isNotEmpty()) {
                    HeroButton("Биометрия", Icons.Rounded.Fingerprint, onUnlock)
                }
            }
            // Полоса хранилища
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val op = floatArrayOf(1f, 0.72f, 0.55f, 0.4f, 0.3f)
                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(ink.copy(alpha = 0.14f))) {
                    Row(Modifier.fillMaxWidth().clip(CircleShape).drawBehind { }, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        segments.forEachIndexed { i, b ->
                            val frac = (b.toFloat() / limitSafe).coerceIn(0f, 1f) * barIn.value
                            Box(Modifier.fillMaxWidth(frac.coerceAtLeast(0.004f)).height(8.dp).background(ink.copy(alpha = op[minOf(i, op.size - 1)])))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    Text("${LkFormat.bytes(used)} из ${LkFormat.bytes(limitSafe)}", style = lkMono(12, FontWeight.Bold), color = ink, maxLines = 1)
                    Spacer(Modifier.weight(1f))
                    Text("${LkFormat.bytes(maxOf(0L, limitSafe - used))} свободно", Modifier.alpha(0.78f), style = lkMono(12, FontWeight.Bold), color = ink, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun HeroButton(title: String, icon: ImageVector, onClick: () -> Unit) {
    val c = LocalLk.current
    Row(
        Modifier.height(44.dp).lkPress(onClick).clip(CircleShape).background(c.bg).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = c.text)
        Text(title, style = lkFont(14, FontWeight.Bold), color = c.text, maxLines = 1)
    }
}

@Composable
private fun QuickTile(icon: ImageVector, title: String, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalLk.current
    Column(
        modifier.height(76.dp).lkPress(onClick).lkCard(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = c.accent)
        Text(title, style = lkFont(13, FontWeight.SemiBold), color = c.text, maxLines = 1)
    }
}

@Composable
private fun SecurityPlate(todo: Int, total: Int, onOpen: () -> Unit, onHide: () -> Unit) {
    val c = LocalLk.current
    val shape = RoundedCornerShape(20.dp)
    val score = 1f - todo.toFloat() / total
    Row(
        Modifier.fillMaxWidth().clip(shape).background(c.warn.copy(alpha = 0.07f)).border(1.dp, c.warn.copy(alpha = 0.3f), shape)
            .clickable(remember { MutableInteractionSource() }, null, onClick = onOpen)
            .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(44.dp).drawBehind {
            drawCircle(c.ink.copy(alpha = 0.1f), style = Stroke(4.dp.toPx()))
            drawArc(c.warn, -90f, 360f * score, false, style = Stroke(4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Shield, null, Modifier.size(16.dp), tint = c.warn) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Усильте защиту", style = lkFont(15, FontWeight.ExtraBold), color = c.text)
            Text("Осталось шагов: $todo", style = lkFont(12, FontWeight.Medium), color = c.muted)
        }
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(16.dp), tint = c.muted)
        Box(Modifier.size(32.dp, 44.dp).clickable(remember { MutableInteractionSource() }, null, onClick = onHide), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, "Скрыть", Modifier.size(14.dp), tint = c.muted)
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun RecentRibbon(items: List<RecentFile>, onDragStart: (String) -> Unit, onDragEnd: () -> Unit, onOpen: (RecentFile) -> Unit) {
    val c = LocalLk.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Недавние файлы", style = lkFont(17, FontWeight.ExtraBold), color = c.text)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items.forEach { r ->
                val tint = r.file.kind.tint(c)
                Column(Modifier.size(150.dp, 130.dp).lkPress({ onOpen(r) }, 0.96f)
                    .dragAndDropSource {
                        detectTapGestures(onLongPress = {
                            onDragStart(r.file.id)
                            startTransfer(DragAndDropTransferData(ClipData.newPlainText("lokey-file", r.file.id)))
                        })
                    }
                    .lkCard(20.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                        Icon(r.file.kind.vector(), null, Modifier.size(18.dp), tint = tint)
                    }
                    Spacer(Modifier.weight(1f))
                    Text(r.file.name, style = lkFont(13, FontWeight.Bold), color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(r.caseName, style = lkFont(11, FontWeight.SemiBold), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun CaseCard(
    cs: VaultCase, modifier: Modifier, secs: Int?, lockWave: Int, delayIndex: Int,
    draggedFileId: String?, onDropFile: (String) -> Unit,
    onOpen: () -> Unit, onRename: () -> Unit, onFavorite: () -> Unit, onToggleLock: () -> Unit, onDelete: () -> Unit,
    onArchive: () -> Unit,
) {
    val c = LocalLk.current
    val tint = cs.level.tint(c)
    var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(24.dp)
    var hover by remember { mutableStateOf(false) }
    val swallow = remember { Animatable(1f) }
    val curDragged by rememberUpdatedState(draggedFileId)
    val curDrop by rememberUpdatedState(onDropFile)
    val hoverScale by animateFloatAsState(if (hover) 1.06f else 1f, tween(180), label = "hover")
    val bounce = rememberInfiniteTransition(label = "tray").animateFloat(0f, -6f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "b")
    val pulseScope = rememberCoroutineScope()
    fun pulse() { if (!cs.isUnlocked) return; pulseScope.launch { swallow.animateTo(0.92f, tween(110)); swallow.animateTo(1.0f, spring(0.4f, 400f)) } }
    val curPulse by rememberUpdatedState(::pulse)
    val dropTarget = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { hover = true }
            override fun onExited(event: DragAndDropEvent) { hover = false }
            override fun onEnded(event: DragAndDropEvent) { hover = false }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                hover = false
                val id = curDragged ?: event.toAndroidDragEvent().clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
                    ?: return false
                curDrop(id)
                curPulse()
                return true
            }
        }
    }
    Box(modifier.graphicsLayer { scaleX = hoverScale * swallow.value; scaleY = hoverScale * swallow.value }
        .dragAndDropTarget(shouldStartDragAndDrop = { it.mimeTypes().any { m -> m.startsWith("text/") } }, target = dropTarget)) {
        Box(
            Modifier.fillMaxWidth().height(156.dp)
                .lkPress(onOpen, onLongClick = { menu = true })
                .lkCard(24.dp, stroke = if (cs.isUnlocked) c.accent.copy(alpha = 0.3f) else c.borderSoft),
        ) {
            Box(Modifier.align(Alignment.TopCenter).padding(horizontal = 14.dp).fillMaxWidth().height(3.dp)
                .clip(RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp)).background(tint))
            Column(Modifier.fillMaxSize().padding(14.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Box(
                        Modifier.size(42.dp).clip(RoundedCornerShape(14.dp))
                            .background(if (cs.isUnlocked) c.accent.copy(alpha = 0.14f) else c.ink.copy(alpha = 0.06f)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(cs.icon.vector(), null, Modifier.size(20.dp), tint = if (cs.isUnlocked) c.accent else c.text2) }
                    Spacer(Modifier.weight(1f))
                    if (cs.isUnlocked) {
                        Row(
                            Modifier.height(26.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.14f)).padding(horizontal = 9.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Rounded.LockOpen, null, Modifier.size(13.dp), tint = c.accent)
                            Text(secs?.let { LkFormat.clock(it) } ?: "открыт", style = lkMono(12, FontWeight.Bold), color = c.accent)
                        }
                    } else {
                        Box(Modifier.size(30.dp).clip(CircleShape).background(c.raised), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Lock, "Закрыт", Modifier.size(14.dp), tint = c.muted)
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    LevelTag(cs.level.title, tint)
                    Text(cs.name, style = lkFont(17, FontWeight.Bold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (cs.isUnlocked) "${cs.fileCount} ${pluralFiles(cs.fileCount)} · ${LkFormat.bytes(cs.bytes)}" else "Закрыт · ${LkFormat.bytes(cs.bytes)}",
                        style = lkFont(13, FontWeight.Medium), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            LockWaveStamp(lockWave, delayIndex * 80)
            if (hover) {
                Box(
                    Modifier.fillMaxSize().clip(shape).background(c.accent.copy(alpha = 0.08f)).drawBehind {
                        drawRoundRect(c.accent, cornerRadius = CornerRadius(24.dp.toPx()), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))))
                    },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Inbox, null, Modifier.size(34.dp).offset(y = bounce.value.dp), tint = c.accent) }
            }
        }
        DropdownMenu(menu, { menu = false }, containerColor = c.card2) {
            CaseMenuItem("Переименовать") { menu = false; onRename() }
            CaseMenuItem(if (cs.favorite) "Убрать из избранного" else "В избранное") { menu = false; onFavorite() }
            CaseMenuItem(if (cs.isUnlocked) "Закрыть" else "Открыть") { menu = false; onToggleLock() }
            CaseMenuItem("В архив") { menu = false; onArchive() }
            CaseMenuItem("Удалить", danger = true) { menu = false; onDelete() }
        }
    }
}

@Composable
private fun CaseMenuItem(text: String, danger: Boolean = false, onClick: () -> Unit) {
    val c = LocalLk.current
    DropdownMenuItem(text = { Text(text, style = lkFont(15, FontWeight.Medium), color = if (danger) c.danger else c.text) }, onClick = onClick)
}

@Composable
private fun EmptyHome(onAccount: () -> Unit, onNew: () -> Unit) {
    val c = LocalLk.current
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BrandMark(height = 36.dp); BrandWordmark(size = 22f)
            }
            Spacer(Modifier.weight(1f))
            LkIconButton(Icons.Rounded.Person, "Аккаунт", onAccount)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 24.dp).height(300.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(Modifier.size(270.dp).drawBehind {
                    drawCircle(c.ink.copy(alpha = 0.12f), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))))
                })
                Box(Modifier.size(190.dp).drawBehind {
                    drawCircle(c.accent.copy(alpha = 0.4f), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))))
                })
                Box(Modifier.size(150.dp).lkCard(44.dp, stroke = c.border), contentAlignment = Alignment.Center) { BrandMark(height = 48.dp) }
                Box(Modifier.offset(70.dp, (-100).dp).size(10.dp).clip(CircleShape).background(c.accent))
                Box(Modifier.offset((-90).dp, 90.dp).size(6.dp).clip(CircleShape).background(c.purple))
                Box(Modifier.offset(110.dp, 60.dp).size(6.dp).clip(CircleShape).background(c.warn))
            }
            Column(Modifier.padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Здесь пока пусто", style = lkFont(30, FontWeight.ExtraBold), color = c.text, textAlign = TextAlign.Center)
                Text(
                    "Создайте первый кейс, и у него появится личный ключ. Всё остальное мы зашифруем сами.",
                    style = lkFont(16, FontWeight.Medium), color = c.sub, textAlign = TextAlign.Center,
                )
            }
            Column(Modifier.padding(horizontal = 16.dp).padding(top = 32.dp, bottom = 124.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PrimaryButton("Создать первый кейс", onNew)
                SecondaryButton("Импортировать файл .key", onNew)
            }
        }
    }
}
