package com.anasjumabay.lokey.ui.theme

import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView

enum class Appearance { System, Light, Dark }

@Composable
fun LoKeyTheme(
    appearance: Appearance = Appearance.System,
    reduceMotion: Boolean = false,
    haptics: Boolean = true,
    content: @Composable () -> Unit,
) {
    val dark = when (appearance) {
        Appearance.System -> isSystemInDarkTheme()
        Appearance.Light -> false
        Appearance.Dark -> true
    }
    val c = if (dark) LkDarkColors else LkLightColors
    val ctx = LocalContext.current
    val view = LocalView.current
    val sysReduce = remember(ctx) {
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val h = remember(view) { AndroidHaptics(view, haptics) }
    h.enabled = haptics
    val scheme = if (dark) darkColorScheme(
        primary = c.accent, onPrimary = c.bg, background = c.bg, onBackground = c.text,
        surface = c.card, onSurface = c.text, surfaceVariant = c.card2, onSurfaceVariant = c.text2,
        error = c.danger, outline = c.muted, outlineVariant = c.track,
    ) else lightColorScheme(
        primary = c.accent, onPrimary = c.bg, background = c.bg, onBackground = c.text,
        surface = c.card, onSurface = c.text, surfaceVariant = c.card2, onSurfaceVariant = c.text2,
        error = c.danger, outline = c.muted, outlineVariant = c.track,
    )
    val base = Typography()
    val typo = Typography(
        displayLarge = base.displayLarge.copy(fontFamily = ManropeFamily), displayMedium = base.displayMedium.copy(fontFamily = ManropeFamily),
        displaySmall = base.displaySmall.copy(fontFamily = ManropeFamily), headlineLarge = base.headlineLarge.copy(fontFamily = ManropeFamily),
        headlineMedium = base.headlineMedium.copy(fontFamily = ManropeFamily), headlineSmall = base.headlineSmall.copy(fontFamily = ManropeFamily),
        titleLarge = base.titleLarge.copy(fontFamily = ManropeFamily), titleMedium = base.titleMedium.copy(fontFamily = ManropeFamily),
        titleSmall = base.titleSmall.copy(fontFamily = ManropeFamily), bodyLarge = base.bodyLarge.copy(fontFamily = ManropeFamily),
        bodyMedium = base.bodyMedium.copy(fontFamily = ManropeFamily), bodySmall = base.bodySmall.copy(fontFamily = ManropeFamily),
        labelLarge = base.labelLarge.copy(fontFamily = ManropeFamily), labelMedium = base.labelMedium.copy(fontFamily = ManropeFamily),
        labelSmall = base.labelSmall.copy(fontFamily = ManropeFamily),
    )
    CompositionLocalProvider(
        LocalLk provides c,
        LocalReduceMotion provides (reduceMotion || sysReduce),
        LocalHaptics provides h,
    ) {
        MaterialTheme(colorScheme = scheme, typography = typo, content = content)
    }
}
