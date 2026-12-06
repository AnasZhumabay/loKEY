package com.anasjumabay.lokey.ui.screens.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LockClock
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.ui.components.LkLockToggle
import com.anasjumabay.lokey.ui.components.LkTopBar
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkFont

// Общие элементы экранов настроек в стиле карточек (порт iOS SettingsKit.swift):
// разделы — скруглённые карточки, у каждой строки плитка с насыщенным градиентом,
// значение справа и шеврон, разделители с отступом от плитки.

/** Один пункт настроек: либо переход ([action]), либо переключатель ([checked] + [onToggle]). */
class SettingsItem(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    /** Слова для поиска (кроме заголовка и подписи). */
    val keywords: List<String> = emptyList(),
    val trailing: String? = null,
    val trailingColor: Color? = null,
    /** Цвет заголовка (например, красный у «Выйти»). */
    val tint: Color? = null,
    val checked: Boolean? = null,
    val onToggle: ((Boolean) -> Unit)? = null,
    val disabled: Boolean = false,
    val chevron: Boolean = true,
    val action: (() -> Unit)? = null,
) {
    val tile: SettingsTileStyle get() = SettingsPalette.style(id)
    val icon: ImageVector get() = SettingsPalette.icon(id)

    fun matches(q: String): Boolean =
        (listOf(title, subtitle ?: "") + keywords).joinToString(" ").contains(q, ignoreCase = true)
}

class SettingsSection(val id: String, val title: String?, val items: List<SettingsItem>)

/** Насыщенные градиенты плиток (только фон иконок). */
enum class SettingsTileStyle(top: Long, bottom: Long) {
    Teal(0xFF3ED1C8, 0xFF1F9690), Blue(0xFF5B9BFF, 0xFF2F68E0), Purple(0xFFA88BFF, 0xFF6E4FE0),
    Orange(0xFFFFA552, 0xFFEB7414), Yellow(0xFFFFCF4D, 0xFFF0A30A), Red(0xFFFF7A6B, 0xFFDE3C33),
    Green(0xFF4FD68A, 0xFF20A35C), Gray(0xFF9AA3B0, 0xFF646D7A);

    val colors = listOf(Color(top), Color(bottom))
}

object SettingsPalette {
    fun style(id: String): SettingsTileStyle = when (id) {
        "favorites" -> SettingsTileStyle.Yellow
        "shake", "keys", "haptics", "reminders" -> SettingsTileStyle.Orange
        "archive", "backup", "email", "a11y" -> SettingsTileStyle.Blue
        "journal", "shared", "plans", "privacy", "mfa", "motion", "recap" -> SettingsTileStyle.Purple
        "panic", "blocked", "signout" -> SettingsTileStyle.Red
        "sessions", "chat" -> SettingsTileStyle.Green
        "appearance", "trash", "widgets", "about", "system", "licenses" -> SettingsTileStyle.Gray
        else -> SettingsTileStyle.Teal
    }

    /** Единый набор залитых иконок (аналоги SF Symbols на iOS). */
    fun icon(id: String): ImageVector = when (id) {
        "account" -> Icons.Rounded.AccountCircle
        "favorites" -> Icons.Rounded.Star
        "archive" -> Icons.Rounded.Archive
        "journal" -> Icons.Rounded.MonitorHeart
        "reminders" -> Icons.Rounded.NotificationsActive
        "trash" -> Icons.Rounded.Delete
        "autolock" -> Icons.Rounded.LockClock
        "shake" -> Icons.Rounded.Vibration
        "panic" -> Icons.Rounded.GppMaybe
        "widgets" -> Icons.Rounded.VisibilityOff
        "shared" -> Icons.Rounded.Group
        "chat" -> Icons.Rounded.Forum
        "blocked" -> Icons.Rounded.PanTool
        "backup" -> Icons.Rounded.CloudSync
        "plans" -> Icons.Rounded.Storage
        "appearance" -> Icons.Rounded.Contrast
        "recap", "motion" -> Icons.Rounded.AutoAwesome
        "a11y" -> Icons.Rounded.AccessibilityNew
        "help" -> Icons.Rounded.QuestionAnswer
        "privacy" -> Icons.Rounded.Security
        "about" -> Icons.Rounded.Info
        "signout" -> Icons.Rounded.Logout
        "faceid" -> Icons.Rounded.Fingerprint
        "mfa" -> Icons.Rounded.VerifiedUser
        "email" -> Icons.Rounded.Email
        "keys" -> Icons.Rounded.Key
        "sessions" -> Icons.Rounded.Devices
        "haptics" -> Icons.Rounded.TouchApp
        "system" -> Icons.Rounded.Settings
        "licenses" -> Icons.Rounded.Description
        else -> Icons.Rounded.Settings
    }
}

/** Заголовок над карточкой (без прописных: иначе «loKEY» искажается). */
@Composable
fun SettingsHeader(title: String) {
    Text(
        title, Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 22.dp, bottom = 8.dp),
        style = lkFont(14, FontWeight.Bold), color = LocalLk.current.muted,
    )
}

/** Карточка-контейнер для строк. */
@Composable
fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    val c = LocalLk.current
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(shape).background(c.card, shape).border(1.dp, c.borderSoft, shape),
        content = content,
    )
}

/** Разделитель внутри карточки: начинается от текста, а не от края. */
@Composable
fun SettingsDivider(inset: Dp = 60.dp) {
    Box(Modifier.padding(start = inset).fillMaxWidth().height(0.5.dp).background(LocalLk.current.ink.copy(alpha = 0.08f)))
}

/** Плитка с иконкой: градиент, белый значок, мягкий блик сверху. */
@Composable
fun SettingsTile(icon: ImageVector, style: SettingsTileStyle, size: Dp = 30.dp) {
    val shape = RoundedCornerShape(size * 0.27f)
    Box(
        Modifier.size(size).clip(shape).background(Brush.verticalGradient(style.colors))
            .drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), endY = this.size.height / 2))
            }
            .border(0.5.dp, Color.White.copy(alpha = 0.14f), shape),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(size * 0.56f), tint = Color.White) }
}

@Composable
fun SettingsItemRow(item: SettingsItem) {
    val c = LocalLk.current
    val haptics = LocalHaptics.current
    val label: @Composable (Modifier) -> Unit = { m ->
        Row(m.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            SettingsTile(item.icon, item.tile)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.title, style = lkFont(16, FontWeight.SemiBold), color = item.tint ?: c.text, maxLines = 2)
                if (item.subtitle != null) Text(item.subtitle, style = lkFont(13, FontWeight.Normal), color = c.muted)
            }
        }
    }
    if (item.checked != null) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp)
                .clickable(remember { MutableInteractionSource() }, null, enabled = !item.disabled) { haptics.soft(); item.onToggle?.invoke(!item.checked) },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            label(Modifier.weight(1f))
            if (item.disabled) CircularProgressIndicator(Modifier.size(18.dp), color = c.accent, strokeWidth = 2.dp)
            LkLockToggle(item.checked, { haptics.soft(); item.onToggle?.invoke(it) }, enabled = !item.disabled)
        }
    } else {
        val src = remember { MutableInteractionSource() }
        val pressed by src.collectIsPressedAsState()
        Row(
            Modifier.fillMaxWidth().background(c.ink.copy(alpha = if (pressed) 0.07f else 0f))
                .clickable(src, null) { item.action?.invoke() }
                .heightIn(min = 52.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            label(Modifier.weight(1f))
            if (item.trailing != null) {
                Text(item.trailing, style = lkFont(15, FontWeight.Medium), color = item.trailingColor ?: c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (item.chevron) Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = c.muted.copy(alpha = 0.7f))
        }
    }
}

/** Раздел: заголовок и карточка со строками. */
@Composable
fun SettingsSectionView(section: SettingsSection) {
    Column {
        if (section.title != null) SettingsHeader(section.title)
        SettingsCard {
            section.items.forEachIndexed { i, item ->
                if (i > 0) SettingsDivider()
                SettingsItemRow(item)
            }
        }
    }
}

/** Каркас вложенного экрана настроек: шапка с «Назад», прокрутка, фон. */
@Composable
fun SettingsPage(title: String, content: @Composable ColumnScope.() -> Unit) {
    val router = LocalRouter.current
    Column(Modifier.lkScreen(strength = 0.12f).statusBarsPadding()) {
        LkTopBar(Modifier.padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 4.dp), title = title, onBack = { router.pop() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 60.dp), content = content)
    }
}

/** Появление по очереди (как iOS .lkAppear(i)): сдвиг снизу + проявление. */
@Composable
fun Modifier.lkAppear(index: Int): Modifier {
    val reduce = LocalReduceMotion.current
    val a = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduce) a.animateTo(1f, tween(380, delayMillis = 40 * index)) }
    return this.graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 18.dp.toPx() }
}
