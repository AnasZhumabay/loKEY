package com.anasjumabay.lokey.ui.theme

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.anasjumabay.lokey.R

@OptIn(ExperimentalTextApi::class)
val ManropeFamily: FontFamily = FontFamily(
    listOf(400, 500, 600, 700, 800).map { w ->
        Font(
            R.font.manrope,
            weight = FontWeight(w),
            variationSettings = FontVariation.Settings(FontVariation.weight(w)),
        )
    }
)

/** Manrope. Тяжёлые заголовки получают отрицательный трекинг, как в iOS. */
fun lkFont(size: Float, weight: FontWeight = FontWeight.Normal, tracking: TextUnit = TextUnit.Unspecified): TextStyle =
    TextStyle(
        fontFamily = ManropeFamily, fontSize = size.sp, fontWeight = weight,
        letterSpacing = if (tracking != TextUnit.Unspecified) tracking
        else if (weight.weight >= 800 && size >= 20f) (-0.02).em else TextUnit.Unspecified,
    )

fun lkFont(size: Int, weight: FontWeight = FontWeight.Normal) = lkFont(size.toFloat(), weight)

/** Моноширинный системный шрифт. */
fun lkMono(size: Float, weight: FontWeight = FontWeight.SemiBold): TextStyle =
    TextStyle(fontFamily = FontFamily.Monospace, fontSize = size.sp, fontWeight = weight)

fun lkMono(size: Int, weight: FontWeight = FontWeight.SemiBold) = lkMono(size.toFloat(), weight)
