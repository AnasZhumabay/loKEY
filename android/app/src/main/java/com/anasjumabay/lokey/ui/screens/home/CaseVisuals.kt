package com.anasjumabay.lokey.ui.screens.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Work
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.anasjumabay.lokey.domain.CaseIcon
import com.anasjumabay.lokey.domain.FileKind
import com.anasjumabay.lokey.domain.SecurityLevel
import com.anasjumabay.lokey.ui.theme.LkColors

/** Android-аналоги SF Symbols для значков кейсов и типов файлов. */
fun CaseIcon.vector(): ImageVector = when (this) {
    CaseIcon.Document -> Icons.Rounded.Description
    CaseIcon.Wallet -> Icons.Rounded.AccountBalanceWallet
    CaseIcon.Health -> Icons.Rounded.Favorite
    CaseIcon.Home -> Icons.Rounded.Home
    CaseIcon.Travel -> Icons.Rounded.Flight
    CaseIcon.Work -> Icons.Rounded.Work
    CaseIcon.Photo -> Icons.Rounded.PhotoCamera
    CaseIcon.Key -> Icons.Rounded.VpnKey
}

fun FileKind.vector(): ImageVector = when (this) {
    FileKind.Pdf -> Icons.Rounded.PictureAsPdf
    FileKind.Jpg, FileKind.Heic, FileKind.Png -> Icons.Rounded.Image
    FileKind.Video -> Icons.Rounded.Movie
    FileKind.Note -> Icons.Rounded.Notes
    FileKind.Password -> Icons.Rounded.Password
    FileKind.Card -> Icons.Rounded.CreditCard
    FileKind.Other -> Icons.Rounded.InsertDriveFile
}

fun FileKind.tint(c: LkColors): Color = if (this == FileKind.Pdf) c.warn else c.accent

/** Цвет уровня защиты: standard — muted, sensitive — purple, critical — warn. */
fun SecurityLevel.tint(c: LkColors): Color = when (this) {
    SecurityLevel.Standard -> c.muted
    SecurityLevel.Sensitive -> c.purple
    SecurityLevel.Critical -> c.warn
}

/** «1 файл», «2 файла», «5 файлов». */
fun pluralFiles(n: Int): String {
    val a = n % 100
    val b = n % 10
    return when {
        a in 11..14 -> "файлов"
        b == 1 -> "файл"
        b in 2..4 -> "файла"
        else -> "файлов"
    }
}
