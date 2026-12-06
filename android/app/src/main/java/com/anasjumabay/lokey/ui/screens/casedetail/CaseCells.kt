package com.anasjumabay.lokey.ui.screens.casedetail

import com.anasjumabay.lokey.ui.components.EncryptFlash
import com.anasjumabay.lokey.ui.components.lkCrumple
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.domain.FileKind
import com.anasjumabay.lokey.domain.VaultFile
import com.anasjumabay.lokey.ui.components.LkFormat
import com.anasjumabay.lokey.ui.components.lkPress
import com.anasjumabay.lokey.ui.components.lkShimmer
import com.anasjumabay.lokey.ui.nav.LocalRepository
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.LocalReduceMotion
import com.anasjumabay.lokey.ui.theme.lkFont
import com.anasjumabay.lokey.ui.theme.lkMono
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Действия контекстного меню файла. */
internal class FileActions(
    val onToggleFav: (VaultFile) -> Unit,
    val onSelect: (VaultFile) -> Unit,
    val onTrash: (VaultFile) -> Unit,
)

/** Общая оболочка ячейки: нажатие, долгое нажатие (меню), выбор, «сминание». */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FileCell(
    file: VaultFile,
    selecting: Boolean,
    selected: Boolean,
    crumpling: Boolean,
    actions: FileActions,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    scale: Float = 0.96f,
    content: @Composable () -> Unit,
) {
    val c = LocalLk.current
    val haptics = LocalHaptics.current
    var menu by remember { mutableStateOf(false) }
    Box(
        modifier
            .lkCrumple(crumpling)
            .lkPress(onClick = onClick, scale = scale, onLongClick = { haptics.heavy(); menu = true }, role = null),
    ) {
        content()
        if (selecting) {
            Icon(
                if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                Modifier.padding(8.dp).size(22.dp).align(Alignment.TopStart),
                tint = if (selected) c.accent else Color.White.copy(alpha = 0.9f),
            )
        }
        if (selected) Box(Modifier.matchParentSize().border(3.dp, c.accent, RoundedCornerShape(18.dp)))
        FileMenu(menu, { menu = false }, file, actions)
    }
}


@Composable
internal fun FileMenu(expanded: Boolean, onDismiss: () -> Unit, file: VaultFile, actions: FileActions) {
    val c = LocalLk.current
    DropdownMenu(expanded, onDismiss, containerColor = c.card2) {
        MenuItem(if (file.favorite) "Убрать из избранного" else "В избранное", Icons.Rounded.StarBorder) { onDismiss(); actions.onToggleFav(file) }
        MenuItem("Выбрать", Icons.Rounded.CheckCircleOutline) { onDismiss(); actions.onSelect(file) }
        MenuItem("В корзину", Icons.Rounded.Delete, danger = true) { onDismiss(); actions.onTrash(file) }
    }
}

@Composable
internal fun MenuItem(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, danger: Boolean = false, onClick: () -> Unit) {
    val c = LocalLk.current
    val col = if (danger) c.danger else c.text
    DropdownMenuItem(
        text = { Text(title, style = lkFont(15, FontWeight.SemiBold), color = col) },
        leadingIcon = { Icon(icon, null, Modifier.size(20.dp), tint = col) },
        onClick = onClick,
    )
}

// ---------- Фото ----------

@Composable
internal fun PhotoThumb(file: VaultFile, modifier: Modifier = Modifier) {
    val c = LocalLk.current
    val repo = LocalRepository.current
    var image by remember(file.id) { mutableStateOf(ThumbCache.image(file.id)) }
    var failed by remember(file.id) { mutableStateOf(false) }
    LaunchedEffect(file.id) {
        if (image != null) return@LaunchedEffect
        try {
            val bytes = repo.openFile(file.id)
            val bmp = withContext(Dispatchers.Default) { decodeScaled(bytes, 420) }
            if (bmp == null) failed = true else { ThumbCache.set(file.id, bmp); image = bmp }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { failed = true }
    }
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.aspectRatio(1f).clip(shape).border(1.dp, c.ink.copy(alpha = 0.08f), shape)
            .semantics { contentDescription = "Фото ${file.name}" },
    ) {
        val img = image
        if (img != null) {
            Image(img.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(PhotoTint.copy(alpha = 0.22f), c.card))), contentAlignment = Alignment.Center) {
                Icon(if (failed) Icons.Rounded.BrokenImage else Icons.Rounded.Image, null, Modifier.size(24.dp), tint = c.muted)
            }
            if (!failed) Box(Modifier.fillMaxSize().lkShimmer())
        }
        if (file.favorite) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Star, null, Modifier.size(13.dp), tint = c.accent) }
        }
    }
}

@Composable
internal fun VideoCard(file: VaultFile, modifier: Modifier = Modifier) {
    val c = LocalLk.current
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier.fillMaxWidth().height(118.dp).clip(shape).border(1.dp, c.ink.copy(alpha = 0.08f), shape)
            .background(Brush.linearGradient(listOf(VideoTint.copy(alpha = 0.35f), Color(0xFF7C5CE0).copy(alpha = 0.25f), c.card)))
            .semantics { contentDescription = "Видео ${file.name}" },
    ) {
        Box(
            Modifier.align(Alignment.Center).size(52.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.3f))
                .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(26.dp), tint = Color.White) }
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))).padding(10.dp),
        ) {
            Text(file.name, style = lkFont(13, FontWeight.Bold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(LkFormat.bytes(file.bytes), style = lkMono(11, FontWeight.Medium), color = Color.White.copy(alpha = 0.75f))
        }
        if (file.favorite) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Star, null, Modifier.size(13.dp), tint = c.accent) }
        }
    }
}

@Composable
internal fun NoteCard(file: VaultFile, modifier: Modifier = Modifier) {
    val c = LocalLk.current
    val repo = LocalRepository.current
    var text by remember(file.id) { mutableStateOf(ThumbCache.text(file.id) ?: "") }
    LaunchedEffect(file.id) {
        if (text.isNotEmpty()) return@LaunchedEffect
        try {
            val bytes = repo.openFile(file.id)
            val s = strictUtf8(bytes)
            val t = s?.take(180)?.trim().orEmpty().ifEmpty { "—" }
            ThumbCache.setText(file.id, t)
            text = t
        } catch (e: CancellationException) { throw e } catch (_: Exception) { text = "—" }
    }
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.fillMaxWidth().heightIn(min = 118.dp).clip(shape)
            .background(Brush.linearGradient(listOf(NoteTint.copy(alpha = 0.14f), c.card)))
            .border(1.dp, NoteTint.copy(alpha = 0.22f), shape).padding(12.dp)
            .semantics { contentDescription = "Заметка ${file.name}" },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.StickyNote2, null, Modifier.size(14.dp), tint = NoteTint)
            Box(Modifier.weight(1f))
            if (file.favorite) Icon(Icons.Rounded.Star, null, Modifier.size(13.dp), tint = c.accent)
        }
        Text(file.name, style = lkFont(14, FontWeight.ExtraBold), color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (text.isEmpty()) Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(c.ink.copy(alpha = 0.08f)).lkShimmer())
        else Text(text, style = lkFont(12, FontWeight.Medium), color = c.text2, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

// ---------- Строка файла ----------

@Composable
internal fun FileRow(
    file: VaultFile,
    selecting: Boolean,
    selected: Boolean,
    hot: Boolean,
    crumpling: Boolean,
    scrambleRev: Float,
    actions: FileActions,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalLk.current
    val tint = file.kind.tint(c)
    val shape = RoundedCornerShape(20.dp)
    val tile = RoundedCornerShape(15.dp)
    val scrambling = scrambleRev < 1f
    var menu by remember { mutableStateOf(false) }
    val haptics = LocalHaptics.current
    Box(
        modifier.fillMaxWidth().lkCrumple(crumpling)
            .lkPress(onClick = onClick, scale = 0.975f, onLongClick = { haptics.heavy(); menu = true }, role = null),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 76.dp)
                .shadow(if (hot) 10.dp else 0.dp, shape, ambientColor = c.accent, spotColor = c.accent)
                .clip(shape)
                .background(if (selected) c.accent.copy(alpha = 0.10f) else c.card)
                .border(if (hot || selected) 1.5.dp else 1.dp, if (hot) c.accent else if (selected) c.accent.copy(alpha = 0.6f) else c.borderSoft, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (selecting) {
                Icon(
                    if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                    Modifier.size(22.dp), tint = if (selected) c.accent else c.muted,
                )
            }
            Box(
                Modifier.size(52.dp).clip(tile)
                    .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.22f), tint.copy(alpha = 0.07f))))
                    .border(1.dp, tint.copy(alpha = 0.25f), tile),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Icon(file.kind.icon(), null, Modifier.size(18.dp), tint = tint)
                    Text(file.kind.label, style = lkMono(9, FontWeight.Bold), color = tint)
                }
                if (hot) EncryptFlash(Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    scramble(file.name, scrambleRev),
                    style = if (scrambling) lkMono(15, FontWeight.SemiBold) else lkFont(16, FontWeight.Bold),
                    color = if (scrambling) c.accent else c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(meta(file), style = lkFont(12, FontWeight.Medium), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val n = file.note
                if (!n.isNullOrEmpty()) {
                    Text(n, style = lkFont(12, FontWeight.Medium).copy(fontStyle = FontStyle.Italic), color = c.text2.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (file.offline) Icon(Icons.Rounded.DownloadForOffline, null, Modifier.size(16.dp), tint = c.accentDim)
            if (!selecting) {
                Box(
                    Modifier.width(40.dp).height(44.dp).clickable(remember { MutableInteractionSource() }, null) { actions.onToggleFav(file) }
                        .semantics { contentDescription = if (file.favorite) "Убрать из избранного" else "В избранное" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (file.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, null, Modifier.size(20.dp),
                        tint = if (file.favorite) c.accent else c.muted.copy(alpha = 0.6f),
                    )
                }
            }
        }
        FileMenu(menu, { menu = false }, file, actions)
    }
}

private fun meta(f: VaultFile): String {
    val n = f.note
    if (!n.isNullOrEmpty()) return "$n · ${LkFormat.bytes(f.bytes)}"
    return "${LkFormat.bytes(f.bytes)} · ${Fmt.dayMonth(f.createdAt)}"
}

private val glyphs = "ABCDEF0123456789#%&@".toCharArray()

private fun scramble(s: String, rev: Float): String {
    if (rev >= 1f) return s
    val k = (rev * s.length).toInt()
    return buildString { s.forEachIndexed { i, ch -> append(if (ch == ' ' || i < k) ch else glyphs.random()) } }
}
