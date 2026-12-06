package com.anasjumabay.lokey.ui.screens.reminders

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicTextField
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.anasjumabay.lokey.core.reminders.DocumentReminder
import com.anasjumabay.lokey.core.reminders.ReminderAuth
import com.anasjumabay.lokey.core.reminders.ReminderKind
import com.anasjumabay.lokey.core.reminders.ReminderSource
import com.anasjumabay.lokey.core.reminders.RemindersModule
import com.anasjumabay.lokey.ui.components.LkIconButton
import com.anasjumabay.lokey.ui.components.LkLockToggle
import com.anasjumabay.lokey.ui.components.PrimaryButton
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.screens.casedetail.LkSheet
import com.anasjumabay.lokey.ui.theme.LkColors
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkFont
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale("ru"))

internal fun urgencyColor(c: LkColors, days: Int): Color = when {
    days < 0 -> c.danger
    days <= 7 -> c.danger
    days <= 30 -> c.warn
    else -> c.accent
}

/** Сроки документов: список по дате с цветом срочности, кольцом-обратным отсчётом, переключателем и правкой (iOS RemindersView). */
@Composable
fun RemindersScreen() {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val router = LocalRouter.current
    val haptics = LocalHaptics.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val service = RemindersModule.service
    val notifier = RemindersModule.notifier
    val cases by store.cases.collectAsState()

    var items by remember { mutableStateOf<List<DocumentReminder>>(emptyList()) }
    var auth by remember { mutableStateOf(ReminderAuth.NotDetermined) }
    var scanning by remember { mutableStateOf(false) }
    var scanNote by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<DocumentReminder?>(null) }
    var editingIsNew by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    val today = remember { LocalDate.now() }

    suspend fun reload() {
        items = service.list()
        auth = service.authState()
        loaded = true
    }
    LaunchedEffect(Unit) { reload() }
    // Вернулись из системных настроек уведомлений.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scope.launch { reload(); service.schedule() } }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        scope.launch { service.schedule(); reload() }
    }

    fun openSettings() {
        val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(i) }.onFailure {
            runCatching {
                ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    fun scan() {
        scanning = true; scanNote = null
        scope.launch {
            try {
                val found = service.scan()
                reload()
                val locked = cases.count { !it.isUnlocked }
                var note = if (found.isEmpty()) "Новых сроков не нашли." else "Найдено сроков: ${found.size}."
                if (locked > 0) note += " Закрытые кейсы не просматриваются: откройте их и повторите."
                scanNote = note
                if (found.isEmpty()) haptics.soft() else haptics.success()
            } catch (e: CancellationException) { throw e } catch (_: Exception) {
                scanNote = "Не удалось выполнить поиск."
            } finally { scanning = false }
        }
    }

    Column(
        Modifier.lkScreen(glow = c.warn).statusBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 60.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Шапка
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Сроки документов", Modifier.weight(1f), style = lkFont(28, FontWeight.ExtraBold), color = c.text)
            LkIconButton(Icons.Rounded.Add, "Добавить срок вручную", {
                editingIsNew = true
                editing = DocumentReminder(fileName = "", expiresOn = today.plusYears(1))
            })
            LkIconButton(Icons.Rounded.Close, "Закрыть", { router.pop() })
        }

        if (auth != ReminderAuth.Granted) {
            val denied = auth == ReminderAuth.Denied
            Column(
                Modifier.fillMaxWidth().lkCard(20.dp, fill = c.warn.copy(alpha = 0.08f), stroke = c.warn.copy(alpha = 0.3f)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.NotificationsActive, null, Modifier.size(20.dp), tint = c.warn)
                    Text(if (denied) "Уведомления выключены" else "Нужно разрешение на уведомления", style = lkFont(15, FontWeight.Bold), color = c.warn)
                }
                Text(
                    if (denied) "Включите уведомления для loKEY в настройках телефона, иначе напоминания не придут."
                    else "Напомним за 30, 7 и 1 день до конца срока в 9:00.",
                    style = lkFont(13, FontWeight.Medium), color = c.text2,
                )
                Box(
                    Modifier.heightIn(min = 44.dp).clip(CircleShape).background(c.warn)
                        .clickable(remember { MutableInteractionSource() }, null) {
                            if (denied || Build.VERSION.SDK_INT < 33) openSettings()
                            else { notifier.permissionAsked = true; permission.launch(Manifest.permission.POST_NOTIFICATIONS) }
                        }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (denied || Build.VERSION.SDK_INT < 33) "Открыть настройки" else "Разрешить уведомления", style = lkFont(14, FontWeight.Bold), color = c.bg)
                }
            }
        }

        PrimaryButton("Найти в документах", { scan() }, Modifier.fillMaxWidth(), enabled = !scanning, loading = scanning)
        scanNote?.let { Text(it, Modifier.padding(horizontal = 4.dp), style = lkFont(12, FontWeight.Medium), color = c.muted) }

        if (items.isEmpty() && loaded) {
            Column(
                Modifier.fillMaxWidth().lkCard(20.dp).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(34.dp), tint = c.muted)
                Text("Сроков пока нет", style = lkFont(16, FontWeight.Bold), color = c.text)
                Text(
                    "Откройте кейс с документами и нажмите «Найти в документах» или добавьте срок вручную.",
                    style = lkFont(13, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center,
                )
            }
        }

        items.forEach { r ->
            val days = r.daysLeft(today)
            val tint = urgencyColor(c, days)
            Row(
                Modifier.fillMaxWidth().alpha(if (r.enabled) 1f else 0.6f).lkCard(20.dp).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                CountdownRing(days, tint)
                Column(
                    Modifier.weight(1f).heightIn(min = 44.dp)
                        .clickable(remember { MutableInteractionSource() }, null) { editingIsNew = false; editing = r }
                        .semantics { contentDescription = "Изменить срок" },
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(r.fileName.ifEmpty { r.kind.title }, style = lkFont(15, FontWeight.Bold), color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(subtitle(r, days), style = lkFont(12, FontWeight.SemiBold), color = tint, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (r.caseName.isNotEmpty()) Text(r.caseName, style = lkFont(12, FontWeight.Medium), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                LkLockToggle(r.enabled, { on -> scope.launch { service.update(r.copy(enabled = on)); reload() } })
            }
        }

        Text(
            "Напоминания хранятся только на этом телефоне в зашифрованном виде. В уведомлении нет названий документов.",
            Modifier.padding(horizontal = 4.dp), style = lkFont(12, FontWeight.Medium), color = c.muted,
        )
    }

    editing?.let { r ->
        ReminderEditSheet(
            reminder = r, isNew = editingIsNew, today = today,
            onDismiss = { editing = null },
            onSave = { saved -> scope.launch { service.update(saved); reload() } },
            onDelete = { id -> scope.launch { service.remove(id); reload() } },
        )
    }
}

private fun subtitle(r: DocumentReminder, days: Int): String {
    val left = when {
        days < 0 -> "просрочен"
        days == 0 -> "истекает сегодня"
        else -> "осталось $days дн."
    }
    return "$left · ${r.expiresOn.format(dateFmt)}"
}

/** Кольцо с числом дней. При «уменьшении движения» рисуется сразу. */
@Composable
private fun CountdownRing(days: Int, tint: Color) {
    val c = LocalLk.current
    val reduce = LocalReduceMotion.current
    val fraction = if (days < 0) 1f else maxOf(0.04f, 1f - minOf(days, 365) / 365f)
    val anim = remember { Animatable(if (reduce) fraction else 0f) }
    LaunchedEffect(fraction) { if (reduce) anim.snapTo(fraction) else anim.animateTo(fraction, tween(900)) }
    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = 5.dp.toPx()
            val inset = sw / 2
            val arcSize = Size(size.width - sw, size.height - sw)
            drawArc(c.track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(sw))
            drawArc(SolidColor(tint), -90f, 360f * anim.value, false, Offset(inset, inset), arcSize, style = Stroke(sw, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (days < 0) "!" else "$days", style = lkFont(if (days >= 100) 14 else 17, FontWeight.ExtraBold), color = tint)
            if (days >= 0) Text("дн.", style = lkFont(9, FontWeight.Bold), color = c.muted)
        }
    }
}

private val notifyOptions = listOf(30, 14, 7, 3, 1)

/** Правка срока: вид документа, дата вручную, за сколько дней напомнить. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReminderEditSheet(
    reminder: DocumentReminder, isNew: Boolean, today: LocalDate,
    onDismiss: () -> Unit, onSave: (DocumentReminder) -> Unit, onDelete: (String) -> Unit,
) {
    val c = LocalLk.current
    var draft by remember { mutableStateOf(reminder) }
    var confirmDelete by remember { mutableStateOf(false) }
    var kindMenu by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }

    @Composable
    fun Field(title: String, content: @Composable () -> Unit) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title.uppercase(), style = lkFont(12, FontWeight.ExtraBold).copy(letterSpacing = 1.sp), color = c.muted)
            Box(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).lkCard(16.dp, fill = c.card2).padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) { content() }
        }
    }

    LkSheet(onDismiss, if (isNew) "Новый срок" else "Изменить срок") {
        Field("Название") {
            BasicTextField(
                draft.fileName, { draft = draft.copy(fileName = it) }, singleLine = true,
                textStyle = lkFont(16, FontWeight.Medium).copy(color = c.text), cursorBrush = SolidColor(c.accent),
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                decorationBox = { inner ->
                    if (draft.fileName.isEmpty()) Text("Например, загранпаспорт", style = lkFont(16, FontWeight.Medium), color = c.muted)
                    inner()
                },
            )
        }
        Field("Вид документа") {
            Box {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(remember { MutableInteractionSource() }, null) { kindMenu = true },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(draft.kind.title, Modifier.weight(1f), style = lkFont(16, FontWeight.Medium), color = c.accent)
                    Icon(Icons.Rounded.UnfoldMore, null, Modifier.size(18.dp), tint = c.muted)
                }
                DropdownMenu(kindMenu, { kindMenu = false }, containerColor = c.card2) {
                    ReminderKind.entries.forEach { k ->
                        DropdownMenuItem(
                            text = { Text(k.title, style = lkFont(15, FontWeight.Medium), color = if (k == draft.kind) c.accent else c.text) },
                            onClick = { draft = draft.copy(kind = k); kindMenu = false },
                        )
                    }
                }
            }
        }
        Field("Действителен до") {
            Text(
                draft.expiresOn.format(dateFmt),
                Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(remember { MutableInteractionSource() }, null) { pickDate = true }
                    .padding(vertical = 12.dp),
                style = lkFont(16, FontWeight.Medium), color = c.accent,
            )
        }
        Field("Напомнить за") {
            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                notifyOptions.forEach { n ->
                    val on = n in draft.notifyDaysBefore
                    Box(
                        Modifier.heightIn(min = 44.dp).widthIn(min = 52.dp).clip(CircleShape)
                            .background(if (on) c.accent else c.raised)
                            .clickable(remember { MutableInteractionSource() }, null) {
                                draft = draft.copy(notifyDaysBefore = if (on) draft.notifyDaysBefore - n else draft.notifyDaysBefore + n)
                            }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("$n дн.", style = lkFont(13, FontWeight.Bold), color = if (on) c.bg else c.text2, maxLines = 1) }
                }
            }
        }
        PrimaryButton("Сохранить", {
            onSave(draft.copy(source = ReminderSource.Manual, fileName = draft.fileName.trim()))
            onDismiss()
        }, Modifier.fillMaxWidth())
        if (!isNew) {
            Box(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(remember { MutableInteractionSource() }, null) { confirmDelete = true },
                contentAlignment = Alignment.Center,
            ) { Text("Удалить напоминание", style = lkFont(15, FontWeight.Bold), color = c.danger) }
        }
    }

    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = draft.expiresOn.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton({
                    state.selectedDateMillis?.let { ms -> draft = draft.copy(expiresOn = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()) }
                    pickDate = false
                }) { Text("Готово", color = c.accent, style = lkFont(15, FontWeight.Bold)) }
            },
            dismissButton = { TextButton({ pickDate = false }) { Text("Отмена", color = c.accent, style = lkFont(15, FontWeight.Bold)) } },
        ) { DatePicker(state) }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false }, containerColor = c.card,
            title = { Text("Удалить напоминание?", style = lkFont(18, FontWeight.ExtraBold), color = c.text) },
            confirmButton = { TextButton({ confirmDelete = false; onDelete(draft.id); onDismiss() }) { Text("Удалить", color = c.danger, style = lkFont(15, FontWeight.Bold)) } },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Отмена", color = c.accent, style = lkFont(15, FontWeight.Bold)) } },
        )
    }
}
