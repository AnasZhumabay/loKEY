package com.anasjumabay.lokey.core.mock

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream

/** Небольшие настоящие файлы для демо-данных, чтобы предпросмотр работал (аналог iOS DemoContent). */
object DemoContent {
    val tints = intArrayOf(0xFF30B0C7.toInt(), 0xFF5856D6.toInt(), 0xFFFF2D55.toInt(), 0xFFFF9500.toInt(), 0xFF34C759.toInt())

    fun pdf(title: String, subtitle: String = "Демо-документ loKEY"): ByteArray =
        runCatching { renderPdf(title, subtitle) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: minimalPdf()

    fun jpeg(title: String, tint: Int): ByteArray =
        runCatching { renderJpeg(title, tint) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: minimalPdf()

    /** Запасной вариант без android.graphics (JVM unit-тесты): валидный одностраничный пустой PDF. */
    private fun minimalPdf(): ByteArray {
        val objs = listOf(
            "<< /Type /Catalog /Pages 2 0 R >>",
            "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] >>",
        )
        val sb = StringBuilder("%PDF-1.4\n")
        val offs = objs.mapIndexed { i, o -> sb.length.also { sb.append("${i + 1} 0 obj\n$o\nendobj\n") } }
        val xref = sb.length
        sb.append("xref\n0 ${objs.size + 1}\n0000000000 65535 f \n")
        offs.forEach { sb.append(String.format("%010d 00000 n \n", it)) }
        sb.append("trailer\n<< /Size ${objs.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        return sb.toString().toByteArray(Charsets.US_ASCII)
    }

    private fun renderPdf(title: String, subtitle: String): ByteArray {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        val c = page.canvas
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 28f; typeface = Typeface.DEFAULT_BOLD }
        val s = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY; textSize = 15f }
        c.drawText(title, 48f, 72f + 28f, t)
        c.drawText(subtitle, 48f, 160f + 15f, s)
        val line = Paint().apply { color = Color.LTGRAY }
        for (i in 0 until 12) {
            val w = if (i % 3 == 2) 300f else 499f
            c.drawRect(48f, 220f + i * 28f, 48f + w, 228f + i * 28f, line)
        }
        doc.finishPage(page)
        val out = ByteArrayOutputStream()
        doc.writeTo(out)
        doc.close()
        return out.toByteArray()
    }

    private fun renderJpeg(title: String, tint: Int): ByteArray {
        val w = 900; val h = 600
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), (tint and 0x00FFFFFF) or 0xF2000000.toInt(), Color.BLACK, Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 54f; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
        c.drawText(title, w / 2f, 320f, p)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
        bmp.recycle()
        return out.toByteArray()
    }
}
