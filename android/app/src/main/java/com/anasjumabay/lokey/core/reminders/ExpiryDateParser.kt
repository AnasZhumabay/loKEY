package com.anasjumabay.lokey.core.reminders

import java.time.DateTimeException
import java.time.LocalDate

/** Чистый разбор дат окончания срока в тексте (имя файла, заметка, OCR). Порт iOS ExpiryDateParser. */
object ExpiryDateParser {
    data class Found(val date: LocalDate, val hasKeyword: Boolean)

    val expiryKeywords = listOf(
        "действителен до", "действительна до", "действителен по", "действительно до", "срок действия", "годен до", "годна до",
        "дата окончания", "окончание срока", "истекает", "valid until", "valid thru", "valid through", "valid to",
        "date of expiry", "expiry", "expires", "expiration", "exp.", "exp date",
    )
    /** Даты рядом с этими словами — не срок (выдача, рождение). */
    val negativeKeywords = listOf("выдан", "дата выдачи", "рожден", "date of issue", "issued", "birth", "дата рождения")

    private const val WINDOW = 45
    private val ymd = Regex("""(?<!\d)(\d{4})-(\d{1,2})-(\d{1,2})(?!\d)""")
    private val dmy = Regex("""(?<![\d.])(\d{1,2})[./\-](\d{1,2})[./\-](\d{4}|\d{2})(?!\d)""")

    /** Дата допустима, если в [сегодня − 1 год; сегодня + 30 лет]. */
    fun isSane(date: LocalDate, now: LocalDate): Boolean = !date.isBefore(now.minusYears(1)) && !date.isAfter(now.plusYears(30))

    private fun makeDate(y: Int, m: Int, d: Int): LocalDate? = try { LocalDate.of(y, m, d) } catch (_: DateTimeException) { null }

    /** Все даты в тексте (без проверки диапазона) с позициями начала. */
    fun allDates(text: String): List<Pair<LocalDate, IntRange>> {
        val out = ArrayList<Pair<LocalDate, IntRange>>()
        for (m in ymd.findAll(text)) {
            val (y, mo, d) = m.destructured
            makeDate(y.toInt(), mo.toInt(), d.toInt())?.let { out += it to m.range }
        }
        val taken = out.map { it.second }
        for (m in dmy.findAll(text)) {
            if (taken.any { it.first <= m.range.last && m.range.first <= it.last }) continue
            val (d, mo, ys) = m.destructured
            var y = ys.toInt()
            if (ys.length == 2) y += 2000
            makeDate(y, mo.toInt(), d.toInt())?.let { out += it to m.range }
        }
        return out.sortedBy { it.second.first }
    }

    private fun lastIndex(words: List<String>, s: String): Int? = words.map { s.lastIndexOf(it) }.filter { it >= 0 }.maxOrNull()

    /** Даты в допустимом диапазоне; hasKeyword — перед датой (≤ 45 символов) стоит слово про срок действия. */
    fun candidates(text: String, now: LocalDate): List<Found> {
        val lower = text.lowercase()
        val res = ArrayList<Found>()
        for ((date, range) in allDates(lower)) {
            if (!isSane(date, now)) continue
            val window = lower.substring(maxOf(0, range.first - WINDOW), range.first)
            val pos = lastIndex(expiryKeywords, window)
            val neg = lastIndex(negativeKeywords, window)
            val ok = pos != null && (neg == null || pos > neg)
            res += Found(date, ok)
        }
        return res
    }

    /** Лучший кандидат: дата со словом про срок (самая поздняя). Без слова — null. */
    fun expiry(text: String, now: LocalDate): LocalDate? = candidates(text, now).filter { it.hasKeyword }.maxOfOrNull { it.date }
}
