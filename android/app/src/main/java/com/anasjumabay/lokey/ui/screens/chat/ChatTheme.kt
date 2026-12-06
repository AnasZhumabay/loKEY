package com.anasjumabay.lokey.ui.screens.chat

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SentimentSatisfied
import androidx.compose.material.icons.rounded.Tag
import com.anasjumabay.lokey.ui.theme.LkColors
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkFont

/** Разрешённая под светлую/тёмную тему палитра темы чата (iOS ChatTheme). */
@Immutable
class ChatPalette(
    val id: String,
    val name: String,
    val mine: List<Color>,
    val wallpaper: List<Color>,
    val accent: Color,
    val onMine: Color,
) {
    val mineBrush: Brush get() = Brush.linearGradient(mine)
    val wallpaperBrush: Brush get() = Brush.verticalGradient(wallpaper)
}

private class ThemeSpec(
    val id: String, val name: String,
    val mine: (LkColors) -> List<Color>,
    val wallLight: Long?, val wallDark: Long?,
    val accent: (LkColors) -> Color,
    val onMine: (LkColors) -> Color,
)

private fun lc(light: Long, dark: Long, isDark: Boolean) = Color(if (isDark) dark or 0xFF000000 else light or 0xFF000000)
private fun hx(v: Long) = Color(v or 0xFF000000)

private val specs = listOf(
    ThemeSpec("teal", "Бирюза", { listOf(it.accent, it.accentDim) }, 0xDDF1EF, 0x0E2A2A, { it.accent }, { it.bg }),
    ThemeSpec("violet", "Фиалка", { listOf(hx(0x9B8CFF), hx(0x5B4BD6)) }, 0xE8E4FB, 0x1D1740,
        { lc(0x5B4BD6, 0x9B8CFF, it.isDark) }, { Color.White }),
    ThemeSpec("sunset", "Закат", { listOf(hx(0xFF9A5A), hx(0xF0577A)) }, 0xFBE4E0, 0x2E1522,
        { lc(0xB8461C, 0xFF8A5A, it.isDark) }, { Color.White }),
    ThemeSpec("ocean", "Океан", { listOf(hx(0x4DA3FF), hx(0x2F5BFF)) }, 0xE0E9FB, 0x0F1F3A,
        { lc(0x2A55E0, 0x4DA3FF, it.isDark) }, { Color.White }),
    ThemeSpec("mint", "Мята", { listOf(hx(0x6FE8B0), hx(0x2BB38A)) }, 0xDDF3E8, 0x0E2A22,
        { lc(0x157A52, 0x6FE8B0, it.isDark) }, { hx(0x0E1115) }),
    ThemeSpec("rose", "Роза", { listOf(hx(0xFF7EB6), hx(0xD946A8)) }, 0xFAE2EE, 0x2C1426,
        { lc(0xB52E78, 0xFF7EB6, it.isDark) }, { Color.White }),
    ThemeSpec("night", "Ночь", { listOf(lc(0x6B7480, 0xA9B0B8, it.isDark), lc(0x4A525D, 0x636B76, it.isDark)) }, 0xE7E9EC, 0x171B22,
        { lc(0x4A525D, 0xA9B0B8, it.isDark) }, { it.bg }),
)

private fun resolve(s: ThemeSpec, c: LkColors) = ChatPalette(
    id = s.id, name = s.name, mine = s.mine(c),
    wallpaper = listOf(c.bg, lc(s.wallLight!!, s.wallDark!!, c.isDark)),
    accent = s.accent(c), onMine = s.onMine(c),
)

@Composable
fun chatPalette(id: String?): ChatPalette {
    val c = LocalLk.current
    return resolve(specs.firstOrNull { it.id == id } ?: specs[0], c)
}

@Composable
fun allChatPalettes(): List<ChatPalette> {
    val c = LocalLk.current
    return specs.map { resolve(it, c) }
}

/** Стикеры (крупные анимированные эмодзи на цветной подложке). */
@Immutable
class ChatSticker(val id: String, val emoji: String, val caption: String, val colors: List<Color>) {
    companion object {
        val all = listOf(
            ChatSticker("heart", "❤️", "Люблю", listOf(hx(0xFF5E7E), hx(0xFF9A9A))),
            ChatSticker("lock", "🔐", "Закрыто", listOf(hx(0x3EC6BE), hx(0x2A8F8A))),
            ChatSticker("key", "🗝️", "Мой ключ", listOf(hx(0xFFC857), hx(0xF08A3C))),
            ChatSticker("shield", "🛡️", "Под защитой", listOf(hx(0x6C8CFF), hx(0x3F5BD6))),
            ChatSticker("shh", "🤫", "Тсс", listOf(hx(0xA78BFA), hx(0x7C5CE0))),
            ChatSticker("eyes", "👀", "Смотрю", listOf(hx(0x56D6A0), hx(0x2BA67A))),
            ChatSticker("fire", "🔥", "Огонь", listOf(hx(0xFF8A3C), hx(0xE5484D))),
            ChatSticker("rocket", "🚀", "Поехали", listOf(hx(0x5AA9FF), hx(0x7C5CE0))),
            ChatSticker("party", "🎉", "Ура", listOf(hx(0xFF7EB6), hx(0xFFC857))),
            ChatSticker("laugh", "😂", "Ха-ха", listOf(hx(0xFFC857), hx(0xFF9A5A))),
            ChatSticker("cool", "😎", "Круто", listOf(hx(0x4DA3FF), hx(0x3EC6BE))),
            ChatSticker("ok", "👌", "Окей", listOf(hx(0x6FE8B0), hx(0x3EC6BE))),
        )
        fun by(id: String?): ChatSticker? = all.firstOrNull { it.id == id }
    }
}

@Composable
fun StickerView(sticker: ChatSticker, size: Dp = 120.dp, animated: Boolean = true, modifier: Modifier = Modifier) {
    val reduce = LocalReduceMotion.current
    val on = if (animated && !reduce) {
        val t = rememberInfiniteTransition(label = "sticker")
        val v by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "v")
        v
    } else 0.5f
    val shape = RoundedCornerShape(size * 0.28f)
    Column(
        modifier
            .size(size)
            .shadow(8.dp, shape, ambientColor = sticker.colors[0].copy(alpha = 0.4f), spotColor = sticker.colors[0].copy(alpha = 0.4f))
            .background(Brush.linearGradient(sticker.colors), shape)
            .border(1.dp, Color.White.copy(alpha = 0.25f), shape),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Text(
            sticker.emoji, fontSize = (size.value * 0.52f).sp,
            modifier = Modifier.rotate(-6f + 12f * on).scale(1f + 0.08f * on),
        )
        Text(sticker.caption, style = lkFont(size.value * 0.11f, FontWeight.ExtraBold), color = Color.White)
    }
}

object EmojiSet {
    val quick = listOf("❤️", "😂", "😮", "😢", "👍", "🔥")

    class Category(val title: String, val icon: ImageVector, val items: List<String>)

    val categories = listOf(
        Category("Частые", Icons.Rounded.Schedule, listOf("😀","😂","🥹","😍","😘","😎","🤔","😅","😭","🥳","🙏","👍","👏","🔥","❤️","✨","💯","🎉","👀","🤝")),
        Category("Лица", Icons.Rounded.SentimentSatisfied, listOf("😀","😃","😄","😁","😆","😅","🤣","😂","🙂","🙃","😉","😊","😇","🥰","😍","🤩","😘","😋","😛","😜","🤪","🤗","🤭","🤫","🤔","🤐","😐","😶","🙄","😏","😴","🥱","😌","😪","🤤","😷","🤒","🤕","🤢","🥵","🥶","🥴","😵","🤯","🤠","🥳","😎","🤓","🧐","😕","😟","🙁","😮","😲","🥺","😢","😭","😱","😖","😞","😤","😡","🤬","😈","💀")),
        Category("Жесты", Icons.Rounded.PanTool, listOf("👍","👎","👌","🤌","✌️","🤞","🤟","🤘","🤙","👈","👉","👆","👇","☝️","✋","🤚","🖐️","🖖","👋","🤝","🙏","👏","🙌","🫶","💪","🫡","🤲","✍️","🫰","🤏")),
        Category("Сердца", Icons.Rounded.Favorite, listOf("❤️","🧡","💛","💚","💙","💜","🖤","🤍","🤎","💔","❣️","💕","💞","💓","💗","💖","💘","💝","💟","♥️","😻","💑","💌","🫶","🥰","😍","😘")),
        Category("Предметы", Icons.Rounded.Key, listOf("🔐","🔒","🔓","🗝️","🔑","🛡️","📱","💻","⌨️","🖥️","📷","🎧","📎","📁","📄","💳","🪪","🧾","🔔","💡","⏰","⌛","🔋","📡","🧲","🛠️","🧩","🎁","📦","🚀")),
        Category("Символы", Icons.Rounded.Tag, listOf("✅","❌","⚠️","❓","❗","💤","💬","💭","🔔","➕","➖","✔️","♻️","⭐","🌟","⚡","💥","🎯","🏆","🔝","🆗","🆒","🔴","🟢","🔵","🟣","🟠","⚪","⚫","🔶")),
    )

    /** Одно-три эмодзи без текста показываем крупно, без пузыря. */
    fun isBigEmoji(s: String): Boolean {
        val t = s.trim()
        if (t.isEmpty()) return false
        val it = android.icu.text.BreakIterator.getCharacterInstance()
        it.setText(t)
        var count = 0
        var start = it.first()
        var end = it.next()
        while (end != android.icu.text.BreakIterator.DONE) {
            val g = t.substring(start, end)
            val cp = g.codePointAt(0)
            val multi = g.codePointCount(0, g.length) > 1
            val emoji = android.icu.lang.UCharacter.hasBinaryProperty(cp, android.icu.lang.UProperty.EMOJI_PRESENTATION) ||
                (android.icu.lang.UCharacter.hasBinaryProperty(cp, android.icu.lang.UProperty.EMOJI) && multi)
            if (!emoji) return false
            count++
            if (count > 3) return false
            start = end; end = it.next()
        }
        return count in 1..3
    }
}
