package com.anasjumabay.lokey.ui.screens.chat

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.BuildConfig
import com.anasjumabay.lokey.domain.ChatInvite
import com.anasjumabay.lokey.ui.components.LkTopBar
import com.anasjumabay.lokey.ui.components.PrimaryButton
import com.anasjumabay.lokey.ui.components.SecondaryButton
import com.anasjumabay.lokey.ui.components.lkPress
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.nav.Route
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkFont
import com.anasjumabay.lokey.ui.theme.lkMono
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Сегментный переключатель (iOS segmented Picker). */
@Composable
internal fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = LocalLk.current
    Row(modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(10.dp)).background(c.ink.copy(alpha = 0.07f)).padding(2.dp)) {
        options.forEachIndexed { i, t ->
            val on = i == selected
            Box(
                Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(8.dp))
                    .background(if (on) c.card2 else Color.Transparent).lkPress({ onSelect(i) }, 0.98f, haptic = false, role = androidx.compose.ui.semantics.Role.Tab),
                contentAlignment = Alignment.Center,
            ) { Text(t, style = lkFont(14, if (on) FontWeight.Bold else FontWeight.Medium), color = if (on) c.text else c.text2) }
        }
    }
}

/** Рамка сканера с бегущей линией. */
@Composable
internal fun ScanFrame(modifier: Modifier = Modifier) {
    val c = LocalLk.current
    val reduce = LocalReduceMotion.current
    val sweep = if (reduce) 0f else {
        val t = rememberInfiniteTransition(label = "sweep")
        val v by t.animateFloat(-90f, 90f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "v")
        v
    }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(36.dp)) {
            drawRoundRect(
                c.accent, cornerRadius = CornerRadius(24.dp.toPx()),
                style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(40.dp.toPx(), 220.dp.toPx()))),
            )
        }
        Box(
            Modifier.offset(y = sweep.dp).size(190.dp, 2.dp)
                .shadow(6.dp, RoundedCornerShape(1.dp), ambientColor = c.accent, spotColor = c.accent).background(c.accent),
        )
    }
}

/** Добавление собеседника (iOS AddContactView). */
@Composable
fun AddContactScreen() {
    val c = LocalLk.current
    val repo = LocalChatRepository.current
    val router = LocalRouter.current
    val haptics = LocalHaptics.current
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf(0) }
    var invite by remember { mutableStateOf<ChatInvite?>(null) }
    var demo by remember { mutableStateOf<String?>(null) }
    var pasted by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        invite = try { repo.myInvite() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        demo = if (BuildConfig.USE_MOCKS) try { repo.demoInvite() } catch (e: CancellationException) { throw e } catch (_: Exception) { null } else null
    }

    fun add(code: String) {
        if (busy) return
        busy = true; error = null
        scope.launch {
            try {
                val contact = repo.addContact(code)
                haptics.success()
                router.replaceTop(Route.Chat(contact.id))
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                haptics.error()
                error = e.message?.takeIf { it.isNotBlank() } ?: "Не удалось добавить контакт"
            } finally { busy = false }
        }
    }

    Column(Modifier.lkScreen().statusBarsPadding()) {
        LkTopBar(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp), title = "Добавить контакт", onBack = { router.pop() })
        Segmented(listOf("Мой код", "Сканировать"), mode, { mode = it }, Modifier.padding(horizontal = 20.dp).padding(top = 12.dp))
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(horizontal = 20.dp).padding(top = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (mode == 0) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    val inv = invite
                    if (inv != null) {
                        QrTile(
                            inv.string, 230.dp, 16.dp, 28.dp,
                            Modifier.shadow(20.dp, RoundedCornerShape(28.dp), ambientColor = c.accent.copy(alpha = 0.25f), spotColor = c.accent.copy(alpha = 0.25f)),
                        )
                        Text("@" + inv.username, style = lkFont(18, FontWeight.ExtraBold), color = c.text)
                        Text(
                            "Покажите этот код человеку, с которым хотите общаться. Он отсканирует его в своём loKEY.",
                            style = lkFont(13, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center,
                        )
                        SecondaryButton("Отправить приглашение", {
                            val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, inv.string) }
                            ctx.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        })
                        Text(
                            "Код содержит только ваш публичный ключ. Он безопасен, но отправляйте его только тем, кому доверяете.",
                            style = lkFont(11, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center,
                        )
                    } else {
                        Box(Modifier.fillMaxWidth().height(230.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(28.dp), color = c.accent, strokeWidth = 2.5.dp)
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val shape = RoundedCornerShape(28.dp)
                    Box(Modifier.fillMaxWidth().height(320.dp).clip(shape).border(2.dp, c.accent.copy(alpha = 0.5f), shape)) {
                        QrScanner({ code -> add(code) }, Modifier.fillMaxSize())
                        ScanFrame()
                    }
                    Text("Наведите камеру на QR-код собеседника", style = lkFont(13, FontWeight.Medium), color = c.muted)
                }
            }

            // Вставка приглашения
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "ИЛИ ВСТАВЬТЕ ПРИГЛАШЕНИЕ",
                    style = lkFont(11, FontWeight.ExtraBold).copy(letterSpacing = androidx.compose.ui.unit.TextUnit(1f, androidx.compose.ui.unit.TextUnitType.Sp)),
                    color = c.muted,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.weight(1f).height(48.dp).clip(CircleShape).background(c.card).border(1.dp, c.border, CircleShape).padding(horizontal = 14.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicTextField(
                            pasted, { pasted = it }, Modifier.fillMaxWidth(), singleLine = true,
                            textStyle = lkMono(13, FontWeight.Medium).copy(color = c.text),
                            cursorBrush = SolidColor(c.accent),
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                            decorationBox = { inner -> if (pasted.isEmpty()) Text("lokey://add?…", style = lkMono(13, FontWeight.Medium), color = c.muted); inner() },
                        )
                    }
                    Box(
                        Modifier.size(48.dp).lkPress({ clipboard.getText()?.text?.let { pasted = it } }, 0.9f).clip(CircleShape).background(c.card).border(1.dp, c.border, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.ContentPaste, "Вставить", Modifier.size(20.dp), tint = c.text) }
                }
                PrimaryButton("Добавить", { add(pasted) }, enabled = pasted.isNotBlank() && !busy, loading = busy)
            }

            demo?.let { s ->
                Row(
                    Modifier.fillMaxWidth().lkPress({ add(s) }, 0.97f).clip(RoundedCornerShape(18.dp)).background(c.accent.copy(alpha = 0.06f))
                        .dashedRound(c.accent.copy(alpha = 0.3f), 18.dp).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ChatAvatar("А", 40.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text("Демо-собеседница Алиса", style = lkFont(14, FontWeight.Bold), color = c.text)
                        Text("Только для разработки: отвечает с настоящим шифрованием", style = lkFont(11, FontWeight.Medium), color = c.muted)
                    }
                    Icon(Icons.Rounded.AddCircle, null, Modifier.size(24.dp), tint = c.accent)
                }
            }

            AnimatedVisibility(error != null, enter = fadeIn(), exit = fadeOut()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Warning, null, Modifier.size(16.dp), tint = c.danger)
                    Text(error ?: "", style = lkFont(13, FontWeight.SemiBold), color = c.danger)
                }
            }
        }
    }
}

private fun Modifier.dashedRound(color: Color, radius: androidx.compose.ui.unit.Dp): Modifier = this.drawBehind {
    drawRoundRect(
        color, cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))),
    )
}
