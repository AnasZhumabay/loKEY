package com.anasjumabay.lokey.ui.screens.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anasjumabay.lokey.BuildConfig
import com.anasjumabay.lokey.app.securityScore
import com.anasjumabay.lokey.ui.components.BrandMark
import com.anasjumabay.lokey.ui.components.LkFormat
import com.anasjumabay.lokey.ui.components.lkPress
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.AppTab
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.nav.Overlay
import com.anasjumabay.lokey.ui.nav.Route
import com.anasjumabay.lokey.ui.screens.recap.RecapSeason
import com.anasjumabay.lokey.ui.theme.LkMotion
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import kotlinx.coroutines.launch

private val lockOptions = listOf(0 to "Сразу", 1 to "1 мин", 5 to "5 мин", 15 to "15 мин")

/** Настройки в формате Instagram: поиск сверху, «Центр аккаунта», плоские разделы со строками, внизу — информация и выход (iOS SettingsView). */
@Composable
fun SettingsScreen() {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val router = LocalRouter.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()

    val account by store.account.collectAsState()
    val appearance by store.appearance.collectAsState()
    val autoMin by store.autoLockMinutes.collectAsState()
    val storage by store.storage.collectAsState()
    val archivedIds by store.archivedCaseIDs.collectAsState()
    val casesAll by store.cases.collectAsState()
    val blocked by store.blockedContactIDs.collectAsState()
    val unread by store.chatUnread.collectAsState()
    val shake by store.shakeToLock.collectAsState()
    val hideNames by store.hideNamesInWidgets.collectAsState()
    // подписки, от которых зависит степень защиты
    val bio by store.biometricsEnabled.collectAsState()
    val keysSaved by store.keysSaved.collectAsState()
    val score = remember(account, autoMin, bio, keysSaved, hideNames) { store.securityScore }

    var query by rememberSaveable { mutableStateOf("") }
    var pickLock by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }

    val archived = casesAll.count { it.id in archivedIds }
    val lockTitle = lockOptions.firstOrNull { it.first == autoMin }?.second ?: "$autoMin мин"
    val storageTitle = storage?.let { "${LkFormat.bytes(it.usedBytes)} из ${LkFormat.bytes(it.limitBytes)}" }

    val accountItem = SettingsItem(
        "account", "Центр аккаунта", "Пароль, биометрия, двухфакторный вход, устройства",
        listOf("аккаунт", "пароль", "email", "почта", "2fa", "mfa", "биометрия", "отпечаток", "ключи", "12 слов", "устройства", "сеансы", "защита", "account", "password", "security"),
        action = { router.push(Route.AccountCenter) },
    )
    val sections = listOf(
        SettingsSection("use", "Как вы используете loKEY", listOf(
            SettingsItem("recap", "Итоги года", "Твой ${RecapSeason.year()} под замком", listOf("итоги", "год", "статистика", "recap", "year"),
                action = { router.present(Overlay.Recap) }),
            SettingsItem("favorites", "Избранное", keywords = listOf("favorites"), action = { router.selectTab(AppTab.Favorites) }),
            SettingsItem("archive", "Архив", keywords = listOf("archive", "скрытые", "кейсы"),
                trailing = if (archived > 0) "$archived" else null, action = { router.push(Route.Archive) }),
            SettingsItem("journal", "Журнал событий", keywords = listOf("activity", "история", "действия"), action = { router.selectTab(AppTab.Journal) }),
            SettingsItem("reminders", "Сроки документов", keywords = listOf("уведомления", "напоминания", "notifications"), action = { router.push(Route.Reminders) }),
            SettingsItem("trash", "Корзина", keywords = listOf("удалённые", "trash"), action = { router.push(Route.Trash) }),
        )),
        SettingsSection("protect", "Защита", listOf(
            SettingsItem("autolock", "Автоблокировка", keywords = listOf("блокировка", "таймер", "auto-lock"), trailing = lockTitle, action = { pickLock = true }),
            SettingsItem("shake", "Закрывать встряхиванием", "Потрясите телефон — все кейсы закроются", listOf("shake"),
                checked = shake, onToggle = { store.setShakeToLock(it) }),
            SettingsItem("panic", "Под принуждением", "Ложное хранилище и аварийное стирание", listOf("паника", "стирание", "duress", "pin"),
                action = { router.push(Route.Panic) }),
        )),
        SettingsSection("visibility", "Кто видит ваши данные", listOf(
            SettingsItem("widgets", "Скрывать названия в виджетах", "Названия кейсов не видны на экране", listOf("виджет", "widget", "экран блокировки"),
                checked = hideNames, onToggle = { store.setHideNamesInWidgets(it) }),
            SettingsItem("shared", "Общие кейсы", keywords = listOf("доступ", "поделиться", "shared"), action = { router.push(Route.SharedCases) }),
        )),
        SettingsSection("people", "Как другие могут связаться с вами", listOf(
            SettingsItem("chat", "Защищённый чат", keywords = listOf("сообщения", "chat", "messages"),
                trailing = if (unread > 0) "$unread" else null, trailingColor = c.accent, action = { router.push(Route.Chats) }),
            SettingsItem("blocked", "Заблокированные", keywords = listOf("блок", "blocked", "контакты"),
                trailing = if (blocked.isNotEmpty()) "${blocked.size}" else null, action = { router.push(Route.Blocked) }),
        )),
        SettingsSection("app", "Приложение и медиа", listOf(
            SettingsItem("backup", "Резервная копия", keywords = listOf("копия", "backup"), action = { router.push(Route.Backup) }),
            SettingsItem("plans", "Хранилище и тариф", keywords = listOf("место", "тариф", "storage", "plan"), trailing = storageTitle, action = { router.push(Route.Plans) }),
            SettingsItem("appearance", "Оформление", keywords = listOf("тема", "светлая", "тёмная", "тёмный", "светлый", "theme", "dark", "light"),
                trailing = appearance.title, action = { router.push(Route.Appearance) }),
            SettingsItem("a11y", "Специальные возможности", keywords = listOf("текст", "шрифт", "анимация", "вибрация", "accessibility"),
                action = { router.push(Route.Accessibility) }),
        )),
        SettingsSection("info", "Информация и поддержка", listOf(
            SettingsItem("help", "Помощь", keywords = listOf("вопросы", "faq", "help", "поддержка"), action = { router.push(Route.Help) }),
            SettingsItem("privacy", "Центр конфиденциальности", keywords = listOf("приватность", "шифрование", "privacy", "данные"), action = { router.push(Route.PrivacyCenter) }),
            SettingsItem("about", "О приложении", keywords = listOf("версия", "about", "лицензии"), action = { router.push(Route.About) }),
        )),
    )
    val signOutItem = SettingsItem("signout", "Выйти из аккаунта", keywords = listOf("выход", "log out", "sign out"),
        tint = c.danger, chevron = false, action = { confirmSignOut = true })

    Column(Modifier.lkScreen(strength = 0.12f).statusBarsPadding().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 124.dp)) {
        Text("Настройки и действия", Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 20.dp).padding(bottom = 8.dp),
            style = lkFont(26, FontWeight.ExtraBold).copy(letterSpacing = (-0.7).sp), color = c.text)
        SearchField(query, { query = it }, Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp))

        val q = query.trim()
        if (q.isEmpty()) {
            AccountCenterCard(account?.username ?: "username", score, Modifier.lkAppear(0)) { router.push(Route.AccountCenter) }
            sections.forEachIndexed { i, s -> Box(Modifier.lkAppear(minOf(i + 1, 6))) { SettingsSectionView(s) } }
            SettingsHeader("Вход")
            SettingsCard {
                account?.username?.let { name ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Avatar(name, 30)
                        Text("@$name", Modifier.weight(1f), style = lkFont(16, FontWeight.Medium), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Вы вошли", style = lkFont(13, FontWeight.Medium), color = c.muted)
                    }
                    SettingsDivider()
                }
                SettingsItemRow(signOutItem)
            }
            Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BrandMark(Modifier.alpha(0.5f), height = 22.dp)
                Text("loKEY ${BuildConfig.VERSION_NAME}", style = lkFont(12, FontWeight.Medium), color = c.muted)
            }
        } else {
            val hits = (listOf(accountItem) + sections.flatMap { it.items } + signOutItem).filter { it.matches(q) }
            if (hits.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp).padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Search, null, Modifier.size(30.dp), tint = c.muted)
                    Text("Ничего не найдено по «$q»", style = lkFont(16, FontWeight.Bold), color = c.text, textAlign = TextAlign.Center)
                    Text("Попробуйте «пароль», «чат», «копия» или «архив»", style = lkFont(14, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center)
                }
            } else {
                SettingsHeader("Результаты")
                SettingsCard {
                    hits.forEachIndexed { i, item -> if (i > 0) SettingsDivider(); SettingsItemRow(item) }
                }
            }
        }
    }

    if (pickLock) {
        AlertDialog(
            onDismissRequest = { pickLock = false }, containerColor = c.card,
            title = { Text("Автоблокировка", style = lkFont(18, FontWeight.ExtraBold), color = c.text) },
            text = {
                Column {
                    Text("Через сколько закрывать открытый кейс без действий", style = lkFont(13, FontWeight.Medium), color = c.sub, modifier = Modifier.padding(bottom = 8.dp))
                    lockOptions.forEach { (v, label) -> Choice(label, autoMin == v) { store.setAutoLockMinutes(v); haptics.soft(); pickLock = false } }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton({ pickLock = false }) { Text("Отмена", color = c.accent, style = lkFont(15, FontWeight.Bold)) } },
        )
    }
    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false }, containerColor = c.card,
            title = { Text("Выйти из аккаунта?", style = lkFont(18, FontWeight.ExtraBold), color = c.text) },
            text = { Text("Все кейсы будут закрыты. Ключи останутся у вас.", style = lkFont(14, FontWeight.Medium), color = c.sub) },
            confirmButton = { TextButton({ confirmSignOut = false; scope.launch { store.signOut() } }) { Text("Выйти", color = c.danger, style = lkFont(15, FontWeight.Bold)) } },
            dismissButton = { TextButton({ confirmSignOut = false }) { Text("Отмена", color = c.accent, style = lkFont(15, FontWeight.Bold)) } },
        )
    }
}


/** Круглый аватар с первой буквой на градиенте акцента. */
@Composable
internal fun Avatar(name: String, sizeDp: Int) {
    val c = LocalLk.current
    Box(
        Modifier.size(sizeDp.dp).clip(CircleShape).background(Brush.linearGradient(listOf(c.accent, c.accentDim))).border(1.dp, c.ink.copy(alpha = 0.12f), CircleShape),
        contentAlignment = Alignment.Center,
    ) { Text(name.take(1).uppercase(), style = lkFont((sizeDp * 0.43f).toInt(), FontWeight.ExtraBold), color = c.bg) }
}

/** Цвет степени защиты: зелёный / жёлтый / красный (как iOS). */
@Composable
internal fun scoreColor(score: Float) = LocalLk.current.let { if (score >= 0.8f) it.accent else if (score >= 0.5f) it.warn else it.danger }

@Composable
private fun AccountCenterCard(name: String, score: Float, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalLk.current
    val color = scoreColor(score)
    val anim by animateFloatAsState(score, LkMotion.spring(), label = "score")
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.padding(horizontal = 16.dp).padding(top = 10.dp).fillMaxWidth().lkPress(onClick, 0.98f).clip(shape)
            .background(Brush.linearGradient(listOf(c.accent.copy(alpha = 0.10f), c.card)), shape)
            .border(1.dp, c.accent.copy(alpha = 0.18f), shape),
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(name, 56)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("@$name", style = lkFont(19, FontWeight.ExtraBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Центр аккаунта", style = lkFont(13, FontWeight.Medium), color = c.muted)
            }
            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = c.muted.copy(alpha = 0.7f))
        }
        SettingsDivider(16.dp)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(26.dp).drawBehind {
                val w = 4.dp.toPx()
                drawCircle(c.ink.copy(alpha = 0.08f), radius = size.minDimension / 2 - w / 2, style = Stroke(w))
                drawArc(color, -90f, 360f * anim, false, topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2),
                    size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
            })
            Text("Степень защиты ${(score * 100).toInt()} из 100", Modifier.weight(1f), style = lkFont(14, FontWeight.SemiBold), color = c.text2)
            Text(if (score >= 1f) "Всё настроено" else "Улучшить", style = lkFont(13, FontWeight.Bold), color = color)
        }
    }
}

@Composable
internal fun SearchField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String = "Поиск") {
    val c = LocalLk.current
    Row(
        modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(12.dp)).background(c.card2).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.Search, null, Modifier.size(18.dp), tint = c.muted)
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, style = lkFont(16, FontWeight.Medium), color = c.muted)
            BasicTextField(value, onChange, Modifier.fillMaxWidth(), singleLine = true, textStyle = lkFont(16, FontWeight.Medium).copy(color = c.text),
                cursorBrush = SolidColor(c.accent), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search))
        }
        if (value.isNotEmpty()) {
            Box(Modifier.size(40.dp).clickable(remember { MutableInteractionSource() }, null) { onChange("") }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Cancel, "Очистить поиск", Modifier.size(18.dp), tint = c.muted)
            }
        } else Spacer(Modifier.width(12.dp))
    }
}

@Composable
internal fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = LocalLk.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(remember { MutableInteractionSource() }, null, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = lkFont(16, if (selected) FontWeight.Bold else FontWeight.Medium), color = if (selected) c.accent else c.text)
        if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = c.accent)
    }
}
