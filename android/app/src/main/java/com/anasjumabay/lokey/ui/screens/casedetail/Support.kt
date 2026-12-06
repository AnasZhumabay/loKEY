package com.anasjumabay.lokey.ui.screens.casedetail

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.anasjumabay.lokey.domain.CaseIcon
import com.anasjumabay.lokey.domain.FileKind
import com.anasjumabay.lokey.domain.SecurityLevel
import com.anasjumabay.lokey.ui.components.SecondaryButton
import com.anasjumabay.lokey.ui.theme.LkColors
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// ---------- Иконки и цвета (аналог iOS systemName / tint) ----------

internal fun FileKind.icon(): ImageVector = when (this) {
    FileKind.Pdf, FileKind.Other -> Icons.Rounded.Description
    FileKind.Jpg, FileKind.Heic, FileKind.Png -> Icons.Rounded.Image
    FileKind.Video -> Icons.Rounded.Videocam
    FileKind.Note -> Icons.Rounded.StickyNote2
    FileKind.Password -> Icons.Rounded.Key
    FileKind.Card -> Icons.Rounded.CreditCard
}

internal fun CaseIcon.icon(): ImageVector = when (this) {
    CaseIcon.Document -> Icons.Rounded.Badge
    CaseIcon.Wallet -> Icons.Rounded.CreditCard
    CaseIcon.Health -> Icons.Rounded.MonitorHeart
    CaseIcon.Home -> Icons.Rounded.Home
    CaseIcon.Travel -> Icons.Rounded.Flight
    CaseIcon.Work -> Icons.Rounded.Work
    CaseIcon.Photo -> Icons.Rounded.Image
    CaseIcon.Key -> Icons.Rounded.Key
}

internal fun FileKind.tint(c: LkColors): Color = if (this == FileKind.Pdf) c.warn else c.accent

internal fun SecurityLevel.tint(c: LkColors): Color = when (this) {
    SecurityLevel.Standard -> c.muted
    SecurityLevel.Sensitive -> c.purple
    SecurityLevel.Critical -> c.warn
}

internal val PhotoTint = LkColors.CategoryPhotos
internal val VideoTint = LkColors.CategoryVideos
internal val NoteTint = LkColors.CategoryNotes

/** Разделы внутри кейса. */
internal enum class CaseCategory(val title: String, val icon: ImageVector, val emptyTitle: String) {
    All("Все", Icons.Rounded.GridView, "В кейсе пока нет файлов"),
    Photos("Фото", Icons.Rounded.PhotoLibrary, "Здесь пока нет фото"),
    Videos("Видео", Icons.Rounded.SmartDisplay, "Здесь пока нет видео"),
    Files("Файлы", Icons.Rounded.Description, "Здесь пока нет файлов"),
    Notes("Заметки", Icons.Rounded.StickyNote2, "Здесь пока нет заметок"),
    Secrets("Пароли", Icons.Rounded.VpnKey, "Здесь пока нет паролей и карт");

    fun tint(c: LkColors): Color = when (this) {
        All -> c.accent
        Photos -> PhotoTint
        Videos -> VideoTint
        Files -> c.warn
        Notes -> NoteTint
        Secrets -> c.purple
    }

    companion object {
        fun of(k: FileKind): CaseCategory = when (k) {
            FileKind.Jpg, FileKind.Heic, FileKind.Png -> Photos
            FileKind.Video -> Videos
            FileKind.Pdf, FileKind.Other -> Files
            FileKind.Note -> Notes
            FileKind.Password, FileKind.Card -> Secrets
        }
    }
}

// ---------- Кэш превью: только память процесса ----------

internal object ThumbCache {
    private val images = LruCache<String, Bitmap>(200)
    private val texts = LruCache<String, String>(200)
    fun image(id: String): Bitmap? = images.get(id)
    fun set(id: String, b: Bitmap) { images.put(id, b) }
    fun text(id: String): String? = texts.get(id)
    fun setText(id: String, t: String) { texts.put(id, t) }
    fun clear() { images.evictAll(); texts.evictAll() }
}

/** Декодирование с уменьшением: больше [maxPx] по длинной стороне не держим в памяти. */
internal fun decodeScaled(bytes: ByteArray, maxPx: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}

/** Строгий UTF-8: бинарные данные -> null (как String(data:encoding:.utf8) в Swift). */
internal fun strictUtf8(bytes: ByteArray): String? = try {
    Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
} catch (_: CharacterCodingException) { null }

// ---------- Форматирование ----------

internal object Fmt {
    private val ru = Locale("ru", "RU")
    private val dayMonth = DateTimeFormatter.ofPattern("d MMM", ru)
    private val medium = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", ru)
    private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss")
    fun dayMonth(i: Instant): String = dayMonth.format(i.atZone(ZoneId.systemDefault()))
    fun dateTime(i: Instant): String = medium.format(i.atZone(ZoneId.systemDefault()))
    fun stamp(): String = stamp.format(Instant.now().atZone(ZoneId.systemDefault()))

    fun plural(n: Int): String {
        val a = n % 10; val b = n % 100
        if (a == 1 && b != 11) return "файл"
        if (a in 2..4 && b !in 12..14) return "файла"
        return "файлов"
    }
}

// ---------- Общие компоненты ----------

/** Подтверждение (аналог confirmationDialog/alert). */
@Composable
internal fun LkConfirmDialog(
    title: String,
    message: String?,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    dismissText: String = "Отмена",
) {
    val c = LocalLk.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.card,
        shape = RoundedCornerShape(24.dp),
        title = { Text(title, style = lkFont(18, FontWeight.ExtraBold), color = c.text) },
        text = if (message != null) {
            { Text(message, style = lkFont(14, FontWeight.Medium), color = c.text2) }
        } else null,
        confirmButton = {
            TextButton(onClick = { onConfirm() }) {
                Text(confirmText, style = lkFont(15, FontWeight.Bold), color = if (destructive) c.danger else c.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(dismissText, style = lkFont(15, FontWeight.Bold), color = c.text2) }
        },
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
    )
}

/** Нижняя шторка с заголовком (аналог iOS SheetFrame). Окно шторки защищено от скриншотов. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LkSheet(
    onDismiss: () -> Unit,
    title: String? = null,
    dismissible: Boolean = true,
    scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = LocalLk.current
    val canDismiss by rememberUpdatedState(dismissible)
    val state = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { canDismiss || it != SheetValue.Hidden },
    )
    ModalBottomSheet(
        onDismissRequest = { if (canDismiss) onDismiss() },
        sheetState = state,
        containerColor = c.bg,
        contentColor = c.text,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Spacer(Modifier.height(10.dp))
            Spacer(Modifier.width(40.dp).height(5.dp).clip(CircleShape).background(c.track))
            Spacer(Modifier.height(6.dp))
        },
        properties = ModalBottomSheetProperties(securePolicy = SecureFlagPolicy.SecureOn, shouldDismissOnBackPress = dismissible),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .let { if (scroll) it.verticalScroll(rememberScrollState()) else it }
                .imePadding().navigationBarsPadding()
                .padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (title != null) Text(title, style = lkFont(22, FontWeight.ExtraBold), color = c.text)
            content()
        }
    }
}

/** Ошибка загрузки + «Повторить». */
@Composable
internal fun LkErrorBlock(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalLk.current
    Column(modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(message, style = lkFont(15, FontWeight.Medium), color = c.text2, textAlign = TextAlign.Center)
        SecondaryButton("Повторить", onRetry, Modifier.width(200.dp))
    }
}
