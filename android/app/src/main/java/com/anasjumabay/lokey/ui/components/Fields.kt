package com.anasjumabay.lokey.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import com.anasjumabay.lokey.ui.theme.lkMono

/** Поле с подписью 13 bold, контейнер 54dp (радиус 16), ошибка — красная рамка и сообщение. */
@Composable
fun LkField(
    title: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    content: @Composable () -> Unit,
) {
    val c = LocalLk.current
    val shape = RoundedCornerShape(16.dp)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = lkFont(13, FontWeight.Bold), color = c.text2)
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .clip(shape)
                .background(if (error == null) c.card else c.danger.copy(alpha = 0.06f))
                .border(if (error == null) 1.dp else 1.5.dp, if (error == null) c.ink.copy(alpha = 0.1f) else c.danger, shape)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart,
        ) { content() }
        if (error != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(16.dp), tint = c.danger)
                Text(error, style = lkFont(13, FontWeight.SemiBold), color = c.danger)
            }
        }
    }
}

/** Текстовое поле внутри [LkField]. mono = моноширинный шрифт (ключи, коды). */
@Composable
fun LkTextField(
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    error: String? = null,
    mono: Boolean = false,
    monoSize: Float = 16f,
    singleLine: Boolean = true,
    password: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = LocalLk.current
    var shown by remember { mutableStateOf(false) }
    val style: TextStyle = (if (mono) lkMono(monoSize, FontWeight.Medium) else lkFont(16, FontWeight.Medium)).copy(color = c.text)
    LkField(title, modifier, error) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
                BasicTextField(
                    value = value, onValueChange = onValueChange,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = style, singleLine = singleLine,
                    cursorBrush = SolidColor(c.accent),
                    keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
                    visualTransformation = if (password && !shown) PasswordVisualTransformation() else visualTransformation,
                    decorationBox = { inner ->
                        if (value.isEmpty() && placeholder.isNotEmpty()) {
                            Text(placeholder, style = style.copy(color = c.muted))
                        }
                        inner()
                    },
                )
            }
            if (password) {
                Box(
                    Modifier.size(40.dp).clickable(remember { MutableInteractionSource() }, null) { shown = !shown },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (shown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        if (shown) "Скрыть пароль" else "Показать пароль", Modifier.size(20.dp), tint = c.muted)
                }
            }
            trailing?.invoke()
        }
    }
}

@Composable
fun LkPasswordField(
    title: String, value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    placeholder: String = "", error: String? = null, mono: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default, keyboardActions: KeyboardActions = KeyboardActions.Default,
) = LkTextField(title, value, onValueChange, modifier, placeholder, error, mono, password = true,
    keyboardOptions = keyboardOptions, keyboardActions = keyboardActions)

@Composable
fun LkMonoField(
    title: String, value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    placeholder: String = "", error: String? = null, size: Float = 16f,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default, keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) = LkTextField(title, value, onValueChange, modifier, placeholder, error, mono = true, monoSize = size,
    keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, visualTransformation = visualTransformation)
