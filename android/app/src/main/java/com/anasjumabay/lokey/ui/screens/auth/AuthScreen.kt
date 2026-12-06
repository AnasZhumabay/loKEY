package com.anasjumabay.lokey.ui.screens.auth

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.domain.LoginOutcome
import com.anasjumabay.lokey.domain.VaultError
import com.anasjumabay.lokey.ui.components.BrandMark
import com.anasjumabay.lokey.ui.components.BrandWordmark
import com.anasjumabay.lokey.ui.components.LkMonoField
import com.anasjumabay.lokey.ui.components.LkPasswordField
import com.anasjumabay.lokey.ui.components.LkTextField
import com.anasjumabay.lokey.ui.components.PrimaryButton
import com.anasjumabay.lokey.ui.components.SecondaryButton
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalDemoLogin
import com.anasjumabay.lokey.ui.nav.LocalRepository
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class Mode { Login, Register }
private enum class F { Identifier, Email, Username, Password, Code }

private val emailKb = KeyboardOptions(keyboardType = KeyboardType.Email, capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Next)

/** Вход / регистрация / MFA (iOS AuthView). */
@Composable
fun AuthScreen() {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val demo = LocalDemoLogin.current

    var mode by remember { mutableStateOf(Mode.Login) }
    var identifier by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var errors by remember { mutableStateOf<Map<F, String>>(emptyMap()) }
    var formError by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var mfaChallenge by remember { mutableStateOf<String?>(null) }
    var code by remember { mutableStateOf("") }
    var showReset by remember { mutableStateOf(false) }

    fun validate(): Boolean {
        val e = mutableMapOf<F, String>()
        if (mfaChallenge != null) {
            if (code.length != 6) e[F.Code] = "Введите 6 цифр"
        } else if (mode == Mode.Login) {
            if (identifier.trim().isEmpty()) e[F.Identifier] = "Введите email или имя"
            if (password.isEmpty()) e[F.Password] = "Введите пароль"
        } else {
            val m = email.trim()
            if (!(m.contains("@") && m.contains(".") && m.length >= 5)) e[F.Email] = "Проверьте адрес почты"
            if (username.trim().length < 3) e[F.Username] = "Минимум 3 символа"
            if (password.length < 8) e[F.Password] = "Минимум 8 символов"
        }
        errors = e
        if (e.isNotEmpty()) haptics.warning()
        return e.isEmpty()
    }

    fun submit() {
        if (loading) return
        formError = null
        if (!validate()) return
        loading = true
        focus.clearFocus()
        scope.launch {
            try {
                val ch = mfaChallenge
                if (ch != null) {
                    store.verifyMFA(ch, code)
                } else if (mode == Mode.Login) {
                    val outcome = store.login(identifier.trim(), password)
                    if (outcome is LoginOutcome.MfaRequired) { mfaChallenge = outcome.challengeId; code = "" }
                } else {
                    store.register(email.trim(), username.trim(), password)
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val msg = (ex as? VaultError)?.message ?: "Что-то пошло не так"
                haptics.error()
                if (mfaChallenge != null) { errors = mapOf(F.Code to msg); code = "" } else formError = msg
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(demo) {
        // демо-вход выполняет ServiceLocator.bootstrapApp(); здесь только подставляем логин для наглядности
        if (demo) { identifier = "anna" }
    }

    Column(
        Modifier.lkScreen().statusBarsPadding().imePadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 24.dp),
    ) {
        // Шапка
        Row(Modifier.height(44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BrandMark(height = 40.dp)
            BrandWordmark(size = 24f)
        }

        // Заголовок
        val mfa = mfaChallenge != null
        Column(Modifier.padding(top = 36.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                if (mfa) "Код подтверждения" else if (mode == Mode.Login) "С возвращением" else "Создайте аккаунт",
                style = lkFont(34, FontWeight.ExtraBold), color = c.text, maxLines = 2,
            )
            Text(
                if (mfa) "Введите 6 цифр из приложения-аутентификатора."
                else if (mode == Mode.Login) "Войдите, чтобы открыть свои кейсы."
                else "Аккаунт хранит список кейсов. Файлы шифруются ключами кейсов.",
                style = lkFont(16, FontWeight.Medium), color = c.sub,
            )
        }

        if (!mfa) {
            Row(
                Modifier.padding(top = 24.dp).fillMaxWidth().clip(CircleShape).background(c.card)
                    .border(1.dp, c.border, CircleShape).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Seg("Вход", mode == Mode.Login, Modifier.weight(1f)) { if (mode != Mode.Login) { mode = Mode.Login; errors = emptyMap(); formError = null } }
                Seg("Создать аккаунт", mode == Mode.Register, Modifier.weight(1f)) { if (mode != Mode.Register) { mode = Mode.Register; errors = emptyMap(); formError = null } }
            }
        }

        Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            if (!mfa) {
                if (mode == Mode.Login) {
                    LkTextField("Email или имя пользователя", identifier, { identifier = it; errors = errors - F.Identifier },
                        placeholder = "name@example.com", error = errors[F.Identifier], keyboardOptions = emailKb,
                        keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }))
                } else {
                    LkTextField("Email", email, { email = it; errors = errors - F.Email },
                        placeholder = "name@example.com", error = errors[F.Email], keyboardOptions = emailKb,
                        keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }))
                    LkTextField("Имя пользователя", username, { username = it; errors = errors - F.Username },
                        placeholder = "username", error = errors[F.Username],
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }))
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LkPasswordField("Пароль", password, { password = it; errors = errors - F.Password },
                        Modifier.fillMaxWidth(),
                        placeholder = if (mode == Mode.Login) "Ваш пароль" else "Минимум 8 символов",
                        error = errors[F.Password],
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false,
                            imeAction = if (mode == Mode.Login) ImeAction.Go else ImeAction.Done),
                        keyboardActions = KeyboardActions(onGo = { submit() }, onDone = { submit() }))
                    if (mode == Mode.Login) {
                        Box(
                            Modifier.heightIn(min = 44.dp)
                                .clickable(remember { MutableInteractionSource() }, null) { showReset = true },
                            contentAlignment = Alignment.Center,
                        ) { Text("Забыли пароль?", style = lkFont(13, FontWeight.SemiBold), color = c.accent) }
                    }
                }
            } else {
                LkMonoField("6-значный код", code, {
                    val d = it.filter(Char::isDigit).take(6)
                    code = d
                    errors = errors - F.Code
                    if (d.length == 6 && !loading) submit()
                }, placeholder = "000000", error = errors[F.Code], size = 22f,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
            }
        }

        // Действия
        Column(Modifier.padding(top = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            formError?.let {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Warning, null, Modifier.size(16.dp), tint = c.danger)
                    Text(it, style = lkFont(13, FontWeight.SemiBold), color = c.danger)
                }
            }
            PrimaryButton(
                if (mfa) "Подтвердить" else if (mode == Mode.Login) "Войти" else "Создать аккаунт",
                onClick = { submit() }, loading = loading,
            )
            if (mfa) {
                SecondaryButton("Назад", onClick = { mfaChallenge = null; code = ""; errors = emptyMap(); formError = null })
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.VerifiedUser, null, Modifier.size(16.dp), tint = c.accent)
            Text("Сквозное шифрование · AES-256-GCM", style = lkFont(12, FontWeight.SemiBold), color = c.muted)
        }
    }

    if (showReset) {
        ResetPasswordSheet(prefill = if (identifier.contains("@")) identifier else email, onDismiss = { showReset = false })
    }
}

@Composable
private fun Seg(title: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalLk.current
    val bg by animateColorAsState(if (on) c.text else androidx.compose.ui.graphics.Color.Transparent, tween(200), label = "seg")
    Box(
        modifier.heightIn(min = 40.dp).clip(CircleShape).background(bg)
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(title, style = lkFont(14, if (on) FontWeight.Bold else FontWeight.SemiBold), color = if (on) c.bg else c.text2)
    }
}

// region Сброс пароля
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ResetPasswordSheet(prefill: String, onDismiss: () -> Unit) {
    val c = LocalLk.current
    val repo = LocalRepository.current
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf(prefill) }
    var code by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }

    fun send() {
        val e = email.trim()
        if (!(e.contains("@") && e.contains("."))) { error = "Проверьте адрес почты"; return }
        error = null; loading = true
        scope.launch {
            try { repo.requestPasswordReset(e); email = e; sent = true }
            catch (ex: CancellationException) { throw ex }
            catch (ex: Exception) { error = (ex as? VaultError)?.message ?: "Не удалось отправить письмо" }
            finally { loading = false }
        }
    }
    fun confirm() {
        if (code.length != 6) { error = "Введите код из 6 цифр"; return }
        if (newPassword.length < 8) { error = "Пароль не короче 8 символов"; return }
        error = null; loading = true
        scope.launch {
            try { repo.confirmPasswordReset(email, code, newPassword); done = true }
            catch (ex: CancellationException) { throw ex }
            catch (ex: Exception) { error = (ex as? VaultError)?.message ?: "Не удалось сменить пароль" }
            finally { loading = false }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
        containerColor = c.bg,
        contentColor = c.text,
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(if (done) "Пароль изменён" else if (sent) "Введите код" else "Сброс пароля", style = lkFont(26, FontWeight.ExtraBold), color = c.text)
            Text(
                if (done) "Войдите с новым паролем. Остальные устройства вышли из аккаунта."
                else if (sent) "Если такой аккаунт есть, мы отправили на $email код из 6 цифр. Введите его и новый пароль."
                else "Укажите email аккаунта — отправим код для сброса пароля. Ключи кейсов это не затрагивает.",
                style = lkFont(15, FontWeight.Medium), color = c.sub,
            )
            if (!sent && !done) {
                LkTextField("Email", email, { email = it }, placeholder = "name@example.com", error = error,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }))
            }
            if (sent && !done) {
                LkTextField("Код из письма", code, { code = it.filter(Char::isDigit).take(6) }, placeholder = "000000",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                LkPasswordField("Новый пароль", newPassword, { newPassword = it }, placeholder = "не короче 8 символов", error = error,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { confirm() }))
            }
            PrimaryButton(
                if (done) "Готово" else if (sent) "Сменить пароль" else "Отправить код",
                onClick = { if (done) onDismiss() else if (sent) confirm() else send() }, loading = loading,
            )
        }
    }
}
// endregion
