package com.anasjumabay.lokey.ui.screens.privacy

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.VpnKeyOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.core.security.SecurityRules
import com.anasjumabay.lokey.domain.VaultError
import com.anasjumabay.lokey.domain.WipePolicy
import com.anasjumabay.lokey.ui.components.DoubleBottomHero
import com.anasjumabay.lokey.ui.components.LkIconButton
import com.anasjumabay.lokey.ui.components.LkLockToggle
import com.anasjumabay.lokey.ui.components.LkTextField
import com.anasjumabay.lokey.ui.components.PrimaryButton
import com.anasjumabay.lokey.ui.components.SecondaryButton
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRepository
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** «Под принуждением»: PIN-приманка и экстренное стирание ключа кейса (iOS PanicSettingsView). Работает как push-экран. */
@Composable
fun PanicSettingsScreen() {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val repo = LocalRepository.current
    val router = LocalRouter.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    val len = SecurityRules.DURESS_PIN_LENGTH

    var duressOn by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var editingPIN by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var wipe by remember { mutableStateOf(WipePolicy.Off) }
    var askWipeConfirm by remember { mutableStateOf(false) }
    var askDuressOff by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { duressOn = repo.duressEnabled; wipe = repo.wipePolicy }

    fun digits(s: String) = s.filter { it in '0'..'9' }.take(len)

    fun savePIN() {
        if (pin != pin2) { pinError = "PIN не совпадают"; haptics.error(); return }
        saving = true
        scope.launch {
            try {
                repo.setDuressPIN(pin)
                haptics.success()
                pin = ""; pin2 = ""; pinError = null
                duressOn = true; editingPIN = false
                store.showToast("Режим «под принуждением» включён")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                pinError = (e as? VaultError)?.message ?: "Не удалось сохранить PIN"
                haptics.error()
            } finally { saving = false }
        }
    }

    fun disableDuress() {
        scope.launch {
            try {
                repo.setDuressPIN(null)
                duressOn = false; editingPIN = false
                haptics.success()
                store.showToast("Режим «под принуждением» выключен")
            } catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
        }
    }

    fun apply(p: WipePolicy) {
        wipe = p.clamped
        scope.launch { repo.setWipePolicy(p.clamped) }
    }

    Column(Modifier.lkScreen(c.warn, 0.14f).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp)) {
            LkIconButton(Icons.Rounded.ChevronLeft, "Назад", { router.pop() })
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { DoubleBottomHero(Modifier.fillMaxWidth(0.6f)) }

            // Заголовок
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Под принуждением", style = lkFont(30, FontWeight.ExtraBold), color = c.text)
                Text(
                    "Два необязательных режима на случай, когда телефон пытаются открыть силой или подбирают ключ. Оба выключены, пока вы их не включите.",
                    style = lkFont(15, FontWeight.Medium), color = c.text2,
                )
            }

            // PIN-приманка
            Column(Modifier.fillMaxWidth().lkCard(22.dp).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconBadge(Icons.Rounded.Person, c.purple)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("PIN-приманка", style = lkFont(18, FontWeight.ExtraBold), color = c.text)
                        Text(if (duressOn) "Включена" else "Выключена", style = lkFont(13, FontWeight.Bold), color = if (duressOn) c.accent else c.muted)
                    }
                }
                Text(
                    "Задайте отдельный 6-значный PIN. Если ввести его на экране открытия кейса вместо ключа, loKEY покажет отдельный набор безобидных кейсов вместо настоящих. Настоящие ключи и файлы при этом не расшифровываются, а всё, что вы там измените, не сохранится. Режим остаётся включённым и после перезапуска приложения.",
                    style = lkFont(14, FontWeight.Medium), color = c.text2,
                )
                if (editingPIN || !duressOn) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        LkTextField(
                            "PIN «под принуждением» (6 цифр)", pin, { pin = digits(it); pinError = null },
                            placeholder = "••••••", error = pinError, password = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, autoCorrectEnabled = false),
                        )
                        LkTextField(
                            "Повторите PIN", pin2, { pin2 = digits(it); pinError = null },
                            placeholder = "••••••", password = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, autoCorrectEnabled = false),
                        )
                        Text(
                            "PIN хранится в защищённом хранилище телефона только как соль и хэш. Выберите такой, который вы не используете больше нигде.",
                            style = lkFont(12, FontWeight.Medium), color = c.muted,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (duressOn && !editingPIN) {
                        SecondaryButton("Сменить PIN", { editingPIN = true }, Modifier.weight(1f))
                        SecondaryButton("Выключить", { askDuressOff = true }, Modifier.weight(1f))
                    } else {
                        PrimaryButton(
                            if (duressOn) "Сохранить новый PIN" else "Включить", { savePIN() }, Modifier.weight(1f),
                            enabled = pin.length == len && pin2.length == len && !saving, loading = saving,
                        )
                        if (duressOn) SecondaryButton("Отмена", { editingPIN = false; pin = ""; pin2 = ""; pinError = null }, Modifier.weight(1f))
                    }
                }
            }

            // Экстренное стирание
            Column(Modifier.fillMaxWidth().lkCard(22.dp).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconBadge(Icons.Rounded.VpnKeyOff, c.danger)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Экстренное стирание ключа", style = lkFont(18, FontWeight.ExtraBold), color = c.text)
                        Text(
                            if (wipe.enabled) "Включено: ${wipe.clamped.maxAttempts} попыток" else "Выключено",
                            style = lkFont(13, FontWeight.Bold), color = if (wipe.enabled) c.warn else c.muted,
                        )
                    }
                    LkLockToggle(wipe.enabled, { on ->
                        if (on) askWipeConfirm = true else { apply(wipe.copy(enabled = false)); haptics.soft() }
                    })
                }
                Text(
                    "После заданного числа неверных попыток подряд loKEY удаляет с этого телефона ключ кейса и расшифрованные данные из памяти. Без этой настройки кейс просто закрывается на 5 минут.",
                    style = lkFont(14, FontWeight.Medium), color = c.text2,
                )
                if (wipe.enabled) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Неверных попыток до стирания", Modifier.weight(1f), style = lkFont(14, FontWeight.SemiBold), color = c.text)
                        LkIconButton(Icons.Rounded.Remove, "Меньше попыток", {
                            if (wipe.clamped.maxAttempts > WipePolicy.ALLOWED_RANGE.first) apply(wipe.copy(maxAttempts = wipe.clamped.maxAttempts - 1))
                        })
                        Text("${wipe.clamped.maxAttempts}", style = lkFont(20, FontWeight.ExtraBold), color = c.text)
                        LkIconButton(Icons.Rounded.Add, "Больше попыток", {
                            if (wipe.clamped.maxAttempts < WipePolicy.ALLOWED_RANGE.last) apply(wipe.copy(maxAttempts = wipe.clamped.maxAttempts + 1))
                        })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Info, null, Modifier.size(16.dp).padding(top = 2.dp), tint = c.muted)
                    Text(
                        "Копия на сервере и восстановление по 12 словам остаются. Стирается только то, что хранится на этом телефоне. Счётчик попыток не сбрасывается перезапуском приложения.",
                        style = lkFont(13, FontWeight.Medium), color = c.muted,
                    )
                }
            }

            // Честные ограничения
            Column(Modifier.fillMaxWidth().lkCard(22.dp).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Что эти режимы не умеют", style = lkFont(16, FontWeight.ExtraBold), color = c.text)
                LIMITS.forEach { t ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(16.dp).padding(top = 2.dp), tint = c.warn)
                        Text(t, style = lkFont(13, FontWeight.Medium), color = c.text2)
                    }
                }
            }
        }
    }

    if (askWipeConfirm) {
        AlertDialog(
            onDismissRequest = { askWipeConfirm = false }, containerColor = c.card,
            title = { Text("Включить экстренное стирание?", style = lkFont(18, FontWeight.ExtraBold), color = c.text) },
            text = {
                Text(
                    "После ${wipe.clamped.maxAttempts} неверных попыток подряд ключ кейса будет удалён с этого телефона. Копия на сервере и восстановление по 12 словам останутся. Если у вас нет ключа-файла или 12 слов, открыть кейс будет нельзя.",
                    style = lkFont(14, FontWeight.Medium), color = c.text2,
                )
            },
            confirmButton = { TextButton({ askWipeConfirm = false; apply(wipe.copy(enabled = true)); haptics.warning() }) { Text("Включить", color = c.danger, style = lkFont(15, FontWeight.Bold)) } },
            dismissButton = { TextButton({ askWipeConfirm = false }) { Text("Отмена", color = c.accent, style = lkFont(15, FontWeight.Bold)) } },
        )
    }
    if (askDuressOff) {
        AlertDialog(
            onDismissRequest = { askDuressOff = false }, containerColor = c.card,
            title = { Text("Выключить режим «под принуждением»?", style = lkFont(18, FontWeight.ExtraBold), color = c.text) },
            text = { Text("PIN будет удалён с этого телефона.", style = lkFont(14, FontWeight.Medium), color = c.text2) },
            confirmButton = { TextButton({ askDuressOff = false; disableDuress() }) { Text("Выключить", color = c.danger, style = lkFont(15, FontWeight.Bold)) } },
            dismissButton = { TextButton({ askDuressOff = false }) { Text("Отмена", color = c.accent, style = lkFont(15, FontWeight.Bold)) } },
        )
    }
}

@Composable
private fun IconBadge(icon: ImageVector, tint: Color) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(20.dp), tint = tint)
    }
}

private val LIMITS = listOf(
    "Человека, которого заставляют, могут заставить открыть что угодно, в том числе настоящие кейсы. Приманка лишь даёт ещё один вариант.",
    "Приманка защищает от просмотра экрана, а не от криминалистического разбора устройства: специалист с доступом к телефону может увидеть, что в приложении есть режим «под принуждением».",
    "Приманка остаётся включённой после перезапуска. Выйти из неё можно только через «Выйти» и вход с настоящим паролем; настоящие данные при этом не стираются.",
    "PIN вводится на экране открытия кейса, где настоящий список кейсов уже виден. Кто смотрит на экран, может заметить, что список изменился.",
    "Если снять блокировку экрана устройства, Android удалит защищённые секреты кейсов с этого телефона. Кейсы тогда открываются по ключу-файлу или 12 словам: сохраните их заранее.",
    "Если телефон открыт кодом устройства, защита loKEY одна из нескольких линий. Сильный код важнее любой настройки здесь.",
    "Стирание ключа не стирает копию на сервере и не мешает тому, у кого есть ключ-файл или 12 слов. Не включайте его, если эти способы восстановления у вас не сохранены.",
    "Ни один режим не даёт полной гарантии. Мы не обещаем «абсолютную защиту».",
)
