package com.anasjumabay.lokey.ui.screens.favorites

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anasjumabay.lokey.domain.VaultCase
import com.anasjumabay.lokey.domain.VaultFile
import com.anasjumabay.lokey.ui.components.LkChip
import com.anasjumabay.lokey.ui.components.LkFormat
import com.anasjumabay.lokey.ui.components.PrimaryButton
import com.anasjumabay.lokey.ui.components.SkeletonRows
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.components.lkPress
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.AppTab
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRepository
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.nav.Route
import com.anasjumabay.lokey.ui.screens.casedetail.LkErrorBlock
import com.anasjumabay.lokey.ui.screens.casedetail.MenuItem
import com.anasjumabay.lokey.ui.screens.casedetail.icon
import com.anasjumabay.lokey.ui.screens.casedetail.tint
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkFont
import com.anasjumabay.lokey.ui.theme.lkMono
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun FavoritesScreen() {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val repo = LocalRepository.current
    val router = LocalRouter.current
    val haptics = LocalHaptics.current
    val reduce = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val cases by store.cases.collectAsState()
    val unlocked = cases.filter { it.isUnlocked }
    val openIDs = unlocked.map { it.id }

    var files by remember { mutableStateOf<List<VaultFile>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf<String?>(null) }
    var caseFilter by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }

    suspend fun load() {
        if (unlocked.isEmpty()) { files = emptyList(); return }
        try { files = repo.favoriteFiles(); failed = null }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { failed = (e as? com.anasjumabay.lokey.domain.VaultError)?.message ?: "Что-то пошло не так" }
        loading = false
    }
    LaunchedEffect(openIDs) { load() }

    fun unfavorite(f: VaultFile) {
        store.noteActivity()
        scope.launch {
            try {
                repo.updateFile(f.id, favorite = false)
                haptics.soft()
                files = files.filterNot { it.id == f.id }
                val id = caseFilter
                if (id != null && files.none { it.caseID == id }) caseFilter = null
            } catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
        }
    }
    fun open(f: VaultFile) { router.push(Route.FileViewer(f.id, f.caseID)) }

    val visible = files.filter { caseFilter == null || it.caseID == caseFilter }
    val groups = unlocked.mapNotNull { cs ->
        if (caseFilter != null && caseFilter != cs.id) return@mapNotNull null
        val fs = files.filter { it.caseID == cs.id }.sortedByDescending { it.createdAt }
        if (fs.isEmpty()) null else cs to fs
    }
    val pinned = visible.sortedByDescending { it.createdAt }.take(6)

    Column(Modifier.lkScreen(glow = c.warn, strength = 0.14f).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Избранное", style = lkFont(30, FontWeight.ExtraBold).copy(letterSpacing = (-0.9).sp), color = c.text)
            if (files.isNotEmpty()) Box(Modifier.height(24.dp).clip(CircleShape).background(c.warn).padding(horizontal = 9.dp), contentAlignment = Alignment.Center) {
                Text("${files.size}", style = lkFont(14, FontWeight.ExtraBold), color = c.bg)
            }
        }
        Spacer(Modifier.height(8.dp))
        when {
            unlocked.isEmpty() -> LockedState(reduce) { router.selectTab(AppTab.Cases) }
            loading && files.isEmpty() -> SkeletonRows(Modifier.padding(horizontal = 16.dp), count = 5)
            failed != null && files.isEmpty() -> Column(Modifier.fillMaxSize().padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.size(84.dp).lkCard(28.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Warning, null, Modifier.size(32.dp), tint = c.accent) }
                Text("Не удалось загрузить", Modifier.padding(top = 14.dp), style = lkFont(22, FontWeight.ExtraBold), color = c.text)
                LkErrorBlock(failed ?: "", { scope.launch { load() } })
            }
            groups.isEmpty() && caseFilter == null -> EmptyState(reduce)
            else -> PullToRefreshBox(refreshing, { scope.launch { refreshing = true; load(); refreshing = false } }, Modifier.fillMaxSize()) {
                LazyColumn(
                    Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(22.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 124.dp),
                ) {
                    if (pinned.size > 1 || (pinned.size == 1 && caseFilter == null)) item("pinned") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("ЧАСТО НУЖНО", Modifier.padding(horizontal = 4.dp), style = lkFont(11, FontWeight.ExtraBold).copy(letterSpacing = 1.1.sp), color = c.muted)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(pinned, key = { it.id }) { f -> PinnedCard(f, cases.firstOrNull { it.id == f.caseID }?.name ?: "") { open(f) } }
                            }
                        }
                    }
                    val withFiles = unlocked.filter { cs -> files.any { it.caseID == cs.id } }
                    if (withFiles.size > 1) item("chips") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item { LkChip("Все", caseFilter == null, { caseFilter = null; haptics.soft(); store.noteActivity() }, count = files.size) }
                            items(withFiles, key = { it.id }) { cs ->
                                LkChip(cs.name, caseFilter == cs.id, { caseFilter = cs.id; haptics.soft(); store.noteActivity() }, count = files.count { it.caseID == cs.id })
                            }
                        }
                    }
                    if (groups.isEmpty()) item("none") {
                        Text("В этом кейсе нет избранных файлов.", Modifier.fillMaxWidth().padding(top = 24.dp), style = lkFont(14, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center)
                    }
                    items(groups, key = { it.first.id }) { (cs, fs) ->
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            val lt = cs.level.tint(c)
                            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(lt.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                                    Icon(cs.icon.icon(), null, Modifier.size(14.dp), tint = lt)
                                }
                                Text(cs.name, Modifier.weight(1f), style = lkFont(16, FontWeight.ExtraBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${fs.size}", style = lkMono(12, FontWeight.Bold), color = c.muted)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                fs.forEach { f -> FavRow(f, { open(f) }, { unfavorite(f) }) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LockedState(reduce: Boolean, onToCases: () -> Unit) {
    val c = LocalLk.current
    val p = if (reduce) 0f else {
        val t = rememberInfiniteTransition(label = "pulse")
        val v by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800), RepeatMode.Restart), label = "p")
        v
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp).padding(bottom = 110.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
        Box(Modifier.size(120.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(120.dp).clip(CircleShape).background(c.warn.copy(alpha = 0.08f)).border(1.dp, c.warn.copy(alpha = 0.25f), CircleShape))
            if (!reduce) Box(Modifier.size(120.dp).scale(1f + 0.25f * p).alpha(1f - p).border(1.dp, c.warn.copy(alpha = 0.25f), CircleShape))
            Icon(Icons.Rounded.Lock, null, Modifier.size(36.dp), tint = c.warn)
        }
        Text("Нет открытых кейсов", style = lkFont(22, FontWeight.ExtraBold), color = c.text)
        Text("Избранные файлы видны только из открытых кейсов. Откройте кейс, чтобы увидеть их здесь.", style = lkFont(15, FontWeight.Medium), color = c.sub, textAlign = TextAlign.Center)
        PrimaryButton("К кейсам", onToCases, Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun EmptyState(reduce: Boolean) {
    val c = LocalLk.current
    val ang = if (reduce) 0f else {
        val t = rememberInfiniteTransition(label = "swing")
        val v by t.animateFloat(-6f, 6f, infiniteRepeatable(tween(1300), RepeatMode.Reverse), label = "a")
        v
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp).padding(bottom = 110.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
        Box(
            Modifier.size(112.dp).clip(RoundedCornerShape(34.dp)).background(c.warn.copy(alpha = 0.1f)).border(1.dp, c.warn.copy(alpha = 0.3f), RoundedCornerShape(34.dp)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Star, null, Modifier.size(40.dp).rotate(ang), tint = c.warn) }
        Text("Пока ничего нет", style = lkFont(22, FontWeight.ExtraBold), color = c.text)
        Column(Modifier.widthIn(max = 300.dp).fillMaxWidth().lkCard(20.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("Откройте файл в кейсе", "Нажмите звёздочку рядом с ним", "Он появится здесь для быстрого доступа").forEachIndexed { i, t ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(22.dp).clip(CircleShape).background(c.warn), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", style = lkFont(12, FontWeight.ExtraBold), color = c.bg)
                    }
                    Text(t, style = lkFont(14, FontWeight.SemiBold), color = c.text2)
                }
            }
        }
    }
}


@Composable
private fun PinnedCard(f: VaultFile, caseName: String, onClick: () -> Unit) {
    val c = LocalLk.current
    val tint = f.kind.tint(c)
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier.width(220.dp).height(150.dp).lkPress(onClick, scale = 0.96f)
            .clip(shape).background(Brush.linearGradient(listOf(tint.copy(alpha = 0.18f), c.card)))
            .border(1.dp, tint.copy(alpha = 0.28f), shape).padding(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(tint.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                Icon(f.kind.icon(), null, Modifier.size(22.dp), tint = tint)
            }
            Spacer(Modifier.weight(1f))
            Icon(Icons.Rounded.Star, null, Modifier.size(16.dp), tint = c.warn)
        }
        Spacer(Modifier.weight(1f))
        Text(f.name, style = lkFont(16, FontWeight.ExtraBold), color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(f.kind.label, style = lkMono(10, FontWeight.Bold), color = tint)
            Text("·", color = c.muted)
            Text(caseName, style = lkFont(12, FontWeight.SemiBold), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavRow(f: VaultFile, onOpen: () -> Unit, onUnfav: () -> Unit) {
    val c = LocalLk.current
    val haptics = LocalHaptics.current
    val tint = f.kind.tint(c)
    val shape = RoundedCornerShape(20.dp)
    val tile = RoundedCornerShape(15.dp)
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().lkPress(onOpen, scale = 0.975f, onLongClick = { haptics.heavy(); menu = true }, role = null)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 72.dp).clip(shape).background(c.card).border(1.dp, c.borderSoft, shape).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(50.dp).clip(tile).background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.22f), tint.copy(alpha = 0.07f)))).border(1.dp, tint.copy(alpha = 0.25f), tile),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Icon(f.kind.icon(), null, Modifier.size(17.dp), tint = tint)
                    Text(f.kind.label, style = lkMono(9, FontWeight.Bold), color = tint)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(f.name, style = lkFont(16, FontWeight.Bold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val size = LkFormat.bytes(f.bytes)
                Text(if (!f.note.isNullOrEmpty()) "${f.note} · $size" else "${f.kind.label} · $size", style = lkFont(12, FontWeight.Medium), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(
                Modifier.width(40.dp).height(44.dp).clickable(remember { MutableInteractionSource() }, null, onClick = onUnfav)
                    .semantics { contentDescription = "Убрать из избранного" },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Star, null, Modifier.size(20.dp), tint = c.warn) }
        }
        DropdownMenu(menu, { menu = false }, containerColor = c.card2) {
            MenuItem("Открыть", Icons.Rounded.OpenInNew) { menu = false; onOpen() }
            MenuItem("Убрать из избранного", Icons.Rounded.StarBorder, danger = true) { menu = false; onUnfav() }
        }
    }
}
