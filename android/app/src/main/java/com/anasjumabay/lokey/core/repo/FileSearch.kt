package com.anasjumabay.lokey.core.repo

import com.anasjumabay.lokey.domain.FileSearchHit
import com.anasjumabay.lokey.domain.VaultCase
import com.anasjumabay.lokey.domain.VaultFile
import java.text.Normalizer

/** Поиск по расшифрованным метаданным ОТКРЫТЫХ кейсов: имя, заметка, OCR. Только на устройстве. */
object FileSearch {
    /** Регистр и диакритика не важны; длина строки сохраняется (индексы совпадают с оригиналом). */
    private fun fold(s: String): String = buildString(s.length) {
        for (c in s) append(Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0].lowercaseChar())
    }

    private fun match(text: String, q: String): Int = fold(text).indexOf(fold(q))

    fun snippet(text: String, query: String, radius: Int = 40): String? {
        val i = match(text, query)
        if (i < 0) return null
        val start = maxOf(0, i - radius)
        val end = minOf(text.length, i + query.length + radius)
        val body = text.substring(start, end).split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        return (if (start > 0) "…" else "") + body + (if (end < text.length) "…" else "")
    }

    fun hits(query: String, sources: List<Pair<VaultCase, List<VaultFile>>>): List<FileSearchHit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        class R(val rank: Int, val hit: FileSearchHit)
        val ranked = ArrayList<R>()
        for ((c, files) in sources) for (f in files) {
            if (f.deletedAt != null) continue
            val inName = match(f.name, q) >= 0
            val inNote = f.note?.let { match(it, q) >= 0 } ?: false
            val inOcr = f.ocr?.let { match(it, q) >= 0 } ?: false
            if (!inName && !inNote && !inOcr) continue
            val text = (if (inNote) f.note else null) ?: (if (inOcr) f.ocr else null)
            val snip = text?.let { snippet(it, q) }
            val rank = if (inName) 0 else if (inNote) 1 else 2
            ranked.add(R(rank, FileSearchHit(f.id, f.id, c.id, c.name, f.name, snip, !inName && !inNote && inOcr, c.isUnlocked)))
        }
        return ranked.sortedWith(compareBy<R>({ it.rank }, { it.hit.caseName }, { it.hit.fileName })).map { it.hit }
    }
}
