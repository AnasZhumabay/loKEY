package com.anasjumabay.lokey.ui.components

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

object LkFormat {
    private val ru = Locale("ru", "RU")

    /** Как ByteCountFormatter(.file, КБ/МБ/ГБ) в русской локали: 1000-базовые единицы. */
    fun bytes(n: Long): String {
        val kb = n / 1000.0
        val (v, unit) = when {
            kb < 1000 -> kb to "КБ"
            kb < 1_000_000 -> kb / 1000 to "МБ"
            else -> kb / 1_000_000 to "ГБ"
        }
        val pattern = if (unit == "КБ" || v >= 100) "0" else "0.#"
        val s = DecimalFormat(pattern, DecimalFormatSymbols(ru)).format(v)
        return "$s $unit"
    }

    /** "m:ss" */
    fun clock(seconds: Int): String = "%d:%02d".format(seconds / 60, seconds % 60)
}
