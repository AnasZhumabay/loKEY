package com.anasjumabay.lokey.ui.screens.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anasjumabay.lokey.core.shared.SharedRole
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont

/** Круглый аватар с инициалом (iOS SharedAvatar). */
@Composable
fun SharedAvatar(name: String, modifier: Modifier = Modifier, tint: androidx.compose.ui.graphics.Color = LocalLk.current.accent, size: Dp = 44.dp) {
    val ch = name.trim().firstOrNull()?.uppercase() ?: "?"
    Box(
        modifier.size(size).clip(CircleShape).background(tint.copy(alpha = 0.15f)).border(1.dp, tint.copy(alpha = 0.4f), CircleShape),
        contentAlignment = Alignment.Center,
    ) { Text(ch, style = lkFont(size.value * 0.4f, FontWeight.ExtraBold), color = tint) }
}

/** Плашка роли (iOS SharedRoleTag). */
@Composable
fun SharedRoleTag(role: SharedRole) {
    val c = LocalLk.current
    val tint = if (role == SharedRole.Owner) c.warn else c.accent
    val icon = when (role) { SharedRole.Owner -> Icons.Rounded.WorkspacePremium; SharedRole.Editor -> Icons.Rounded.Edit; SharedRole.Viewer -> Icons.Rounded.Visibility }
    Row(
        Modifier.clip(CircleShape).background(tint.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, Modifier.size(11.dp), tint = tint)
        Text(role.title, style = lkFont(11, FontWeight.Bold), color = tint)
    }
}
