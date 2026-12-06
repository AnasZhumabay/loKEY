package com.anasjumabay.lokey.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Токены дизайн-системы (iOS Theme.swift). */
@Immutable
class LkColors(
    val isDark: Boolean,
    val bg: Color, val card: Color, val card2: Color, val raised: Color, val track: Color,
    val accent: Color, val accentDim: Color,
    val text: Color, val text2: Color, val sub: Color, val muted: Color,
    val ink: Color, val grabber: Color,
    val danger: Color, val dangerSolid: Color, val warn: Color, val warnText: Color,
    val purple: Color, val blue: Color,
) {
    val border: Color get() = ink.copy(alpha = 0.08f)
    val borderSoft: Color get() = ink.copy(alpha = 0.06f)

    companion object {
        val CategoryPhotos = Color(0xFF4DA3FF)
        val CategoryVideos = Color(0xFFFF7EB6)
        val CategoryNotes = Color(0xFFFFC857)
    }
}

val LkDarkColors = LkColors(
    isDark = true,
    bg = Color(0xFF0E1115), card = Color(0xFF161A20), card2 = Color(0xFF1C2128), raised = Color(0xFF20252D), track = Color(0xFF2A3038),
    accent = Color(0xFF3EC6BE), accentDim = Color(0xFF2C8F89),
    text = Color(0xFFF2F2EE), text2 = Color(0xFFC9CED4), sub = Color(0xFFA9B0B8), muted = Color(0xFF8B939E),
    ink = Color.White, grabber = Color(0xFF3A414B),
    danger = Color(0xFFFF8A7E), dangerSolid = Color(0xFFC9403A), warn = Color(0xFFF2A65A), warnText = Color(0xFFF6C795),
    purple = Color(0xFFC7B4FF), blue = Color(0xFF86AEFF),
)

val LkLightColors = LkColors(
    isDark = false,
    bg = Color(0xFFF4F5F7), card = Color(0xFFFFFFFF), card2 = Color(0xFFEEF0F3), raised = Color(0xFFE6E9ED), track = Color(0xFFDCE0E5),
    accent = Color(0xFF0A7770), accentDim = Color(0xFF07625D),
    text = Color(0xFF12161B), text2 = Color(0xFF3B4450), sub = Color(0xFF4D5562), muted = Color(0xFF5F6873),
    ink = Color.Black, grabber = Color(0xFFC9CED5),
    danger = Color(0xFFC2362C), dangerSolid = Color(0xFFC9403A), warn = Color(0xFFA65508), warnText = Color(0xFF8A4B0C),
    purple = Color(0xFF6545D2), blue = Color(0xFF2D62D2),
)

val LocalLk = staticCompositionLocalOf { LkDarkColors }

/** Удобный доступ: `Lk.colors.accent`. */
object Lk {
    val colors: LkColors
        @androidx.compose.runtime.Composable
        @androidx.compose.runtime.ReadOnlyComposable
        get() = LocalLk.current
}
