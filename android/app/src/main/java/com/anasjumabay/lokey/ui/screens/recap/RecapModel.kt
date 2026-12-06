package com.anasjumabay.lokey.ui.screens.recap

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.anasjumabay.lokey.app.AppStore
import com.anasjumabay.lokey.app.securityScore
import com.anasjumabay.lokey.domain.AuditKind
import com.anasjumabay.lokey.domain.FileKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/** «Итоги года»: всё считается на телефоне из журнала событий, кейсов и чатов. На сервер ничего не уходит (iOS RecapModel). */
data class RecapStats(
    val year: Int,
    val filesAdded: Int,
    val totalFiles: Int,
    val totalBytes: Long,
    val casesCount: Int,
    val unlocks: Int,
    val locks: Int,
    val topCaseName: String?,
    val topCaseUnlocks: Int,
    val busiestMonth: Int?,          // 1…12
    val busiestMonthEvents: Int,
    val logins: Int,
    val failedAttempts: Int,
    val score: Float,
    val contacts: Int,
    val verifiedContacts: Int,
) {
    /** Файлов «за год»: из журнала, а если он пуст (новый аккаунт, моки) — всего в кейсах. */
    val filesHeadline: Int get() = if (filesAdded > 0) filesAdded else totalFiles
}

object RecapSeason {
    /** Итоги показываются на главной с 1 декабря по 15 января. */
    fun isOpen(now: LocalDate = LocalDate.now()): Boolean = now.monthValue == 12 || (now.monthValue == 1 && now.dayOfMonth <= 15)

    /** Какой год подводим: в январе — прошедший. */
    fun year(now: LocalDate = LocalDate.now()): Int = if (now.monthValue == 1) now.year - 1 else now.year
}

object RecapBuilder {
    suspend fun build(store: AppStore, now: LocalDate = LocalDate.now()): RecapStats {
        val year = RecapSeason.year(now)
        val zone = ZoneId.systemDefault()
        val events = runCatching { store.repo.auditLog(2000) }.getOrDefault(emptyList())
            .filter { it.at.atZone(zone).year == year }
        fun count(k: AuditKind) = events.count { it.kind == k }

        val perCase = events.filter { it.kind == AuditKind.CaseUnlocked && it.caseName != null }.groupingBy { it.caseName!! }.eachCount()
        val top = perCase.maxByOrNull { it.value }
        val perMonth = events.groupingBy { it.at.atZone(zone).monthValue }.eachCount()
        val busiest = perMonth.maxByOrNull { it.value }

        val threads = try { store.chat?.threads().orEmpty() } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
        val cases = store.cases.value
        val biggest = cases.maxByOrNull { it.fileCount }

        return RecapStats(
            year = year,
            filesAdded = count(AuditKind.FileAdded),
            totalFiles = cases.sumOf { it.fileCount },
            totalBytes = store.storage.value?.usedBytes ?: cases.sumOf { it.bytes },
            casesCount = cases.size,
            unlocks = count(AuditKind.CaseUnlocked),
            locks = count(AuditKind.CaseLocked),
            topCaseName = top?.key ?: biggest?.name,
            topCaseUnlocks = top?.value ?: 0,
            busiestMonth = busiest?.key,
            busiestMonthEvents = busiest?.value ?: 0,
            logins = count(AuditKind.Login),
            failedAttempts = count(AuditKind.LoginFailed) + count(AuditKind.UnlockFailed),
            score = store.securityScore,
            contacts = threads.size,
            verifiedContacts = threads.count { it.contact.verified },
        )
    }
}

object RecapPhotos {
    /** Миниатюры фото из уже открытых кейсов. Расшифровываются только в память, на диск не пишутся. */
    suspend fun load(store: AppStore, limit: Int = 8): List<ImageBitmap> = withContext(Dispatchers.Default) {
        val out = mutableListOf<ImageBitmap>()
        for (c in store.activeCases.filter { it.isUnlocked }) {
            if (out.size >= limit) break
            val files = runCatching { store.repo.listFiles(c.id) }.getOrNull() ?: continue
            for (f in files.filter { it.kind == FileKind.Jpg || it.kind == FileKind.Png || it.kind == FileKind.Heic }) {
                if (out.size >= limit) break
                val data = runCatching { store.repo.openFile(f.id) }.getOrNull() ?: continue
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= 360 && bounds.outHeight / (sample * 2) >= 360) sample *= 2
                val bmp = BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: continue
                out += bmp.asImageBitmap()
            }
        }
        out
    }
}

/** Русское склонение: 1 файл, 2 файла, 5 файлов. */
fun plural(n: Int, one: String, few: String, many: String): String {
    val a = n % 100; val b = n % 10
    return if (a in 11..14) many else if (b == 1) one else if (b in 2..4) few else many
}

private val months = listOf("январь", "февраль", "март", "апрель", "май", "июнь", "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь")
fun monthName(m: Int): String = months.getOrElse(m - 1) { "" }
