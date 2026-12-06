package com.anasjumabay.lokey.ui.screens.trash

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.domain.VaultFile
import com.anasjumabay.lokey.ui.components.LkFormat
import com.anasjumabay.lokey.ui.components.LkIconButton
import com.anasjumabay.lokey.ui.components.SkeletonRows
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRepository
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.screens.casedetail.Fmt
import com.anasjumabay.lokey.ui.screens.casedetail.LkConfirmDialog
import com.anasjumabay.lokey.ui.screens.casedetail.LkErrorBlock
import com.anasjumabay.lokey.ui.screens.casedetail.MenuItem
import com.anasjumabay.lokey.ui.screens.casedetail.tint
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import com.anasjumabay.lokey.ui.theme.lkMono
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import kotlin.math.ceil

private const val RETENTION_DAYS = 30

private fun daysLeft(f: VaultFile): Int {
    val d = f.deletedAt ?: return RETENTION_DAYS
    val end = d.plus(Duration.ofDays(RETENTION_DAYS.toLong()))
    val secs = Duration.between(Instant.now(), end).seconds
    return maxOf(0, ceil(secs / 86400.0).toInt())
}

/** Корзина: файлы хранятся 30 дней, затем удаляются автоматически. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen() {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val repo = LocalRepository.current
    val router = LocalRouter.current
    val scope = rememberCoroutineScope()
    val cases by store.cases.collectAsState()

    var files by remember { mutableStateOf<List<VaultFile>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var confirmPurge by remember { mutableStateOf<VaultFile?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    suspend fun load() {
        try {
            files = repo.listTrash().sortedByDescending { it.deletedAt ?: Instant.EPOCH }
            loadError = null
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { loadError = (e as? com.anasjumabay.lokey.domain.VaultError)?.message ?: "Не удалось загрузить корзину" }
        loading = false
    }
    LaunchedEffect(Unit) { load() }

    fun restore(f: VaultFile) {
        scope.launch {
            try { repo.restoreFile(f.id); store.refreshCases(); load(); store.showToast("Файл восстановлен") }
            catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
        }
    }
    fun purge(f: VaultFile) {
        scope.launch {
            try { repo.purgeFile(f.id); store.refreshCases(); load() }
            catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
        }
    }
    fun clearAll() {
        val all = files
        scope.launch {
            var failed = false
            for (f in all) {
                try { repo.purgeFile(f.id) } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true; store.showError(e); break }
            }
            store.refreshCases(); load()
            if (!failed) store.showToast("Корзина очищена")
        }
    }

    Column(Modifier.lkScreen().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            LkIconButton(Icons.Rounded.ChevronLeft, "Назад", { router.pop() })
            Text("Корзина", Modifier.weight(1f), style = lkFont(17, FontWeight.ExtraBold), color = c.text, textAlign = TextAlign.Center)
            if (files.isNotEmpty()) TextButton({ confirmClear = true }, Modifier.height(44.dp)) {
                Text("Очистить", style = lkFont(15, FontWeight.Bold), color = c.danger)
            } else Box(Modifier.size(44.dp))
        }
        when {
            loading && files.isEmpty() -> SkeletonRows(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), count = 4)
            loadError != null && files.isEmpty() -> Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.Warning, null, Modifier.size(34.dp), tint = c.warn)
                LkErrorBlock(loadError ?: "", { scope.launch { load() } })
            }
            files.isEmpty() -> Column(
                Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Rounded.Delete, null, Modifier.size(40.dp), tint = c.muted)
                Text("Корзина пуста", Modifier.padding(top = 12.dp), style = lkFont(20, FontWeight.ExtraBold), color = c.text)
                Text("Удалённые файлы хранятся здесь $RETENTION_DAYS дней.", Modifier.padding(top = 12.dp), style = lkFont(14, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center)
            }
            else -> PullToRefreshBox(refreshing, { scope.launch { refreshing = true; load(); refreshing = false } }, Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
                    items(files, key = { it.id }) { f ->
                        TrashRow(f, cases.firstOrNull { it.id == f.caseID }?.name, { restore(f) }, { confirmPurge = f })
                    }
                    item {
                        Text(
                            "Файлы удаляются из корзины автоматически через $RETENTION_DAYS дней.",
                            Modifier.padding(top = 16.dp, bottom = 130.dp), style = lkFont(13, FontWeight.Medium), color = c.muted,
                        )
                    }
                }
            }
        }
    }

    confirmPurge?.let { f ->
        LkConfirmDialog("Удалить навсегда?", "«${f.name}» нельзя будет восстановить.", "Удалить навсегда",
            { confirmPurge = null; purge(f) }, { confirmPurge = null }, destructive = true)
    }
    if (confirmClear) {
        LkConfirmDialog("Очистить корзину?", "Все файлы в корзине (${files.size}) будут удалены без возможности восстановления.", "Удалить всё навсегда",
            { confirmClear = false; clearAll() }, { confirmClear = false }, destructive = true)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrashRow(f: VaultFile, caseName: String?, onRestore: () -> Unit, onPurge: () -> Unit) {
    val c = LocalLk.current
    var menu by remember { mutableStateOf(false) }
    val state = rememberSwipeToDismissBoxState(confirmValueChange = {
        when (it) {
            SwipeToDismissBoxValue.StartToEnd -> onRestore()
            SwipeToDismissBoxValue.EndToStart -> onPurge()
            else -> {}
        }
        false
    })
    SwipeToDismissBox(
        state,
        backgroundContent = {
            val dir = state.dismissDirection
            val restore = dir == SwipeToDismissBoxValue.StartToEnd
            val color = if (restore) c.accentDim else if (dir == SwipeToDismissBoxValue.EndToStart) c.dangerSolid else androidx.compose.ui.graphics.Color.Transparent
            Row(
                Modifier.fillMaxSize().background(color).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (restore) Arrangement.Start else Arrangement.End,
            ) {
                if (dir != SwipeToDismissBoxValue.Settled) {
                    Icon(if (restore) Icons.Rounded.Undo else Icons.Rounded.Delete, if (restore) "Восстановить" else "Удалить навсегда", Modifier.size(22.dp), tint = androidx.compose.ui.graphics.Color.White)
                }
            }
        },
    ) {
        Box(Modifier.background(c.bg)) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp)
                    .androidxCombined({ menu = true }),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(c.raised), contentAlignment = Alignment.Center) {
                    Text(f.kind.label, style = lkMono(10, FontWeight.Bold), color = f.kind.tint(c))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(f.name, style = lkFont(16, FontWeight.Bold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(caseName, f.deletedAt?.let { "удалён ${Fmt.dayMonth(it)}" }, LkFormat.bytes(f.bytes)).joinToString(" · "),
                        style = lkFont(12, FontWeight.Medium), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text("Удалится через ${daysLeft(f)} дн.", style = lkFont(12, FontWeight.SemiBold), color = c.warn)
                }
                Box(Modifier.size(44.dp).clickable(remember { MutableInteractionSource() }, null, onClick = onRestore), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Undo, "Восстановить", Modifier.size(20.dp), tint = c.accent)
                }
            }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp).background(c.border))
            DropdownMenu(menu, { menu = false }, containerColor = c.card2) {
                MenuItem("Восстановить", Icons.Rounded.Undo) { menu = false; onRestore() }
                MenuItem("Удалить навсегда", Icons.Rounded.Delete, danger = true) { menu = false; onPurge() }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Modifier.androidxCombined(onLong: () -> Unit): Modifier =
    this.then(Modifier.combinedClickable(onClick = {}, onLongClick = onLong))
