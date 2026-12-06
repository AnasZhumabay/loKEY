package com.anasjumabay.lokey.ui.screens.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.BuildConfig
import com.anasjumabay.lokey.ui.components.BrandMark
import com.anasjumabay.lokey.ui.nav.AppTab
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.nav.Route
import com.anasjumabay.lokey.app.AppTextSize
import com.anasjumabay.lokey.ui.theme.LkMotion
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkFont
import java.time.Year

// MARK: Специальные возможности

@Composable
fun AccessibilityScreen() {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val ctx = LocalContext.current
    val haptics = LocalHaptics.current
    val textSize by store.textSize.collectAsState()
    val reduceApp by store.reduceMotionInApp.collectAsState()
    val hapticsOn by store.hapticsEnabled.collectAsState()
    val sysReduce = remember(ctx) { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }

    SettingsPage("Специальные возможности") {
        SettingsHeader("Размер текста")
        val d = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, minOf(d.fontScale, 1f))) {
        Row(Modifier.padding(horizontal = 16.dp).padding(top = 4.dp).fillMaxWidth().clip(CircleShape).background(c.card).padding(4.dp)) {
            AppTextSize.entries.forEach { size ->
                val on = textSize == size
                Box(
                    Modifier.weight(1f).heightIn(min = 40.dp).clip(CircleShape).background(if (on) c.accent else c.card)
                        .clickable(remember { MutableInteractionSource() }, null) { store.setTextSize(size); haptics.soft() },
                    contentAlignment = Alignment.Center,
                ) { Text(size.title, style = lkFont(12, FontWeight.Bold), color = if (on) c.bg else c.text2, maxLines = 1, textAlign = TextAlign.Center) }
            }
        }
        }
        Column(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.card).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Паспорт", style = lkFont(17, FontWeight.Bold), color = c.text)
            Text("Скан обеих сторон · зашифрован на телефоне", style = lkFont(14, FontWeight.Medium), color = c.muted)
        }
        Footnote("«Как в системе» берёт размер из настроек телефона.")

        SettingsSectionView(SettingsSection("motion", "Движение и отклик", listOf(
            SettingsItem("motion", "Меньше анимаций",
                if (sysReduce) "Уже включено в Android: анимации отключены" else "Экраны появляются без сдвигов и пружин",
                checked = reduceApp, onToggle = { store.setReduceMotion(it) }),
            SettingsItem("haptics", "Вибрация при нажатиях", "Лёгкий отклик кнопок и действий",
                checked = hapticsOn, onToggle = { store.setHapticsEnabled(it) }),
        )))
        SettingsSectionView(SettingsSection("system", "В настройках Android", listOf(
            SettingsItem("system", "Настройки loKEY в Android", "Уведомления, камера, биометрия", action = {
                ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }),
        )))
        Footnote("loKEY поддерживает TalkBack, крупный шрифт и высокий контраст из системных настроек.")
    }
}

@Composable
private fun Footnote(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(horizontal = 32.dp).padding(top = 8.dp, bottom = 4.dp), style = lkFont(13, FontWeight.Normal), color = LocalLk.current.muted)
}

// MARK: Помощь

private class QA(val id: String, val q: String, val a: String)

private val helpTopics = listOf(
    "Кейсы и ключи" to listOf(
        QA("open", "Как открыть кейс?", "Нажмите на закрытый кейс и подтвердите биометрией. Если биометрия недоступна, введите ключ кейса или 12 слов восстановления."),
        QA("lost", "Я потерял ключ. Что делать?", "Восстановите доступ по 12 словам, которые вы сохранили при создании кейса. Без ключа и без 12 слов открыть кейс нельзя: даже мы не видим содержимое."),
        QA("archive", "Чем архив отличается от корзины?", "Архив только скрывает кейс с главной, файлы остаются на месте. Файлы из корзины удаляются навсегда через 30 дней или сразу, когда вы её очищаете."),
    ),
    "Безопасность" to listOf(
        QA("server", "Что видит сервер?", "Только зашифрованные данные, их размер и время изменения. Файлы шифруются на телефоне, у каждого кейса свой ключ."),
        QA("duress", "Что такое режим «под принуждением»?", "Отдельный PIN открывает ложное хранилище. Снаружи ничего не меняется, и настоящие кейсы не видны. Настраивается в разделе «Защита»."),
        QA("shake", "Как быстро закрыть все кейсы?", "Потрясите телефон или нажмите «Закрыть все» на главной. Включается в «Настройки → Защита»."),
    ),
    "Чат" to listOf(
        QA("e2e", "Кто может прочитать мои сообщения?", "Только вы и собеседник: сообщения шифруются на телефоне. Сверьте код безопасности в меню чата, чтобы убедиться, что общаетесь с нужным человеком."),
        QA("block", "Как заблокировать контакт?", "Откройте чат, нажмите «⋯» и выберите «Заблокировать». Список заблокированных — в «Настройки → Заблокированные»."),
    ),
    "Копии и устройства" to listOf(
        QA("backup", "Как перенести данные на новый телефон?", "Создайте зашифрованную резервную копию в «Настройки → Резервная копия», затем восстановите её на новом телефоне с тем же паролем копии."),
        QA("device", "Я вижу чужое устройство в сеансах", "Завершите этот сеанс в «Центр аккаунта → Устройства и сеансы», затем смените пароль и включите двухфакторный вход."),
    ),
)

@Composable
fun HelpScreen() {
    val c = LocalLk.current
    val router = LocalRouter.current
    var query by rememberSaveable { mutableStateOf("") }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val q = query.trim()
    val filtered = helpTopics.map { (t, list) -> t to list.filter { q.isEmpty() || it.q.contains(q, true) || it.a.contains(q, true) } }.filter { it.second.isNotEmpty() }

    SettingsPage("Помощь") {
        SearchField(query, { query = it }, Modifier.padding(horizontal = 16.dp).padding(top = 4.dp), placeholder = "Поиск по вопросам")
        if (filtered.isEmpty()) SettingsEmptyState(Icons.Rounded.HelpOutline, "Ничего не нашли", "Попробуйте другое слово: «ключ», «чат», «копия».")
        filtered.forEachIndexed { i, (title, list) ->
            Column(Modifier.lkAppear(i)) {
                SettingsHeader(title)
                SettingsCard {
                    list.forEachIndexed { j, qa ->
                        if (j > 0) SettingsDivider(16.dp)
                        val expanded = open == qa.id
                        val rot by animateFloatAsState(if (expanded) 180f else 0f, LkMotion.snappy(), label = "chev")
                        Row(
                            Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, null) { open = if (expanded) null else qa.id }
                                .heightIn(min = 52.dp).padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(qa.q, Modifier.weight(1f).padding(vertical = 12.dp), style = lkFont(16, FontWeight.Medium), color = c.text)
                            Icon(Icons.Rounded.ExpandMore, null, Modifier.size(20.dp).rotate(rot), tint = c.muted)
                        }
                        AnimatedVisibility(expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                            Text(qa.a, Modifier.padding(horizontal = 16.dp).padding(bottom = 14.dp), style = lkFont(14, FontWeight.Normal), color = c.text2)
                        }
                    }
                }
            }
        }
        SettingsSectionView(SettingsSection("more", "Ещё", listOf(
            SettingsItem("privacy", "Центр конфиденциальности", action = { router.push(Route.PrivacyCenter) }),
            SettingsItem("journal", "Журнал событий", "Проверьте, кто и когда открывал кейсы", action = { router.popToRoot(); router.selectTab(AppTab.Journal) }),
        )))
    }
}

// MARK: Центр конфиденциальности

@Composable
fun PrivacyCenterScreen() {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val router = LocalRouter.current
    val reduce = LocalReduceMotion.current
    val hideNames by store.hideNamesInWidgets.collectAsState()
    val shield = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduce) { kotlinx.coroutines.delay(150); shield.animateTo(1f, spring(0.6f, Spring.StiffnessLow)) } }

    SettingsPage("Центр конфиденциальности") {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp).lkAppear(0), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(96.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
                Box(Modifier.graphicsLayer { val s = 0.7f + 0.3f * shield.value; scaleX = s; scaleY = s; alpha = shield.value.coerceIn(0f, 1f) }) {
                    Icon(Icons.Rounded.Security, null, Modifier.size(48.dp), tint = c.accent)
                }
            }
            Text("Ваши данные — только ваши", style = lkFont(22, FontWeight.ExtraBold), color = c.text, textAlign = TextAlign.Center)
            Text("Как loKEY защищает файлы, ключи и переписку", style = lkFont(14, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center)
        }
        Column(Modifier.padding(horizontal = 16.dp).padding(top = 8.dp).lkAppear(1), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Fact(Icons.Rounded.Lock, SettingsTileStyle.Teal, "Шифрование на телефоне", "Файлы шифруются AES-256-GCM ещё до отправки. У каждого кейса свой ключ.")
            Fact(Icons.Rounded.VisibilityOff, SettingsTileStyle.Purple, "Сервер не видит содержимое", "На сервере только шифртекст, размер и время изменения. Названия файлов и заметки тоже зашифрованы.")
            Fact(Icons.Rounded.Forum, SettingsTileStyle.Green, "Сквозное шифрование чата", "Сообщения шифруются для собеседника. Сверьте код безопасности, чтобы исключить подмену.")
            Fact(Icons.Rounded.Key, SettingsTileStyle.Orange, "Ключи только у вас", "Ключи хранятся в защищённом хранилище телефона (Android Keystore). Вернуть доступ можно только по ключу кейса или 12 словам.")
        }
        Box(Modifier.lkAppear(2)) {
            SettingsSectionView(SettingsSection("controls", "Ваши инструменты", listOf(
                SettingsItem("sessions", "Устройства и сеансы", action = { router.push(Route.Sessions) }),
                SettingsItem("journal", "Журнал событий", action = { router.popToRoot(); router.selectTab(AppTab.Journal) }),
                SettingsItem("widgets", "Скрывать названия в виджетах", checked = hideNames, onToggle = { store.setHideNamesInWidgets(it) }),
                SettingsItem("blocked", "Заблокированные", action = { router.push(Route.Blocked) }),
            )))
        }
        Footnote("Подробнее о защите — в «Помощь → Безопасность».")
    }
}

@Composable
private fun Fact(icon: ImageVector, style: SettingsTileStyle, title: String, text: String) {
    val c = LocalLk.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.card).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        SettingsTile(icon, style, 38.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = lkFont(15, FontWeight.Bold), color = c.text)
            Text(text, style = lkFont(13, FontWeight.Medium), color = c.muted)
        }
    }
}

// MARK: О приложении

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen() {
    val c = LocalLk.current
    val reduce = LocalReduceMotion.current
    var showLicenses by remember { mutableStateOf(false) }
    val logo = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduce) logo.animateTo(1f, spring(0.7f, Spring.StiffnessLow)) }

    SettingsPage("О приложении") {
        Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.graphicsLayer { val s = 0.85f + 0.15f * logo.value; scaleX = s; scaleY = s; alpha = logo.value.coerceIn(0f, 1f) }) {
                BrandMark(height = 46.dp)
            }
            Text("loKEY", style = lkFont(26, FontWeight.ExtraBold), color = c.text)
            Text("Зашифрованное хранилище документов и защищённый чат", style = lkFont(14, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center)
        }
        SettingsHeader("Приложение")
        SettingsCard {
            Info("Версия", BuildConfig.VERSION_NAME); SettingsDivider(16.dp)
            Info("Сборка", BuildConfig.VERSION_CODE.toString()); SettingsDivider(16.dp)
            Info("Шифрование файлов", "AES-256-GCM"); SettingsDivider(16.dp)
            Info("Шифрование чата", "X25519 + AES-GCM")
        }
        SettingsSectionView(SettingsSection("legal", "Правовая информация", listOf(
            SettingsItem("licenses", "Лицензии открытого ПО", action = { showLicenses = true }),
        )))
        Text("© ${Year.now().value} loKEY", Modifier.fillMaxWidth().padding(top = 24.dp), style = lkFont(12, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center)
    }

    if (showLicenses) {
        ModalBottomSheet(onDismissRequest = { showLicenses = false }, containerColor = c.card, contentColor = c.text) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Лицензии открытого ПО", style = lkFont(22, FontWeight.ExtraBold), color = c.text)
                listOf(
                    "Manrope" to "SIL Open Font License 1.1",
                    "Jetpack Compose, AndroidX" to "Apache License 2.0",
                    "Kotlin, kotlinx" to "Apache License 2.0",
                    "OkHttp" to "Apache License 2.0",
                    "Bouncy Castle" to "MIT License",
                    "ZXing" to "Apache License 2.0",
                ).forEach { (n, l) ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(n, style = lkFont(16, FontWeight.Bold), color = c.text)
                        Text(l, style = lkFont(14, FontWeight.Medium), color = c.muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun Info(title: String, value: String) {
    val c = LocalLk.current
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = lkFont(16, FontWeight.Medium), color = c.text)
        SelectionContainer { Text(value, style = lkFont(15, FontWeight.Medium), color = c.muted) }
    }
}
