package com.anasjumabay.lokey.ui.screens.chat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.anasjumabay.lokey.domain.ChatRepository
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors

/** Репозиторий чата (ServiceLocator.chatRepository), выдаётся в MainShell. */
val LocalChatRepository = staticCompositionLocalOf<ChatRepository> { error("ChatRepository not provided") }

/** Пресеты исчезающих сообщений (как ChatDisappearPreset.all на iOS). */
internal class DisappearOption(val title: String, val seconds: Double?)

internal val DisappearOptions = listOf(
    DisappearOption("Выкл", null),
    DisappearOption("30 сек", 30.0),
    DisappearOption("5 мин", 300.0),
    DisappearOption("1 час", 3600.0),
    DisappearOption("1 день", 86400.0),
    DisappearOption("1 неделя", 604800.0),
)

internal fun disappearTitle(seconds: Double?): String =
    DisappearOptions.firstOrNull { it.seconds == seconds }?.title
        ?: seconds?.let { s ->
            val t = s.toLong()
            when {
                t < 60 -> "$t сек"
                t < 3600 -> "${t / 60} мин"
                t < 86400 -> "${t / 3600} ч"
                else -> "${t / 86400} дн"
            }
        } ?: "Выкл"

/** «Исчезнет через …» */
internal fun countdownText(seconds: Double): String {
    val t = maxOf(0, Math.ceil(seconds).toInt())
    return when {
        t < 60 -> "$t с"
        t < 3600 -> "${t / 60} мин ${t % 60} с"
        t < 86400 -> "${t / 3600} ч ${t % 3600 / 60} мин"
        else -> "${t / 86400} дн ${t % 86400 / 3600} ч"
    }
}

private val RU = Locale("ru", "RU")
private val zone get() = ZoneId.systemDefault()
private val hhmm = DateTimeFormatter.ofPattern("HH:mm", RU)
private val dayMonthShort = DateTimeFormatter.ofPattern("d MMM", RU)
private val dayMonthLong = DateTimeFormatter.ofPattern("d MMMM", RU)
private val fullStamp = DateTimeFormatter.ofPattern("d MMM yyyy 'г.', HH:mm:ss", RU)
private val shortStamp = DateTimeFormatter.ofPattern("d MMM yyyy 'г.', HH:mm", RU)

internal fun localDate(i: Instant): LocalDate = i.atZone(zone).toLocalDate()
internal fun sameDay(a: Instant, b: Instant) = localDate(a) == localDate(b)
internal fun clockTime(i: Instant): String = hhmm.format(i.atZone(zone))
internal fun fullTime(i: Instant): String = fullStamp.format(i.atZone(zone))
internal fun shortTime(i: Instant): String = shortStamp.format(i.atZone(zone))

/** Время в списке: HH:mm / «вчера» / «5 дек.» */
internal fun listTime(i: Instant): String {
    val today = LocalDate.now(zone)
    val d = localDate(i)
    return when (d) {
        today -> hhmm.format(i.atZone(zone))
        today.minusDays(1) -> "вчера"
        else -> dayMonthShort.format(i.atZone(zone))
    }
}

internal fun dayLabel(i: Instant): String {
    val today = LocalDate.now(zone)
    return when (localDate(i)) {
        today -> "Сегодня"
        today.minusDays(1) -> "Вчера"
        else -> dayMonthLong.format(i.atZone(zone))
    }
}

/** Круглая аватарка с первой буквой на градиенте accent -> purple. */
@Composable
internal fun ChatAvatar(name: String, size: Dp = 44.dp, modifier: Modifier = Modifier) {
    val c = LocalLk.current
    Box(
        modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(c.accent, c.purple))),
        contentAlignment = Alignment.Center,
    ) {
        Text(name.take(1).uppercase(), style = lkFont((size.value * 0.42f), FontWeight.ExtraBold), color = c.bg)
    }
}

// ---------- QR ----------

internal fun qrMatrix(text: String): BitMatrix? = try {
    QRCodeWriter().encode(
        text, BarcodeFormat.QR_CODE, 0, 0,
        mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 0, EncodeHintType.CHARACTER_SET to "UTF-8"),
    )
} catch (_: Exception) { null }

/** QR на белой плитке (как на iOS: белая подложка, отступ внутри). */
@Composable
internal fun QrTile(text: String, size: Dp, padding: Dp, radius: Dp, modifier: Modifier = Modifier) {
    val m = remember(text) { qrMatrix(text) }
    Box(
        modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(radius)).background(Color.White).padding(padding),
        contentAlignment = Alignment.Center,
    ) {
        if (m != null) {
            Canvas(Modifier.size(size)) {
                val n = m.width
                val cell = this.size.width / n
                for (y in 0 until n) for (x in 0 until n) {
                    if (m.get(x, y)) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
                }
            }
        } else Box(Modifier.size(size))
    }
}

/**
 * Камера-сканер QR: CameraX + zxing. Дебаунс 2 с. Тексты отказа/отсутствия камеры — как на iOS (iPhone -> телефона).
 */
@Composable
internal fun QrScanner(onCode: (String) -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val hasCamera = remember { ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var asked by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> granted = ok; asked = true }
    androidx.compose.runtime.LaunchedEffect(hasCamera, granted) {
        if (hasCamera && !granted && !asked) launcher.launch(Manifest.permission.CAMERA)
    }
    val onCodeState = rememberUpdatedState(onCode)

    Box(modifier.background(Color(0xFF141414)), contentAlignment = Alignment.Center) {
        when {
            !hasCamera || failed -> Hint("Камера недоступна на этом устройстве. Вставьте приглашение ниже.")
            !granted -> if (asked) Hint("Нет доступа к камере. Разрешите её в Настройках телефона или вставьте приглашение ниже.") else Unit
            else -> CameraPreview(ctx, onCode = { onCodeState.value(it) }, onFail = { failed = true })
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, Modifier.padding(24.dp), style = lkFont(14, FontWeight.Medium), color = Color.LightGray, textAlign = TextAlign.Center)
}

@Composable
private fun CameraPreview(ctx: Context, onCode: (String) -> Unit, onFail: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val view = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    DisposableEffect(owner) {
        val future = ProcessCameraProvider.getInstance(ctx)
        var provider: ProcessCameraProvider? = null
        var analysisRef: ImageAnalysis? = null
        val disposed0 = java.util.concurrent.atomic.AtomicBoolean(false)
        var last = 0L
        val reader = MultiFormatReader().apply {
            setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE), DecodeHintType.TRY_HARDER to true))
        }
        val main = ContextCompat.getMainExecutor(ctx)
        future.addListener({
            if (disposed0.get()) return@addListener
            try {
                val p = future.get(); provider = p
                val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                analysisRef = analysis
                analysis.setAnalyzer(executor) { img ->
                    if (disposed0.get()) { img.close(); return@setAnalyzer }
                    val now = System.currentTimeMillis()
                    val text = if (now - last < 2000) null else decode(reader, img)
                    img.close()
                    if (text != null) { last = now; main.execute { if (!disposed0.get()) onCode(text) } }
                }
                p.unbindAll()
                p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            } catch (_: Exception) { onFail() }
        }, main)
        onDispose {
            disposed0.set(true)
            runCatching { analysisRef?.clearAnalyzer() }
            runCatching { provider?.unbindAll() }
            executor.shutdown()
        }
    }
    AndroidView({ view }, Modifier.fillMaxSize())
}

private fun decode(reader: MultiFormatReader, img: ImageProxy): String? = try {
    val plane = img.planes[0]
    val buf = plane.buffer
    val data = ByteArray(buf.remaining()); buf.get(data)
    val rowStride = plane.rowStride
    val src = PlanarYUVLuminanceSource(data, rowStride, img.height, 0, 0, img.width, img.height, false)
    reader.decodeWithState(BinaryBitmap(HybridBinarizer(src))).text
} catch (_: Exception) { null } finally { reader.reset() }

/** Опции отправки: [override] = true -> свой таймер [ttl] (null = без таймера), иначе «как в чате». */
internal fun sendOptions(override: Boolean, ttl: Double? = null, noForward: Boolean = false): com.anasjumabay.lokey.domain.ChatSendOptions =
    com.anasjumabay.lokey.domain.ChatSendOptions(overridesTTL = override, ttl = ttl, noForward = noForward)
