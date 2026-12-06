package com.anasjumabay.lokey.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.ui.theme.Appearance
import com.anasjumabay.lokey.ui.theme.LoKeyTheme
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title.uppercase(), style = lkFont(11, androidx.compose.ui.text.font.FontWeight.ExtraBold), color = LocalLk.current.muted)
        content()
    }
}

@Composable
fun LkGallery() {
    val c = LocalLk.current
    var sel by remember { mutableStateOf(0) }
    var chip by remember { mutableStateOf(0) }
    var toggle by remember { mutableStateOf(true) }
    var t by remember { mutableStateOf("") }
    var p by remember { mutableStateOf("secret") }
    Box(Modifier.lkScreen()) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
            Section("Brand") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BrandMark(height = 40.dp); BrandWordmark(size = 24f); AnimatedBrandMark(height = 48.dp)
                }
            }
            Section("Top bar") { LkTopBar(title = "Кейс", subtitle = "12 файлов", onBack = {}, trailing = { LkIconButton(Icons.Rounded.Search, "Поиск", {}) }) }
            Section("Buttons") {
                PrimaryButton("Войти", {})
                PrimaryButton("Загрузка", {}, loading = true)
                PrimaryButton("Недоступно", {}, enabled = false)
                SecondaryButton("Отмена", {})
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LkIconButton(Icons.Rounded.Search, "Поиск", {}); LkIconButton(Icons.Rounded.Tune, "Настройки", {})
                    LkLockToggle(toggle, { toggle = it })
                }
            }
            Section("Chips / tags / auto-lock") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Все" to 8, "Открытые" to 3, "Закрытые" to 5).forEachIndexed { i, (n, k) -> LkChip(n, chip == i, { chip = i }, count = k) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    LevelTag("STANDARD", c.muted); LevelTag("SENSITIVE", c.purple); LevelTag("CRITICAL", c.warn)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AutoLockPill(600, 900); AutoLockPill(25, 900); AutoLockPill(7, 900); AutoLockPill(null, 900)
                }
            }
            Section("Fields") {
                LkTextField("Email", t, { t = it }, placeholder = "name@example.com")
                LkPasswordField("Пароль", p, { p = it })
                LkMonoField("Ключ кейса", "ABCD-EFGH", {}, error = "Ключ не подошёл")
            }
            Section("Card / hint / empty") {
                Box(Modifier.fillMaxWidth().lkCard().padding(20.dp)) { Text("Карточка lkCard", style = lkFont(16, androidx.compose.ui.text.font.FontWeight.Bold), color = c.text) }
                LkHintBanner("Зажмите файл, чтобы открыть меню.", Icons.Rounded.Info, {})
                EmptyState(Icons.Rounded.Inbox, "Здесь пока пусто", "Создайте первый кейс.")
            }
            Section("Skeleton") { SkeletonRows(count = 2) }
            Section("Format") { Text("${LkFormat.bytes(512_000)} · ${LkFormat.bytes(12_400_000)} · ${LkFormat.bytes(3_200_000_000)} · ${LkFormat.clock(125)}", color = c.text2, style = lkFont(14)) }
            Section("Tab bar") {
                FloatingTabBar(
                    listOf(
                        LkTab("Кейсы", Icons.Rounded.GridView, bump = LkTabBump.Jump),
                        LkTab("Избранное", Icons.Rounded.StarBorder, Icons.Rounded.Star, LkTabBump.Spin216),
                        LkTab("Журнал", Icons.Rounded.MonitorHeart, bump = LkTabBump.Squash),
                        LkTab("Настройки", Icons.Rounded.Tune, bump = LkTabBump.Spin90),
                    ), sel, { sel = it }, {},
                )
            }
        }
        LkToastHost("Скопировано")
    }
}

@Preview(name = "Dark", widthDp = 390, heightDp = 1900, showBackground = true)
@Composable
fun LkGalleryDark() = LoKeyTheme(Appearance.Dark) { LkGallery() }

@Preview(name = "Light", widthDp = 390, heightDp = 1900, showBackground = true)
@Composable
fun LkGalleryLight() = LoKeyTheme(Appearance.Light) { LkGallery() }
