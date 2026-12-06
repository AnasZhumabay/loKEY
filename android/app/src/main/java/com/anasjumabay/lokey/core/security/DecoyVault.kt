package com.anasjumabay.lokey.core.security

import com.anasjumabay.lokey.core.crypto.KeyFormat
import com.anasjumabay.lokey.core.crypto.RecoveryWords
import com.anasjumabay.lokey.core.mock.DemoContent
import com.anasjumabay.lokey.core.repo.FileSearch
import com.anasjumabay.lokey.domain.AuditEvent
import com.anasjumabay.lokey.domain.AuditKind
import com.anasjumabay.lokey.domain.CaseIcon
import com.anasjumabay.lokey.domain.CaseStorage
import com.anasjumabay.lokey.domain.ExportedKey
import com.anasjumabay.lokey.domain.FileKind
import com.anasjumabay.lokey.domain.FileSearchHit
import com.anasjumabay.lokey.domain.FileVersion
import com.anasjumabay.lokey.domain.NewCaseResult
import com.anasjumabay.lokey.domain.SecurityLevel
import com.anasjumabay.lokey.domain.StorageUsage
import com.anasjumabay.lokey.domain.VaultCase
import com.anasjumabay.lokey.domain.VaultError
import com.anasjumabay.lokey.domain.VaultFile
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * Приманка для режима «под принуждением»: правдоподобное, но безобидное содержимое, ТОЛЬКО в памяти.
 * Реальные ключи, кейсы и файлы не загружаются и не расшифровываются. Правки живут до выхода из приложения.
 */
class DecoyVault(now: Instant = Instant.now(), private val limitBytes: Long = 5_000_000_000L) {
    private class Item(var file: VaultFile, var data: ByteArray, val previous: MutableList<Pair<FileVersion, ByteArray>> = mutableListOf())

    private val cases = ArrayList<VaultCase>()
    private val unlockedIDs = HashSet<String>()
    private val items = LinkedHashMap<String, Item>()   // fileID -> файл

    init { seed(now) }

    private fun newID() = UUID.randomUUID().toString().lowercase()

    private class Seed(val name: String, val icon: CaseIcon, val files: List<Triple<String, FileKind, String>>)

    private fun seed(now: Instant) {
        val plan = listOf(
            Seed("Рецепты", CaseIcon.Home, listOf(
                Triple("Борщ", FileKind.Note, "Свёкла, капуста, картофель, морковь, говядина. Варить около полутора часов, подавать со сметаной."),
                Triple("Шарлотка", FileKind.Note, "Яблоки, 3 яйца, стакан сахара, стакан муки. Духовка 180°, 40 минут."),
                Triple("Плов", FileKind.Note, "Рис, морковь, лук, баранина или говядина, зира. Томить под крышкой без помешивания."))),
            Seed("Рабочее", CaseIcon.Work, listOf(
                Triple("План на неделю", FileKind.Note, "Понедельник — созвон по проекту. Среда — отчёт. Пятница — разбор задач."),
                Triple("Список встреч", FileKind.Note, "Согласовать сроки, отправить договор, забронировать переговорную."),
                Triple("Черновик отчёта", FileKind.Pdf, ""))),
        )
        plan.forEachIndexed { i, s ->
            val cid = newID()
            val created = now.minus(Duration.ofDays(20L + i * 9))
            var bytes = 0L
            s.files.forEachIndexed { j, (fname, kind, text) ->
                val data = if (kind == FileKind.Pdf) DemoContent.pdf(fname, "Черновик") else text.toByteArray(Charsets.UTF_8)
                val fid = newID()
                items[fid] = Item(
                    VaultFile(fid, cid, fname, kind, data.size.toLong(), null, false, false, created.plusSeconds(j * 3600L)), data,
                )
                bytes += data.size
            }
            cases.add(VaultCase(cid, s.name, s.icon, SecurityLevel.Standard, false, s.files.size, bytes, true,
                now.minus(Duration.ofDays(2L + i * 4)), true))
            unlockedIDs.add(cid)
        }
    }

    // region Кейсы
    private fun refreshed(c: VaultCase): VaultCase {
        val fs = items.values.filter { it.file.caseID == c.id && it.file.deletedAt == null }
        return c.copy(fileCount = fs.size, bytes = fs.sumOf { it.file.bytes }, isUnlocked = unlockedIDs.contains(c.id))
    }

    private fun index(id: String): Int =
        cases.indexOfFirst { it.id == id }.also { if (it < 0) throw VaultError.Server("Кейс не найден") }

    private fun requireOpen(id: String) { index(id); if (!unlockedIDs.contains(id)) throw VaultError.NotUnlocked }

    @Synchronized fun listCases(): List<VaultCase> = cases.map(::refreshed)

    @Synchronized fun createCase(name: String, icon: CaseIcon, level: SecurityLevel): NewCaseResult {
        val t = name.trim()
        if (t.isEmpty()) throw VaultError.Validation("Введите название кейса")
        val secret = KeyFormat.generateSecret()
        val id = newID()
        val c = VaultCase(id, t, icon, level, false, 0, 0, true, Instant.now(), true)
        cases.add(0, c); unlockedIDs.add(id)
        return NewCaseResult(c, KeyFormat.format(secret), KeyFormat.keyFileName(t), KeyFormat.keyFileData(id, secret), RecoveryWords.generate())
    }

    @Synchronized fun updateCase(id: String, name: String?, icon: CaseIcon?, level: SecurityLevel?, favorite: Boolean?): VaultCase {
        val i = index(id)
        var c = cases[i]
        if (name != null) {
            val t = name.trim()
            if (t.isEmpty()) throw VaultError.Validation("Введите название кейса")
            c = c.copy(name = t)
        }
        if (icon != null) c = c.copy(icon = icon)
        if (level != null) c = c.copy(level = level)
        if (favorite != null) c = c.copy(favorite = favorite)
        cases[i] = c.copy(updatedAt = Instant.now())
        return refreshed(cases[i])
    }

    /** Любой формально верный способ открывает приманку: «ошибка» выдала бы подмену. */
    @Synchronized fun unlock(id: String) { index(id); unlockedIDs.add(id) }
    @Synchronized fun lock(id: String) { unlockedIDs.remove(id) }
    @Synchronized fun lockAll() { unlockedIDs.clear() }

    @Synchronized fun exportKey(caseID: String): ExportedKey {
        requireOpen(caseID)
        val secret = KeyFormat.generateSecret()
        val name = cases[index(caseID)].name
        return ExportedKey(KeyFormat.format(secret), KeyFormat.keyFileName(name), KeyFormat.keyFileData(caseID, secret))
    }

    @Synchronized fun purge(id: String) {
        cases.removeAt(index(id)); unlockedIDs.remove(id)
        items.entries.removeAll { it.value.file.caseID == id }
    }
    // endregion

    // region Файлы
    private fun item(id: String) = items[id] ?: throw VaultError.Server("Не найдено")

    @Synchronized fun listFiles(caseID: String): List<VaultFile> {
        requireOpen(caseID)
        return items.values.map { it.file }.filter { it.caseID == caseID && it.deletedAt == null }.sortedByDescending { it.createdAt }
    }

    @Synchronized fun openCasesWithFiles(): List<Pair<VaultCase, List<VaultFile>>> =
        cases.filter { unlockedIDs.contains(it.id) }.map { c ->
            refreshed(c) to items.values.map { it.file }.filter { it.caseID == c.id && it.deletedAt == null }
        }

    @Synchronized fun search(query: String): List<FileSearchHit> = FileSearch.hits(query, openCasesWithFiles())

    @Synchronized fun favoriteFiles(): List<VaultFile> =
        items.values.map { it.file }.filter { it.favorite && it.deletedAt == null && unlockedIDs.contains(it.caseID) }

    @Synchronized fun addFile(caseID: String, name: String, kind: FileKind, data: ByteArray, note: String?, ocrText: String?): VaultFile {
        requireOpen(caseID)
        val f = VaultFile(newID(), caseID, name, kind, data.size.toLong(), note, false, false, Instant.now(), null, ocrText)
        items[f.id] = Item(f, data)
        return f
    }

    @Synchronized fun openFile(id: String): ByteArray {
        val it = item(id); requireOpen(it.file.caseID); return it.data
    }

    @Synchronized fun updateFile(id: String, name: String?, note: String?, favorite: Boolean?, offline: Boolean?): VaultFile {
        val it = item(id); requireOpen(it.file.caseID)
        var f = it.file
        if (name != null) f = f.copy(name = name)
        if (note != null) f = f.copy(note = note.ifEmpty { null })
        if (favorite != null) f = f.copy(favorite = favorite)
        if (offline != null) f = f.copy(offline = offline)
        it.file = f
        return f
    }

    @Synchronized fun moveFiles(ids: List<String>, toCaseID: String) {
        requireOpen(toCaseID)
        for (id in ids) {
            val it = item(id); requireOpen(it.file.caseID)
            it.file = it.file.copy(caseID = toCaseID)
        }
    }

    @Synchronized fun trashFiles(ids: List<String>) {
        for (id in ids) items[id]?.let { it.file = it.file.copy(deletedAt = Instant.now()) }
    }

    @Synchronized fun listTrash(): List<VaultFile> = items.values.map { it.file }.filter { it.deletedAt != null }
    @Synchronized fun restoreFile(id: String) { val it = item(id); it.file = it.file.copy(deletedAt = null) }
    @Synchronized fun purgeFile(id: String) { items.remove(id) }
    // endregion

    // region Версии (одна текущая + заменённые в этой сессии)
    @Synchronized fun listVersions(fileID: String): List<FileVersion> {
        val it = item(fileID); requireOpen(it.file.caseID)
        val f = it.file
        return listOf(FileVersion("current", f.name, f.kind, f.bytes, f.createdAt, true)) + it.previous.map { p -> p.first }
    }

    @Synchronized fun replaceFileContent(fileID: String, data: ByteArray): VaultFile {
        val it = item(fileID); requireOpen(it.file.caseID)
        val f = it.file
        it.previous.add(0, FileVersion(newID(), f.name, f.kind, f.bytes, f.createdAt, false) to it.data)
        it.data = data
        it.file = f.copy(bytes = data.size.toLong(), createdAt = Instant.now())
        return it.file
    }

    @Synchronized fun openVersion(fileID: String, versionID: String): ByteArray {
        val it = item(fileID); requireOpen(it.file.caseID)
        if (versionID == "current") return it.data
        return it.previous.firstOrNull { p -> p.first.id == versionID }?.second ?: throw VaultError.Server("Версия не найдена")
    }

    @Synchronized fun restoreVersion(fileID: String, versionID: String): VaultFile {
        val it = item(fileID); requireOpen(it.file.caseID)
        val v = it.previous.firstOrNull { p -> p.first.id == versionID } ?: return it.file
        it.data = v.second
        it.file = it.file.copy(bytes = v.second.size.toLong())
        return it.file
    }
    // endregion

    // region Сводки
    @Synchronized fun storageUsage(realLimitBytes: Long? = null): StorageUsage {
        val per = cases.map { c -> refreshed(c).let { CaseStorage(c.id, c.name, c.level, it.bytes) } }
        return StorageUsage(per.sumOf { it.bytes }, realLimitBytes ?: limitBytes, per)
    }

    @Synchronized fun auditLog(limit: Int): List<AuditEvent> {
        val ev = cases.flatMap { c ->
            listOf(
                AuditEvent(newID(), AuditKind.CaseUnlocked, c.name, "Этот телефон", c.updatedAt),
                AuditEvent(newID(), AuditKind.CaseCreated, c.name, "Этот телефон", c.updatedAt.minus(Duration.ofDays(3))),
            )
        }
        return ev.sortedByDescending { it.at }.take(maxOf(0, limit))
    }
    // endregion
}
