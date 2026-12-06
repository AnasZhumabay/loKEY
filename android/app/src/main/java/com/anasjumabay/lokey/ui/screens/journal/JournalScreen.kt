package com.anasjumabay.lokey.ui.screens.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.HowToReg
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anasjumabay.lokey.domain.AuditEvent
import com.anasjumabay.lokey.domain.AuditKind
import com.anasjumabay.lokey.domain.VaultError
import com.anasjumabay.lokey.ui.components.LkChip
import com.anasjumabay.lokey.ui.components.PrimaryButton
import com.anasjumabay.lokey.ui.components.SkeletonRows
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRepository
import com.anasjumabay.lokey.ui.theme.LkColors
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import com.anasjumabay.lokey.ui.theme.lkMono
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private enum class JFilter(val title: String) { All("Все"), Logins("Входы"), Cases("Кейсы"), Files("Файлы"), Errors("Ошибки") }

private fun matches(k: AuditKind, f: JFilter): Boolean = when (f) {
    JFilter.All -> true
    JFilter.Logins -> k in setOf(AuditKind.Login, AuditKind.Logout, AuditKind.LoginFailed, AuditKind.MfaChanged)
    JFilter.Cases -> k in setOf(AuditKind.CaseCreated, AuditKind.CaseUnlocked, AuditKind.CaseLocked, AuditKind.CaseDeleted, AuditKind.KeyRecovered)
    JFilter.Files -> k in setOf(AuditKind.FileAdded, AuditKind.FileTrashed, AuditKind.FileRestored)
    JFilter.Errors -> k in setOf(AuditKind.LoginFailed, AuditKind.UnlockFailed)
}

private val mergeable = setOf(AuditKind.FileAdded, AuditKind.FileTrashed, AuditKind.FileRestored, AuditKind.UnlockFailed, AuditKind.LoginFailed)
private val ru = Locale("ru", "RU")
private val timeFmt = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(ru)
private val dayFmt = DateTimeFormatter.ofPattern("d MMMM", ru)

private class Entry(val events: MutableList<AuditEvent>) {
    val first get() = events[0]
    val count get() = events.size
}

private fun zone() = ZoneId.systemDefault()
private fun dayOf(i: Instant): LocalDate = i.atZone(zone()).toLocalDate()

private fun buildDays(filtered: List<AuditEvent>): List<Pair<LocalDate, List<Entry>>> =
    filtered.groupBy { dayOf(it.at) }.toSortedMap(compareByDescending { it }).map { (day, evs) ->
        val out = mutableListOf<Entry>()
        for (e in evs.sortedByDescending { it.at }) {
            val last = out.lastOrNull()
            if (last != null && e.kind in mergeable && last.first.kind == e.kind && last.first.caseName == e.caseName && last.first.deviceName == e.deviceName) last.events.add(e)
            else out.add(Entry(mutableListOf(e)))
        }
        day to out
    }

private fun dayTitle(d: LocalDate): String {
    val today = LocalDate.now(zone())
    return when (d) { today -> "Сегодня"; today.minusDays(1) -> "Вчера"; else -> dayFmt.format(d) }
}

private fun title(k: AuditKind, merged: Boolean) = if (merged) k.mergedTitle else k.title

private fun style(k: AuditKind, c: LkColors): Pair<ImageVector, Color> = when (k) {
    AuditKind.Login -> Icons.Rounded.HowToReg to c.text2
    AuditKind.Logout -> Icons.AutoMirrored.Rounded.Logout to c.text2
    AuditKind.LoginFailed -> Icons.Rounded.PersonOff to c.danger
    AuditKind.CaseCreated -> Icons.Rounded.CreateNewFolder to c.purple
    AuditKind.CaseUnlocked -> Icons.Rounded.LockOpen to c.accent
    AuditKind.CaseLocked -> Icons.Rounded.Lock to c.accent
    AuditKind.UnlockFailed -> Icons.Rounded.GppBad to c.danger
    AuditKind.CaseDeleted -> Icons.Rounded.Delete to c.danger
    AuditKind.FileAdded -> Icons.Rounded.UploadFile to c.text2
    AuditKind.FileTrashed -> Icons.Rounded.Delete to c.warn
    AuditKind.FileRestored -> Icons.Rounded.Restore to c.text2
    AuditKind.KeyRecovered -> Icons.Rounded.Key to c.purple
    AuditKind.MfaChanged -> Icons.Rounded.Security to c.text2
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JournalScreen() {
    val c = LocalLk.current
    val repo = LocalRepository.current
    val scope = rememberCoroutineScope()
    var events by remember { mutableStateOf<List<AuditEvent>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf(JFilter.All) }
    var refreshing by remember { mutableStateOf(false) }

    suspend fun load() {
        try { events = repo.auditLog(100); failed = null }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { failed = (e as? VaultError)?.message ?: "Не получилось загрузить журнал. Проверьте соединение и попробуйте ещё раз." }
        loading = false
    }
    LaunchedEffect(Unit) { load() }

    val filtered = events.filter { matches(it.kind, filter) }
    val days = remember(filtered) { buildDays(filtered) }
    val mainDevice = events.groupBy { it.deviceName }.maxByOrNull { it.value.size }?.key
    val weekFrom = Instant.now().minusSeconds(7 * 86400L)
    val week = events.filter { it.at >= weekFrom }
    val failedCount = week.count { it.kind == AuditKind.LoginFailed || it.kind == AuditKind.UnlockFailed }
    val unlockCount = week.count { it.kind == AuditKind.CaseUnlocked }
    val loginCount = week.count { it.kind == AuditKind.Login }

    Column(Modifier.lkScreen().statusBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Журнал", Modifier.height(44.dp).padding(horizontal = 16.dp).padding(top = 8.dp), style = lkFont(30, FontWeight.ExtraBold).copy(letterSpacing = (-0.9).sp), color = c.text)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(JFilter.entries.toList()) { f ->
                val n = events.count { matches(it.kind, f) }
                LkChip(f.title, filter == f, { filter = f }, count = if (f == JFilter.All || n == 0) null else n)
            }
        }
        when {
            loading && events.isEmpty() -> SkeletonRows(Modifier.padding(horizontal = 16.dp), count = 6, height = 62.dp)
            failed != null && events.isEmpty() -> Message(Icons.Rounded.Warning, "Не удалось загрузить", failed ?: "", "Повторить") { scope.launch { load() } }
            filtered.isEmpty() -> PullToRefreshBox(refreshing, { scope.launch { refreshing = true; load(); refreshing = false } }, Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Message(Icons.Rounded.History, "Событий нет",
                        if (filter == JFilter.All) "Здесь появятся входы, открытия кейсов и действия с файлами." else "В этой категории пока пусто.", null) {}
                }
            }
            else -> PullToRefreshBox(refreshing, { scope.launch { refreshing = true; load(); refreshing = false } }, Modifier.fillMaxSize()) {
                LazyColumn(
                    Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(20.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 124.dp),
                ) {
                    item("summary") { Summary(failedCount, unlockCount, loginCount) }
                    items(days, key = { it.first.toString() }) { (day, entries) ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.padding(horizontal = 4.dp)) {
                                Text(dayTitle(day).uppercase(), Modifier.weight(1f), style = lkFont(13, FontWeight.Bold).copy(letterSpacing = 0.8.sp), color = c.muted)
                                Text("${entries.sumOf { it.count }}", style = lkMono(12, FontWeight.SemiBold), color = c.muted)
                            }
                            Column(Modifier.fillMaxWidth().lkCard(22.dp).padding(horizontal = 12.dp, vertical = 6.dp)) {
                                entries.forEachIndexed { i, e -> EntryRow(e, i == entries.lastIndex, mainDevice) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Summary(failed: Int, unlocks: Int, logins: Int) {
    val c = LocalLk.current
    val ok = failed == 0
    val tint = if (ok) c.accent else c.warn
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.card)
            .border(1.dp, if (ok) c.borderSoft else c.warn.copy(alpha = 0.5f), RoundedCornerShape(22.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Icon(if (ok) Icons.Rounded.VerifiedUser else Icons.Rounded.GppMaybe, null, Modifier.size(22.dp), tint = tint)
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (ok) "Всё спокойно" else "Были неудачные попытки", style = lkFont(17, FontWeight.ExtraBold), color = c.text)
                Text("За последние 7 дней", style = lkFont(13, FontWeight.Medium), color = c.muted)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat(unlocks, "Открытий", c.accent, Modifier.weight(1f))
            Stat(logins, "Входов", c.text2, Modifier.weight(1f))
            Stat(failed, "Ошибок", if (failed == 0) c.text2 else c.danger, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Stat(n: Int, label: String, color: Color, modifier: Modifier) {
    val c = LocalLk.current
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(c.ink.copy(alpha = 0.04f)).padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("$n", style = lkFont(24, FontWeight.ExtraBold), color = color)
        Text(label, style = lkFont(12, FontWeight.SemiBold), color = c.muted)
    }
}

@Composable
private fun EntryRow(entry: Entry, isLast: Boolean, mainDevice: String?) {
    val c = LocalLk.current
    val e = entry.first
    val (icon, color) = style(e.kind, c)
    val bad = e.kind == AuditKind.LoginFailed || e.kind == AuditKind.UnlockFailed
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 6.dp)
            .let { if (bad) it.clip(shape).background(c.danger.copy(alpha = 0.08f)).padding(horizontal = 8.dp) else it },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(color.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(17.dp), tint = color)
            }
            if (!isLast) Box(Modifier.padding(top = 4.dp).width(1.5.dp).weight(1f).background(c.ink.copy(alpha = 0.08f)))
        }
        Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title(e.kind, entry.count > 1), style = lkFont(15, FontWeight.Bold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (entry.count > 1) Text(
                    "×${entry.count}", Modifier.clip(CircleShape).background(color.copy(alpha = 0.14f)).padding(horizontal = 6.dp, vertical = 2.dp),
                    style = lkMono(11, FontWeight.Bold), color = color,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                e.caseName?.let { name ->
                    Row(
                        Modifier.clip(CircleShape).background(c.ink.copy(alpha = 0.07f)).padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Rounded.Folder, null, Modifier.size(12.dp), tint = c.text2)
                        Text(name, style = lkFont(12, FontWeight.SemiBold), color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (mainDevice != null && e.deviceName != mainDevice) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.PhoneAndroid, null, Modifier.size(12.dp), tint = c.warn)
                    Text(e.deviceName, style = lkFont(12, FontWeight.SemiBold), color = c.warn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Text(timeText(entry), Modifier.padding(top = 8.dp), style = lkMono(12, FontWeight.Medium), color = c.muted)
    }
}

private fun timeText(entry: Entry): String {
    val a = entry.first.at
    val b = entry.events.last().at
    val f = { i: Instant -> timeFmt.format(i.atZone(zone())) }
    return if (entry.count > 1 && f(a) != f(b)) "${f(b)}–${f(a)}" else f(a)
}

@Composable
private fun Message(icon: ImageVector, title: String, text: String, button: String?, onClick: () -> Unit) {
    val c = LocalLk.current
    Column(
        Modifier.fillMaxWidth().heightIn(min = 400.dp).padding(horizontal = 32.dp).padding(bottom = 110.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(84.dp).lkCard(28.dp), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(32.dp), tint = c.accent) }
        Text(title, style = lkFont(22, FontWeight.ExtraBold), color = c.text)
        Text(text, style = lkFont(15, FontWeight.Medium), color = c.sub, textAlign = TextAlign.Center)
        if (button != null) PrimaryButton(button, onClick, Modifier.padding(top = 10.dp))
    }
}
