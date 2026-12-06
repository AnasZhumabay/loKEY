package com.anasjumabay.lokey.ui.screens.casedetail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anasjumabay.lokey.app.AppStore
import com.anasjumabay.lokey.domain.FileKind
import com.anasjumabay.lokey.domain.UploadProgress
import com.anasjumabay.lokey.domain.VaultCase
import com.anasjumabay.lokey.domain.VaultError
import com.anasjumabay.lokey.domain.VaultRepository
import com.anasjumabay.lokey.ui.components.LevelTag
import com.anasjumabay.lokey.ui.components.LkFormat
import com.anasjumabay.lokey.ui.components.LkField
import com.anasjumabay.lokey.ui.components.LkTextField
import com.anasjumabay.lokey.ui.components.PrimaryButton
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRepository
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import com.anasjumabay.lokey.ui.theme.lkMono
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// ---------- Переместить ----------

/** Шторка «Переместить в кейс». [onDone] вызывается после успешного перемещения (шторка закрывается сама). */
@Composable
fun MoveSheet(currentCaseID: String, fileIDs: List<String>, onDismiss: () -> Unit, onDone: suspend () -> Unit) {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val repo = LocalRepository.current
    val scope = rememberCoroutineScope()
    val cases by store.cases.collectAsState()
    val targets = cases.filter { it.isUnlocked && it.id != currentCaseID }
    var busy by remember { mutableStateOf(false) }

    fun move(to: VaultCase) {
        busy = true
        scope.launch {
            try {
                repo.moveFiles(fileIDs, to.id)
                store.refreshCases()
                store.showToast("Перемещено в «${to.name}»")
                onDismiss()
                onDone()
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                busy = false
                store.showError(e)
            }
        }
    }

    LkSheet(onDismiss, "Переместить в кейс") {
        if (targets.isEmpty()) {
            Text("Нет других открытых кейсов. Откройте нужный кейс ключом и повторите.", style = lkFont(15, FontWeight.Medium), color = c.text2)
        } else {
            Text("Файлы будут перешифрованы ключом выбранного кейса.", style = lkFont(14, FontWeight.Medium), color = c.text2)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                targets.forEach { t ->
                    Row(
                        Modifier.fillMaxWidth().lkCard(18.dp).clip(RoundedCornerShape(18.dp))
                            .clickable(enabled = !busy) { move(t) }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(c.raised), contentAlignment = Alignment.Center) {
                            Icon(t.icon.icon(), null, Modifier.size(20.dp), tint = c.text)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(t.name, style = lkFont(16, FontWeight.Bold), color = c.text)
                            LevelTag(t.level.title, t.level.tint(c))
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = c.muted)
                    }
                }
            }
        }
    }
}

// ---------- Заметка ----------

@Composable
internal fun NoteSheet(onDismiss: () -> Unit, onSave: (name: String, text: String) -> Unit) {
    val c = LocalLk.current
    var title by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    LkSheet(onDismiss, "Новая заметка") {
        LkTextField("Название", title, { title = it }, placeholder = "Например, Wi-Fi дома")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Текст", style = lkFont(13, FontWeight.Bold), color = c.text2)
            val shape = RoundedCornerShape(16.dp)
            BasicTextField(
                text, { text = it },
                Modifier.fillMaxWidth().heightIn(min = 160.dp).clip(shape).background(c.card)
                    .border(1.dp, c.ink.copy(alpha = 0.1f), shape).padding(14.dp),
                textStyle = lkFont(16, FontWeight.Medium).copy(color = c.text),
                cursorBrush = SolidColor(c.accent),
            )
        }
        PrimaryButton("Сохранить в кейс", {
            val name = title.trim()
            onSave(name.ifEmpty { "Заметка" }, text)
            onDismiss()
        }, enabled = text.isNotBlank())
    }
}

// ---------- Пароль / карта ----------

@Composable
internal fun SecretSheet(onDismiss: () -> Unit, onSave: (kind: FileKind, name: String, body: String) -> Unit) {
    val c = LocalLk.current
    var isCard by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var login by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var extra by remember { mutableStateOf("") }
    LkSheet(onDismiss, "Пароль или карта") {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.ink.copy(alpha = 0.07f)).padding(3.dp)) {
            listOf("Пароль" to false, "Карта" to true).forEach { (t, v) ->
                val on = isCard == v
                Box(
                    Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(10.dp))
                        .background(if (on) c.card else Color.Transparent)
                        .clickable(remember { MutableInteractionSource() }, null) { isCard = v },
                    contentAlignment = Alignment.Center,
                ) { Text(t, style = lkFont(14, if (on) FontWeight.Bold else FontWeight.SemiBold), color = if (on) c.text else c.text2) }
            }
        }
        LkTextField("Название", title, { title = it }, placeholder = if (isCard) "Например, Visa" else "Например, Почта")
        if (isCard) {
            LkTextField("Номер карты", secret, { secret = it }, placeholder = "•••• •••• •••• ••••", mono = true, password = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
            LkTextField("Срок и CVC", extra, { extra = it }, placeholder = "MM/YY · CVC", mono = true, password = true)
        } else {
            LkTextField("Логин", login, { login = it }, placeholder = "name@example.com",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            LkTextField("Пароль", secret, { secret = it }, placeholder = "Пароль", password = true)
        }
        Text("Значения не показываются в списках и хранятся зашифрованными.", style = lkFont(12, FontWeight.Medium), color = c.muted)
        PrimaryButton("Сохранить в кейс", {
            val name = title.trim()
            val body = if (isCard) "Карта: $secret\nСрок/CVC: $extra" else "Логин: $login\nПароль: $secret"
            onSave(if (isCard) FileKind.Card else FileKind.Password, name.ifEmpty { if (isCard) "Карта" else "Пароль" }, body)
            onDismiss()
        }, enabled = secret.isNotEmpty())
    }
}

// ---------- Загрузка ----------

internal sealed interface ItemState {
    data object Queued : ItemState
    data class Active(val stage: UploadProgress.Stage, val fraction: Double) : ItemState
    data object Done : ItemState
    data class Failed(val message: String) : ItemState
}

internal class UploadItem(val name: String, val kind: FileKind, data: ByteArray?, val size: Long) {
    var data: ByteArray? = data
    var state by mutableStateOf<ItemState>(ItemState.Queued)
}

internal class UploadModel(val caseID: String, val caseName: String, val items: List<UploadItem>) {
    var finished by mutableStateOf(false)
    var started = false

    val doneCount get() = items.count { it.state is ItemState.Done }
    val failedCount get() = items.count { it.state is ItemState.Failed }
    val totalBytes get() = items.sumOf { it.size }

    val overall: Double
        get() {
            if (items.isEmpty()) return 0.0
            return items.sumOf { weightOf(it.state) } / items.size
        }

    val stageIndex: Int
        get() {
            if (finished) return 3
            for (it in items) {
                val s = it.state
                if (s is ItemState.Active) return when (s.stage) {
                    UploadProgress.Stage.Encrypting -> 0
                    UploadProgress.Stage.Uploading -> 1
                    else -> 2
                }
            }
            return 0
        }

    suspend fun run(store: AppStore, repo: VaultRepository) {
        for (item in items) {
            val data = item.data ?: continue
            item.state = ItemState.Active(UploadProgress.Stage.Encrypting, 0.0)
            try {
                repo.addFile(caseID, item.name, item.kind, data, null, null) { p ->
                    if (item.state is ItemState.Active) item.state = ItemState.Active(p.stage, p.fraction)
                }
                item.state = ItemState.Done
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                item.state = ItemState.Failed(
                    if (e is VaultError.QuotaExceeded) "Не хватает места в хранилище. Освободите место или выберите тариф"
                    else (e as? VaultError)?.message ?: "Не удалось загрузить",
                )
            }
            item.data = null
            store.noteActivity()
        }
        finished = true
        store.refreshCases()
    }

    companion object {
        fun weight(p: UploadProgress): Double = when (p.stage) {
            UploadProgress.Stage.Encrypting -> 0.34 * p.fraction
            UploadProgress.Stage.Uploading -> 0.34 + 0.56 * p.fraction
            UploadProgress.Stage.Verifying -> 0.90 + 0.10 * p.fraction
            UploadProgress.Stage.Done -> 1.0
        }
        fun weightOf(s: ItemState): Double = when (s) {
            ItemState.Queued -> 0.0
            ItemState.Done, is ItemState.Failed -> 1.0
            is ItemState.Active -> weight(UploadProgress(s.stage, s.fraction))
        }
    }
}

private val uploadSteps = listOf(
    "Шифруем на телефоне" to "AES-256-GCM, ключ кейса остаётся в защищённом хранилище",
    "Отправляем на сервер" to "Уходит только шифртекст и контрольный хэш",
    "Проверяем целостность" to "Хэш на сервере совпадает с хэшем на телефоне",
)

private fun pluralGen(n: Int): String {
    val a = n % 10; val b = n % 100
    return if (a == 1 && b != 11) "файла" else "файлов"
}

@Composable
internal fun UploadSheet(model: UploadModel, onClose: () -> Unit) {
    val c = LocalLk.current
    val pct = (model.overall * 100).roundToInt()
    val stageLabel = if (model.finished) (if (model.failedCount > 0) "ЗАВЕРШЕНО С ОШИБКАМИ" else "ГОТОВО")
    else listOf("ШИФРУЕМ…", "ОТПРАВЛЯЕМ…", "ПРОВЕРЯЕМ…")[minOf(model.stageIndex, 2)]
    LkSheet(onDismiss = onClose, dismissible = model.finished) {
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text("ЗАГРУЗКА · ${model.caseName.uppercase()}", style = lkFont(11, FontWeight.ExtraBold).copy(letterSpacing = 1.2.sp), color = c.muted)
            Row(verticalAlignment = Alignment.Bottom) {
                Text("$pct", style = lkFont(64, FontWeight.ExtraBold), color = c.text)
                Text("%", Modifier.padding(bottom = 10.dp, start = 2.dp), style = lkFont(28, FontWeight.ExtraBold), color = c.muted)
            }
            Text(
                "$stageLabel  ·  ${model.doneCount} из ${model.items.size} ${pluralGen(model.items.size)}  ·  ${LkFormat.bytes(model.totalBytes)}",
                style = lkFont(12, FontWeight.ExtraBold).copy(letterSpacing = 0.6.sp),
                color = if (model.failedCount > 0) c.warn else c.accent,
            )
            // этапы
            Column {
                for (i in 0..2) {
                    val done = model.stageIndex > i
                    val active = model.stageIndex == i
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.size(14.dp).clip(CircleShape)
                                    .background(if (done) c.accent else if (active) Color.Transparent else c.raised)
                                    .border(2.dp, if (done || active) c.accent else c.track, CircleShape),
                            )
                            if (i < 2) Box(Modifier.width(2.dp).height(28.dp).background(if (done) c.accent else c.track))
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(uploadSteps[i].first, style = lkFont(15, FontWeight.Bold), color = if (done || active) c.text else c.muted)
                            Text(uploadSteps[i].second, style = lkFont(12, FontWeight.Medium), color = c.muted)
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { model.items.forEach { UploadRow(it) } }
            Text(
                "Сначала файл шифруется на телефоне, потом уходит на сервер. Сервер видит только шифртекст и размер.",
                style = lkFont(13, FontWeight.Medium), color = c.muted,
            )
            if (model.finished) PrimaryButton(if (model.failedCount > 0) "Закрыть" else "Готово", onClose)
        }
    }
}

@Composable
private fun UploadRow(it: UploadItem) {
    val c = LocalLk.current
    val st = it.state
    val (tag, color) = when (st) {
        ItemState.Queued -> "В ОЧЕРЕДИ" to c.muted
        ItemState.Done -> "ГОТОВО" to c.accent
        is ItemState.Failed -> "ОШИБКА" to c.danger
        is ItemState.Active -> "${(UploadModel.weightOf(st) * 100).roundToInt()}%" to c.warn
    }
    val frac = when (st) { ItemState.Queued -> 0.0; else -> UploadModel.weightOf(st) }
    Column(Modifier.fillMaxWidth().lkCard(16.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(c.raised), contentAlignment = Alignment.Center) {
                Text(it.kind.label, style = lkMono(10, FontWeight.Bold), color = it.kind.tint(c))
            }
            Text(it.name, Modifier.weight(1f), style = lkFont(15, FontWeight.Bold), color = c.text, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(tag, style = lkFont(11, FontWeight.ExtraBold), color = color)
        }
        Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(c.track)) {
            Box(Modifier.fillMaxWidth(frac.toFloat().coerceIn(0f, 1f)).height(4.dp).clip(CircleShape).background(color))
        }
        if (st is ItemState.Failed) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(16.dp), tint = c.danger)
                Text(st.message, style = lkFont(13, FontWeight.SemiBold), color = c.danger)
            }
        }
    }
}
