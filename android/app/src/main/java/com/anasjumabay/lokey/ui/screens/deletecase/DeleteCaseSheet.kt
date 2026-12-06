package com.anasjumabay.lokey.ui.screens.deletecase

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.domain.VaultCase
import com.anasjumabay.lokey.ui.components.LkFormat
import com.anasjumabay.lokey.ui.components.SecondaryButton
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRepository
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.screens.home.pluralFiles
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Удаление кейса: ввод названия + удержание кнопки 1 с (iOS DeleteCaseSheet). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeleteCaseSheet(caseID: String) {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val repo = LocalRepository.current
    val router = LocalRouter.current
    val haptics = LocalHaptics.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val cases by store.cases.collectAsState()

    var snapshot by remember { mutableStateOf<VaultCase?>(null) }
    val live = cases.firstOrNull { it.id == caseID }
    if (live != null) snapshot = live
    val vaultCase = live ?: snapshot
    val name = vaultCase?.name ?: ""

    var typed by remember { mutableStateOf("") }
    val progress = remember { Animatable(0f) }
    var holdJob by remember { mutableStateOf<Job?>(null) }
    var isDeleting by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val matches = name.isNotEmpty() && typed.trim().lowercase() == name.lowercase()

    fun cancelHold() {
        if (isDeleting) return
        holdJob?.cancel(); holdJob = null
        if (progress.value > 0f) scope.launch { progress.animateTo(0f, tween(200)) }
    }

    fun performDelete() {
        if (isDeleting) return
        isDeleting = true
        scope.launch {
            try {
                repo.purgeCase(caseID)
                done = true
                store.refreshCases()
                router.dismissOverlay()
                router.popToRoot()
                store.showToast("Кейс удалён")
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                store.showError(e)
                isDeleting = false; holdJob = null
                progress.animateTo(0f, tween(200))
            }
        }
    }

    fun beginHold() {
        if (!matches || holdJob != null || isDeleting || done) return
        focus.clearFocus()
        holdJob = scope.launch {
            progress.animateTo(1f, tween(1000, easing = LinearEasing))
            haptics.heavy()
            performDelete()
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isDeleting) router.dismissOverlay() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.bg, contentColor = c.text,
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().navigationBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                val s = RoundedCornerShape(18.dp)
                Box(Modifier.size(56.dp).clip(s).background(c.danger.copy(alpha = 0.14f)).border(1.dp, c.danger.copy(alpha = 0.4f), s), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Delete, null, Modifier.size(24.dp), tint = c.danger)
                }
                Text("Удалить кейс\n«$name»?", style = lkFont(24, FontWeight.ExtraBold), color = c.text, maxLines = 3)
            }
            val files = vaultCase?.fileCount ?: 0
            Text(
                buildAnnotatedString {
                    append("Будут стёрты ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = c.text)) { append("$files ${pluralFiles(files)} · ${LkFormat.bytes(vaultCase?.bytes ?: 0)}") }
                    append(" и ключ кейса. Откатить это нельзя: даже если вы передумаете, мы не сможем ничего вернуть.")
                },
                style = lkFont(14, FontWeight.Medium), color = c.sub,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Чтобы подтвердить, введите название кейса", style = lkFont(13, FontWeight.Bold), color = c.text2)
                val fs = RoundedCornerShape(16.dp)
                Box(
                    Modifier.fillMaxWidth().height(54.dp).clip(fs).background(c.bg)
                        .border(1.dp, if (focused) c.danger else c.ink.copy(alpha = 0.1f), fs).padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        typed, { typed = it; cancelHold() },
                        Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
                        singleLine = true,
                        textStyle = lkFont(16, FontWeight.SemiBold).copy(color = c.text),
                        cursorBrush = SolidColor(c.danger),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                        decorationBox = { inner -> if (typed.isEmpty()) Text(name, style = lkFont(16, FontWeight.SemiBold), color = c.muted); inner() },
                    )
                }
            }
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val label = if (!matches) "Введите название"
                else if (done) "Удалено" else if (progress.value > 0f) "Держите…" else "Удерживайте, чтобы удалить навсегда"
                Box(
                    Modifier.fillMaxWidth().height(56.dp).clip(CircleShape)
                        .background(if (matches) c.dangerSolid else c.track)
                        .pointerInput(matches, isDeleting, done) {
                            detectTapGestures(onPress = {
                                beginHold()
                                tryAwaitRelease()
                                if (!done) cancelHold()
                            })
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(progress.value).background(c.ink.copy(alpha = 0.22f)))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val fg = if (matches) Color.White else c.muted
                        if (isDeleting) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp), tint = fg)
                        Text(label, style = lkFont(16, FontWeight.ExtraBold), color = fg, maxLines = 1)
                    }
                }
                SecondaryButton("Отмена", onClick = { router.dismissOverlay() }, enabled = !isDeleting)
            }
        }
    }
}
