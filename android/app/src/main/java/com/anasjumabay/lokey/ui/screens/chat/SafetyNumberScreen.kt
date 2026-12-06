package com.anasjumabay.lokey.ui.screens.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Dangerous
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.domain.ChatContact
import com.anasjumabay.lokey.domain.ChatVerifyOutcome
import com.anasjumabay.lokey.ui.components.LkTopBar
import com.anasjumabay.lokey.ui.components.PrimaryButton
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.components.lkPress
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.theme.LkMotion
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkFont
import com.anasjumabay.lokey.ui.theme.lkMono
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Код безопасности (iOS SafetyNumberView). */
@Composable
fun SafetyNumberScreen(contactID: String) {
    val c = LocalLk.current
    val repo = LocalChatRepository.current
    val router = LocalRouter.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()

    var contact by remember { mutableStateOf<ChatContact?>(null) }
    var shown by remember { mutableStateOf(false) }
    var showQR by remember { mutableStateOf(false) }

    LaunchedEffect(contactID) {
        contact = try { repo.contact(contactID) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        shown = true
    }

    Column(Modifier.lkScreen().statusBarsPadding()) {
        LkTopBar(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp), title = "Код безопасности", onBack = { router.pop() })
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(horizontal = 20.dp).padding(top = 16.dp, bottom = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            val cc = contact
            if (cc != null) {
                ChatAvatar(cc.name, 64.dp)
                Text("Чат с ${cc.name}", style = lkFont(20, FontWeight.ExtraBold), color = c.text)
                SafetyGrid(cc.safetyNumber, shown)
                Text(
                    "Сверьте эти цифры с собеседником лично или по звонку. Если они совпадают, то ваш разговор не перехвачен. Если нет, не доверяйте чату.",
                    style = lkFont(13, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center,
                )
                PrimaryButton(
                    if (cc.verified) "Контакт проверен" else "Отметить как проверенный",
                    {
                        scope.launch {
                            try {
                                repo.markVerified(cc.id, !cc.verified)
                                contact = repo.contact(cc.id)
                                haptics.success()
                            } catch (e: CancellationException) { throw e } catch (_: Exception) {}
                        }
                    },
                    fill = if (cc.verified) c.accentDim else c.accent,
                )
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).lkPress({ showQR = true }, 0.97f)
                        .lkCard(16.dp, stroke = c.accent.copy(alpha = 0.35f)),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    Icon(Icons.Rounded.QrCodeScanner, null, Modifier.size(20.dp), tint = c.accent)
                    Text("Сверить по QR", style = lkFont(15, FontWeight.Bold), color = c.accent)
                }
                Text("Или сверьте цифры выше вручную.", style = lkFont(12, FontWeight.Medium), color = c.muted)
            } else {
                CircularProgressIndicator(Modifier.size(28.dp), color = c.accent, strokeWidth = 2.5.dp)
            }
        }
    }

    if (showQR) {
        SafetyQrSheet(contactID, onChanged = { scope.launch { contact = try { repo.contact(contactID) } catch (e: CancellationException) { throw e } catch (_: Exception) { contact } } }) { showQR = false }
    }
}

@Composable
private fun SafetyGrid(s: String, shown: Boolean) {
    val c = LocalLk.current
    val rows = s.split("\n").filter { it.isNotBlank() }
    Column(
        Modifier.fillMaxWidth().lkCard(24.dp, stroke = c.accent.copy(alpha = 0.3f)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        rows.forEachIndexed { ri, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.split(" ").filter { it.isNotEmpty() }.forEachIndexed { ci, g ->
                    val a = remember { Animatable(0f) }
                    LaunchedEffect(shown) { if (shown) { kotlinx.coroutines.delay(((ri * 4 + ci) * 50).toLong()); a.animateTo(1f, tween(400)) } }
                    Text(
                        g, Modifier.graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 8.dp.toPx() },
                        style = lkMono(20, FontWeight.Bold), color = c.accent,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SafetyQrSheet(contactID: String, onChanged: () -> Unit, onDismiss: () -> Unit) {
    val c = LocalLk.current
    val repo = LocalChatRepository.current
    val haptics = LocalHaptics.current
    val clipboard = LocalClipboardManager.current
    val reduce = LocalReduceMotion.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var mode by remember { mutableStateOf(0) }
    var qr by remember { mutableStateOf<String?>(null) }
    var outcome by remember { mutableStateOf<ChatVerifyOutcome?>(null) }
    var handled by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(contactID) { qr = try { repo.verificationQR(contactID) } catch (e: CancellationException) { throw e } catch (_: Exception) { null } }

    fun check(code: String) {
        if (handled) return
        handled = true
        scope.launch {
            val r = try { repo.verify(code, contactID) } catch (e: CancellationException) { throw e } catch (_: Exception) { ChatVerifyOutcome.Invalid }
            outcome = r
            if (r == ChatVerifyOutcome.Match) haptics.success() else haptics.error()
            onChanged()
            if (r != ChatVerifyOutcome.Match) handled = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = state, containerColor = c.card, contentColor = c.text,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Сверить по QR", style = lkFont(20, FontWeight.ExtraBold), color = c.text)
                Spacer(Modifier.weight(1f))
                Box(Modifier.heightIn(min = 44.dp).lkPress(onDismiss, 0.95f, haptic = false), contentAlignment = Alignment.Center) {
                    Text("Готово", style = lkFont(16, FontWeight.Bold), color = c.accent)
                }
            }
            Segmented(listOf("Мой QR", "Сканировать"), mode, { mode = it })
            val o = outcome
            if (o == ChatVerifyOutcome.Match) {
                SuccessBlock(reduce)
            } else {
                if (o != null) WarningBlock(o) { handled = false; outcome = null; mode = 1 }
                if (mode == 0) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val q = qr
                        if (q != null) QrTile(q, 232.dp, 14.dp, 22.dp)
                        else Box(Modifier.height(260.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), color = c.accent, strokeWidth = 2.5.dp) }
                        Text(
                            "Покажите этот код собеседнику: пусть откроет «Сверить по QR» → «Сканировать». Потом отсканируйте его код.",
                            style = lkFont(13, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val shape = RoundedCornerShape(24.dp)
                        Box(Modifier.fillMaxWidth().height(300.dp).clip(shape).border(1.5.dp, c.accent.copy(alpha = 0.5f), shape)) {
                            QrScanner({ check(it) }, Modifier.fillMaxSize())
                        }
                        Text("Наведите камеру на QR собеседника", style = lkFont(13, FontWeight.Medium), color = c.muted)
                        Row(
                            Modifier.heightIn(min = 44.dp).lkPress({ clipboard.getText()?.text?.let { check(it) } }, 0.97f),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Rounded.ContentPaste, null, Modifier.size(16.dp), tint = c.accent)
                            Text("Вставить из буфера", style = lkFont(13, FontWeight.Bold), color = c.accent)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SuccessBlock(reduce: Boolean) {
    val c = LocalLk.current
    val pop = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduce) pop.animateTo(1f, LkMotion.bouncy(0.5f, 0.6f)) }
    Column(Modifier.fillMaxWidth().padding(top = 30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(120.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(120.dp).scale(0.4f + 0.6f * pop.value).clip(CircleShape).background(c.accent.copy(alpha = 0.15f)))
            Box(
                Modifier.size(120.dp).scale(1f + 0.25f * pop.value).alpha(0.8f * (1f - pop.value))
                    .border(3.dp, c.accent, CircleShape),
            )
            Icon(Icons.Rounded.Verified, null, Modifier.size(54.dp).scale(0.2f + 0.8f * pop.value), tint = c.accent)
        }
        Text("Контакт проверен", style = lkFont(20, FontWeight.ExtraBold), color = c.text)
        Text("Коды совпали: между вами нет подмены ключа.", style = lkFont(13, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center)
    }
}

@Composable
private fun WarningBlock(outcome: ChatVerifyOutcome, onRescan: () -> Unit) {
    val c = LocalLk.current
    val text = when (outcome) {
        ChatVerifyOutcome.Mismatch -> "Код не совпал — возможна подмена"
        ChatVerifyOutcome.WrongContact -> "Это QR другого собеседника"
        else -> "Это не QR проверки loKEY"
    }
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(c.dangerSolid.copy(alpha = 0.2f)).border(1.dp, c.danger.copy(alpha = 0.6f), shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Dangerous, null, Modifier.size(20.dp), tint = c.danger)
            Text(text, style = lkFont(15, FontWeight.ExtraBold), color = c.danger)
        }
        if (outcome == ChatVerifyOutcome.Mismatch) {
            Text("Не доверяйте этому чату. Сверьте цифры кода вручную по звонку или при встрече.", style = lkFont(12, FontWeight.Medium), color = c.danger)
        }
        Box(Modifier.heightIn(min = 44.dp).lkPress(onRescan, 0.97f, haptic = false), contentAlignment = Alignment.CenterStart) {
            Text("Сканировать снова", style = lkFont(13, FontWeight.Bold), color = c.text)
        }
    }
}
