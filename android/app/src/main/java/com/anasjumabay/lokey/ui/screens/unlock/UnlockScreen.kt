package com.anasjumabay.lokey.ui.screens.unlock

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.anasjumabay.lokey.core.security.SecurityRules
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VpnKeyOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anasjumabay.lokey.domain.CaseIcon
import com.anasjumabay.lokey.domain.UnlockMethod
import com.anasjumabay.lokey.domain.VaultError
import com.anasjumabay.lokey.ui.components.ErrorVignette
import com.anasjumabay.lokey.ui.components.KeyGroupsMeter
import com.anasjumabay.lokey.ui.components.ScanPhase
import com.anasjumabay.lokey.ui.components.UnlockSuccessTile
import com.anasjumabay.lokey.ui.components.LevelTag
import com.anasjumabay.lokey.ui.components.LkFormat
import com.anasjumabay.lokey.ui.components.LkIconButton
import com.anasjumabay.lokey.ui.components.LkTextField
import com.anasjumabay.lokey.ui.components.PrimaryButton
import com.anasjumabay.lokey.ui.components.SecondaryButton
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRepository
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.nav.Route
import com.anasjumabay.lokey.ui.screens.home.tint
import com.anasjumabay.lokey.ui.screens.home.vector
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkFont
import com.anasjumabay.lokey.ui.theme.lkMono
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Close as CloseIcon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.time.Instant
import kotlin.math.PI
import kotlin.math.sin

private sealed interface UPhase {
    data object Idle : UPhase
    data object Scanning : UPhase
    data object Success : UPhase
    data class WrongKey(val left: Int) : UPhase
    data class LockedOut(val until: Instant) : UPhase
}

internal fun formatKey(raw: String): String {
    val chars = raw.uppercase().filter { it.isLetterOrDigit() }.take(32)
    val sb = StringBuilder()
    chars.forEachIndexed { i, ch -> if (i > 0 && i % 4 == 0) sb.append('-'); sb.append(ch) }
    return sb.toString()
}

/** Разблокировка кейса: биометрия, ключ (текст / файл), неверный ключ, блокировка, восстановление (iOS UnlockView). */
@Composable
fun UnlockScreen(caseID: String) {
    val c = LocalLk.current
    val ctx = LocalContext.current
    val store = LocalAppStore.current
    val repo = LocalRepository.current
    val router = LocalRouter.current
    val haptics = LocalHaptics.current
    val reduce = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current

    val cases by store.cases.collectAsState()
    val bioOn by store.biometricsEnabled.collectAsState()
    val vaultCase = cases.firstOrNull { it.id == caseID }
    val caseName = vaultCase?.name ?: "Кейс"
    val level = vaultCase?.level

    var phase by remember { mutableStateOf<UPhase>(UPhase.Idle) }
    var key by remember { mutableStateOf("") }
    var fieldError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var wiped by remember { mutableStateOf(false) }
    var wipe by remember { mutableStateOf(com.anasjumabay.lokey.domain.WipePolicy.Off) }
    var showRecovery by remember { mutableStateOf(false) }
    var errorFlash by remember { mutableIntStateOf(0) }
    val shake = remember { Animatable(0f) }

    suspend fun doShake() {
        if (reduce) return
        shake.snapTo(0f); shake.animateTo(1f, tween(400, easing = LinearEasing))
    }

    suspend fun loadStatus(force: Boolean = false) {
        if (vaultCase?.isUnlocked == true && !force && phase == UPhase.Idle) { router.replaceTop(Route.VaultCase(caseID)); return }
        val st = try { repo.unlockStatus(caseID) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        val until = st?.lockedUntil
        if (until != null && until.isAfter(Instant.now())) phase = UPhase.LockedOut(until)
        else if (phase is UPhase.LockedOut) phase = UPhase.Idle
    }
    LaunchedEffect(caseID) { wipe = repo.wipePolicy; loadStatus() }

    suspend fun finishSuccess() {
        busy = true
        keyboard?.hide()
        phase = UPhase.Success
        haptics.soft()
        delay(if (reduce) 300 else 1150)
        router.replaceTop(Route.VaultCase(caseID))
    }

    fun handle(e: Throwable) {
        if (phase == UPhase.Scanning) phase = UPhase.Idle
        if (e is VaultError.LocalKeyWiped) wiped = true
        errorFlash++
        when (e) {
            is VaultError.WrongKey -> { haptics.error(); scope.launch { doShake() }; phase = UPhase.WrongKey(e.attemptsLeft); fieldError = "Ключ не подошёл" }
            is VaultError.LockedOut -> { haptics.error(); phase = UPhase.LockedOut(e.until) }
            is VaultError.LocalKeyWiped -> { haptics.error(); wiped = true; phase = UPhase.Idle }
            is VaultError.InvalidKeyFormat -> { haptics.warning(); scope.launch { doShake() }; fieldError = VaultError.InvalidKeyFormat.message }
            else -> store.showError(e)
        }
    }

    fun run(method: UnlockMethod) {
        busy = true; fieldError = null
        scope.launch {
            try { store.unlock(caseID, method); finishSuccess() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { busy = false; handle(e) }
        }
    }

    fun startBiometrics() {
        if (phase != UPhase.Idle || busy) return
        busy = true; fieldError = null
        phase = UPhase.Scanning
        scope.launch {
            val started = System.currentTimeMillis()
            try {
                store.unlock(caseID, UnlockMethod.Biometrics)
                val el = System.currentTimeMillis() - started
                if (el < 1400) delay(1400 - el)
                finishSuccess()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { busy = false; handle(e) }
        }
    }

    suspend fun finishDuress() {
        busy = true
        keyboard?.hide()
        phase = UPhase.Success
        haptics.soft()
        delay(if (reduce) 300 else 800)
        val first = store.cases.value.firstOrNull { it.isUnlocked }
        if (first != null) router.replaceTop(Route.VaultCase(first.id)) else router.popToRoot()
    }

    fun submitKey() {
        if (busy) return
        val digits = key.filter { it != '-' }
        if (digits.isEmpty()) return
        // Ровно 6 цифр — это не ключ кейса (ключ — 32 символа): сначала проверяем PIN «под принуждением».
        // Если это не он, обрабатываем как обычный ключ (засчитывается как неверная попытка).
        if (SecurityRules.isDuressPINFormatValid(digits)) {
            busy = true; fieldError = null
            scope.launch {
                try {
                    if (store.enterDuress(digits)) { finishDuress(); return@launch }
                } catch (e: CancellationException) { throw e } catch (_: Exception) { }
                busy = false
                run(UnlockMethod.KeyString(key))
            }
            return
        }
        run(UnlockMethod.KeyString(key))
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val data = try { withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)?.use { ins ->
                val buf = ins.readNBytes(4097)
                if (buf.size > 4096) ByteArray(0) else buf
            } } } catch (_: Exception) { null }
            if (data == null) fieldError = "Не удалось прочитать файл ключа"
            else if (data.isEmpty()) fieldError = "Это не файл ключа loKEY"
            else run(UnlockMethod.KeyFile(data))
        }
    }

    val glow = when (phase) {
        is UPhase.WrongKey, is UPhase.LockedOut -> c.danger
        UPhase.Success, UPhase.Scanning -> c.accent
        else -> c.purple
    }

    @Composable fun CaseHeader() {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (level != null) LevelTag(level.title, level.tint(c))
            Text(caseName, style = lkFont(28, FontWeight.ExtraBold), color = c.text, maxLines = 2, textAlign = TextAlign.Center)
        }
    }

    @Composable fun RecoveryButton() {
        if (vaultCase?.isRecoverable ?: true) {
            Box(
                Modifier.heightIn(min = 44.dp).clickable(remember { MutableInteractionSource() }, null) { showRecovery = true },
                contentAlignment = Alignment.Center,
            ) { Text("Восстановить по 12 словам", style = lkFont(15, FontWeight.Bold), color = c.accent) }
        }
    }

    @Composable fun KeySection() {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            LkTextField(
                "Ключ кейса", key, {
                    // Без вставки дефисов при вводе: иначе курсор «отстаёт» и символы встают не на свои места.
                    // Поле всё равно скрыто точками; KeyFormat.parse принимает ключ и без дефисов.
                    val f = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(32)
                    key = f; if (fieldError != null) fieldError = null
                    store.noteActivity()
                },
                Modifier.offset(x = (8f * sin(shake.value * PI * 4)).dp),
                placeholder = "XXXX-XXXX-XXXX-XXXX-…", error = fieldError, mono = true, monoSize = 16f, password = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { submitKey() }),
            )
            KeyGroupsMeter(key.count { it != '-' }, Modifier.padding(horizontal = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallButton("Вставить", Icons.Rounded.ContentPaste, Modifier.weight(1f), !busy) {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val s = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()
                    if (s != null) key = formatKey(s)
                }
                SmallButton("Файл .key", Icons.Rounded.UploadFile, Modifier.weight(1f), !busy) { importer.launch(arrayOf("*/*")) }
            }
            PrimaryButton("Открыть кейс", onClick = { submitKey() }, enabled = key.any { it != '-' } && !busy, loading = busy && phase == UPhase.Idle)
        }
    }

    Box(Modifier.lkScreen(glow, if (phase == UPhase.Success) 0.28f else 0.2f)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp)) {
                LkIconButton(Icons.Rounded.ChevronLeft, "Назад", { router.pop() })
            }
            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                val p = phase
                if (wiped) {
                    CaseHeader()
                    Box(Modifier.size(84.dp).clip(CircleShape).background(c.danger.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.VpnKeyOff, null, Modifier.size(32.dp), tint = c.danger)
                    }
                    Text("Ключ стёрт с этого телефона", style = lkFont(24, FontWeight.ExtraBold), color = c.text, textAlign = TextAlign.Center)
                    Text(
                        "Из-за неверных попыток ключ этого кейса удалён с устройства. Зашифрованная копия на сервере осталась, а открыть кейс можно ключом-файлом или по 12 словам.",
                        style = lkFont(15, FontWeight.Medium), color = c.text2, textAlign = TextAlign.Center,
                    )
                    PrimaryButton("Восстановить по 12 словам", { showRecovery = true })
                    SecondaryButton("К списку кейсов", { router.popToRoot() })
                } else when (p) {
                    is UPhase.LockedOut -> {
                        CaseHeader()
                        LockoutRing(p.until) { scope.launch { loadStatus(true) } }
                        Text("Кейс «$caseName» заблокирован", style = lkFont(22, FontWeight.ExtraBold), color = c.text, textAlign = TextAlign.Center)
                        Text(
                            "5 неверных попыток подряд. Мы защищаем ключ от перебора, поэтому следующая попытка будет через несколько минут.",
                            style = lkFont(15, FontWeight.Medium), color = c.text2, textAlign = TextAlign.Center,
                        )
                        Row(
                            Modifier.fillMaxWidth().lkCard(16.dp).padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.Checklist, null, Modifier.size(18.dp), tint = c.text2)
                            Text("Попытка записана в журнал", style = lkFont(14, FontWeight.SemiBold), color = c.text2)
                        }
                        RecoveryButton()
                        SecondaryButton("К списку кейсов", { router.popToRoot() })
                    }
                    is UPhase.WrongKey -> {
                        CaseHeader()
                        Box(
                            Modifier.offset(x = (8f * sin(shake.value * PI * 4)).dp).size(84.dp).clip(CircleShape).background(c.danger.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.Close, null, Modifier.size(32.dp), tint = c.danger) }
                        Text("Ключ не подошёл", style = lkFont(24, FontWeight.ExtraBold), color = c.text)
                        Text(
                            "Проверьте, что это ключ именно от кейса «$caseName». Ключи разных кейсов не взаимозаменяемы.",
                            style = lkFont(15, FontWeight.Medium), color = c.text2, textAlign = TextAlign.Center,
                        )
                        KeySection()
                        Column(
                            Modifier.fillMaxWidth().lkCard(18.dp).padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                repeat(if (wipe.enabled) wipe.clamped.maxAttempts else 5) { i -> Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(if (i < p.left) c.danger else c.track)) }
                            }
                            Text("Осталось попыток: ${p.left}", style = lkFont(15, FontWeight.ExtraBold), color = c.danger)
                            Text(
                                if (wipe.enabled) "Потом ключ этого кейса удалится с телефона" else "Потом кейс закроется на 5 минут",
                                style = lkFont(13, FontWeight.Medium), color = if (wipe.enabled) c.warn else c.muted,
                            )
                        }
                        SecondaryButton("Попробовать снова", { key = ""; fieldError = null; phase = UPhase.Idle })
                        RecoveryButton()
                    }
                    else -> {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            CaseHeader()
                            UnlockSuccessTile(
                                when (p) { UPhase.Success -> ScanPhase.Success; UPhase.Scanning -> ScanPhase.Scanning; else -> ScanPhase.Idle },
                                Modifier.padding(top = 6.dp), (vaultCase?.icon ?: CaseIcon.Key).vector(),
                            )
                            Text(
                                when (p) {
                                    UPhase.Success -> "Кейс разблокирован. Ключ расшифрован в памяти телефона."
                                    UPhase.Scanning -> "Смотрите на экран…"
                                    else -> "Кейс закрыт. Названия и содержимое файлов зашифрованы."
                                },
                                Modifier.widthIn(max = 300.dp), style = lkFont(15, FontWeight.Medium), color = c.text2, textAlign = TextAlign.Center,
                            )
                        }
                        if (bioOn) {
                            PrimaryButton(
                                if (p == UPhase.Scanning) "Сканируем…" else "Открыть по биометрии",
                                onClick = { startBiometrics() }, enabled = p == UPhase.Idle && !busy,
                            )
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Box(Modifier.weight(1f).height(1.dp).background(c.border))
                                Text("ИЛИ КЛЮЧОМ", style = lkFont(11, FontWeight.ExtraBold).copy(letterSpacing = 1.2.sp), color = c.muted)
                                Box(Modifier.weight(1f).height(1.dp).background(c.border))
                            }
                        }
                        KeySection()
                        Text(
                            "Ключ хранится в защищённом хранилище этого телефона. Сервер не может открыть кейс за вас.",
                            style = lkFont(13, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center,
                        )
                        if (wipe.enabled) {
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.warn.copy(alpha = 0.1f)).padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Rounded.Warning, null, Modifier.size(16.dp), tint = c.warn)
                                Text(
                                    "Включено экстренное стирание: после ${wipe.clamped.maxAttempts} неверных попыток ключ этого кейса удалится с телефона.",
                                    style = lkFont(13, FontWeight.SemiBold), color = c.warn,
                                )
                            }
                        }
                        RecoveryButton()
                    }
                }
            }
        }
        ErrorVignette(errorFlash)
    }

    if (showRecovery) {
        RecoverySheet(caseName, onDismiss = { showRecovery = false }) { words ->
            repo.recoverCase(caseID, words)
            store.refreshCases()
            showRecovery = false
            scope.launch { finishSuccess() }
        }
    }
}

@Composable
private fun SmallButton(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    val c = LocalLk.current
    Row(
        modifier.heightIn(min = 44.dp).alpha(if (enabled) 1f else 0.4f).clip(CircleShape).background(c.card)
            .border(1.dp, c.ink.copy(alpha = 0.1f), CircleShape)
            .clickable(remember { MutableInteractionSource() }, null, enabled = enabled, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = c.text)
        Text(title, style = lkFont(14, FontWeight.Bold), color = c.text)
    }
}

@Composable
private fun LockoutRing(until: Instant, onFinish: () -> Unit) {
    val c = LocalLk.current
    val left by produceState(maxOf(0L, java.time.Duration.between(Instant.now(), until).seconds.toInt() + 1L).toInt(), until) {
        while (true) {
            val l = maxOf(0L, kotlin.math.ceil(java.time.Duration.between(Instant.now(), until).toMillis() / 1000.0).toLong()).toInt()
            value = l
            if (l == 0) break
            delay(250)
        }
    }
    LaunchedEffect(left) { if (left == 0) onFinish() }
    val frac = (left / 300f).coerceIn(0f, 1f)
    Box(Modifier.size(220.dp).padding(top = 0.dp).drawBehind {
        val sw = 8.dp.toPx()
        drawArc(c.track, 0f, 360f, false, topLeft = Offset(sw / 2, sw / 2), size = Size(size.width - sw, size.height - sw), style = Stroke(sw))
        drawArc(c.danger, -90f, 360f * frac, false, topLeft = Offset(sw / 2, sw / 2), size = Size(size.width - sw, size.height - sw), style = Stroke(sw, cap = StrokeCap.Round))
    }, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(LkFormat.clock(left), style = lkMono(40, FontWeight.Bold), color = c.text)
            Text("ДО СЛЕДУЮЩЕЙ ПОПЫТКИ", style = lkFont(10, FontWeight.ExtraBold).copy(letterSpacing = 1.sp), color = c.muted, textAlign = TextAlign.Center)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecoverySheet(caseName: String, onDismiss: () -> Unit, onRecover: suspend (List<String>) -> Unit) {
    val c = LocalLk.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val words = text.lowercase().split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.bg, contentColor = c.text,
    ) {
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Восстановление по 12 словам", style = lkFont(22, FontWeight.ExtraBold), color = c.text)
            Text(
                "Введите фразу восстановления кейса «$caseName» через пробел в том порядке, в каком вы её записали.",
                style = lkFont(14, FontWeight.Medium), color = c.text2,
            )
            com.anasjumabay.lokey.ui.components.LkField("Слова (${words.size} из 12)", error = error) {
                BasicTextField(
                    text, { text = it; error = null },
                    Modifier.fillMaxWidth().heightIn(min = 96.dp).padding(vertical = 12.dp),
                    textStyle = lkFont(16, FontWeight.Medium).copy(color = c.text),
                    cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                    decorationBox = { inner -> if (text.isEmpty()) Text("слово1 слово2 слово3 …", style = lkFont(16, FontWeight.Medium), color = c.muted); inner() },
                )
            }
            PrimaryButton("Восстановить доступ", onClick = {
                busy = true
                scope.launch {
                    try { onRecover(words) }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { busy = false; haptics.error(); error = (e as? VaultError)?.message ?: "Не удалось восстановить доступ" }
                }
            }, enabled = words.size == 12 && !busy, loading = busy)
        }
    }
}
