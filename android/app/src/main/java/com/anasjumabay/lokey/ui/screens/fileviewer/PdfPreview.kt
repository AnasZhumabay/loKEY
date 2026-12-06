package com.anasjumabay.lokey.ui.screens.fileviewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.ui.components.lkShimmer
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * PdfRenderer поверх байтов в памяти. PdfRenderer требует seekable-дескриптор; даём его через
 * StorageManager.openProxyFileDescriptor (публичный API 26+): чтения идут прямо из ByteArray, на диск ничего не пишется.
 * Если система отказала — запасной путь: временный файл в cacheDir, удаляется сразу после открытия.
 */
internal class PdfHolder private constructor(
    private val renderer: PdfRenderer,
    private val pfd: ParcelFileDescriptor,
    private val thread: HandlerThread?,
    /** true, если пришлось использовать временный файл. */
    val usedTempFile: Boolean,
) {
    private val mutex = Mutex()
    val pageCount: Int = renderer.pageCount

    suspend fun render(index: Int, widthPx: Int): Bitmap? = mutex.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                renderer.openPage(index).use { page ->
                    val w = widthPx.coerceIn(200, 2000)
                    val h = (w.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(AColor.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }.getOrNull()
        }
    }

    fun close() {
        runCatching { renderer.close() }
        runCatching { pfd.close() }
        thread?.quitSafely()
    }

    companion object {
        fun open(ctx: Context, data: ByteArray): PdfHolder? {
            // 1) in-memory proxy fd
            try {
                val sm = ctx.getSystemService(Context.STORAGE_SERVICE) as StorageManager
                val th = HandlerThread("pdf-proxy").also { it.start() }
                val cb = object : ProxyFileDescriptorCallback() {
                    override fun onGetSize(): Long = data.size.toLong()
                    override fun onRead(offset: Long, size: Int, out: ByteArray): Int {
                        if (offset >= data.size) return 0
                        val n = minOf(size.toLong(), data.size - offset).toInt()
                        System.arraycopy(data, offset.toInt(), out, 0, n)
                        return n
                    }
                    override fun onRelease() {}
                }
                val pfd = sm.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, cb, Handler(th.looper))
                return try {
                    PdfHolder(PdfRenderer(pfd), pfd, th, false)
                } catch (e: Throwable) { runCatching { pfd.close() }; th.quitSafely(); throw e }
            } catch (_: Throwable) { /* fallthrough */ }
            // 2) временный файл, удаляется сразу после открытия
            return try {
                val f = File.createTempFile("pdf", null, ctx.cacheDir)
                try {
                    f.writeBytes(data)
                    val pfd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
                    PdfHolder(PdfRenderer(pfd), pfd, null, true)
                } finally { f.delete() }
            } catch (_: Throwable) { null }
        }
    }
}

@Composable
internal fun PdfPreview(data: ByteArray, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val c = LocalLk.current
    val holder by produceState<PdfHolder?>(null, data) {
        val h = withContext(Dispatchers.IO) { PdfHolder.open(ctx, data) }
        value = h
        awaitDispose { h?.close() }
    }
    val h = holder
    if (h == null) {
        Box(modifier.height(240.dp), contentAlignment = Alignment.Center) {
            Text("Не удалось показать документ", style = lkFont(14, FontWeight.Medium), color = c.muted)
        }
        return
    }
    BoxWithConstraints(modifier.height(460.dp)) {
        val widthPx = with(LocalDensity.current) { maxWidth.roundToPx() }
        LazyColumn(Modifier.fillMaxWidth().height(460.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items((0 until h.pageCount).toList()) { i ->
                val bmp by produceState<Bitmap?>(null, i, widthPx) { value = h.render(i, widthPx) }
                val b = bmp
                if (b == null) {
                    Box(Modifier.fillMaxWidth().height(380.dp).padding(8.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.9f)).lkShimmer())
                } else {
                    Image(b.asImageBitmap(), "Страница ${i + 1}", Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                }
            }
        }
    }
}
