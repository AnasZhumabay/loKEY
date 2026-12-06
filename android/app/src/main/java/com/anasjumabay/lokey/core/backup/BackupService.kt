package com.anasjumabay.lokey.core.backup

import android.content.Context
import com.anasjumabay.lokey.BuildConfig
import com.anasjumabay.lokey.app.ServiceLocator
import com.anasjumabay.lokey.core.api.APIError
import com.anasjumabay.lokey.core.api.InstantSerializer
import com.anasjumabay.lokey.core.api.LKJson
import com.anasjumabay.lokey.core.net.ApiClient
import com.anasjumabay.lokey.domain.CaseIcon
import com.anasjumabay.lokey.domain.FileKind
import com.anasjumabay.lokey.domain.SecurityLevel
import com.anasjumabay.lokey.domain.VaultFile
import com.anasjumabay.lokey.domain.VaultRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

/** Куда сохранять копию (iOS: iCloud/server/localFile → Android: Сервер / На телефоне / Файл). */
enum class BackupDestination { Server, Phone, File }

data class BackupSummary(
    /** «server:id», «phone:имя», «file:имя». */
    val id: String,
    val destination: BackupDestination,
    val createdAt: Instant,
    val sizeBytes: Long,
    val deviceName: String,
    val appVersion: String,
    val formatVersion: Int,
    /** Имя файла или id на сервере. */
    val remoteName: String,
    val sha256: String? = null,
    /** Только для «Файл», созданного сейчас: архив для записи через SAF CreateDocument. */
    val fileBytes: ByteArray? = null,
)

data class RestoreReport(
    val restoredCases: Int,
    val restoredFiles: Int,
    val skippedLockedCases: List<String>,
    val skippedFiles: List<String>,
    val warnings: List<String>,
    val newCaseIDs: List<String>,
)

@Serializable
data class BackupInfoDTO(
    val id: String,
    @Serializable(with = InstantSerializer::class) val createdAt: Instant,
    val sizeBytes: Long,
    val sha256: String,
    val deviceName: String,
    val appVersion: String,
    val formatVersion: Int,
)

// region Хранилища
interface BackupServerApi {
    suspend fun list(): List<BackupInfoDTO>
    suspend fun upload(info: BackupInfoDTO, data: ByteArray, sha256: String, progress: (Double) -> Unit)
    suspend fun download(id: String): ByteArray
    suspend fun delete(id: String)
}

/** GET /v1/backups, PUT /v1/backups/{id} (X-LK-Info, X-LK-SHA256), GET …/blob, DELETE. */
class ApiBackupServer(private val api: ApiClient) : BackupServerApi {
    override suspend fun list(): List<BackupInfoDTO> = api.get("/v1/backups", ListSerializer(BackupInfoDTO.serializer()))
    override suspend fun upload(info: BackupInfoDTO, data: ByteArray, sha256: String, progress: (Double) -> Unit) {
        val header = asciiJson(LKJson.encodeToString(BackupInfoDTO.serializer(), info))
        api.raw(
            "PUT", "/v1/backups/${info.id}", body = data, contentType = "application/octet-stream",
            headers = mapOf("X-LK-Info" to header, "X-LK-SHA256" to sha256), progress = progress,
        )
    }
    override suspend fun download(id: String): ByteArray = api.raw("GET", "/v1/backups/$id/blob")
    override suspend fun delete(id: String) { api.raw("DELETE", "/v1/backups/$id") }

    companion object {
        /** Не-ASCII экранируем как \uXXXX (остаётся валидным JSON). */
        fun asciiJson(s: String): String = buildString {
            for (ch in s) if (ch.code < 0x80) append(ch) else append("\\u%04x".format(ch.code))
        }
    }
}

/** «Сервер» в режиме моков: всё в памяти процесса. */
class InMemoryBackupServer : BackupServerApi {
    private val items = LinkedHashMap<String, Pair<BackupInfoDTO, ByteArray>>()
    override suspend fun list(): List<BackupInfoDTO> = synchronized(items) { items.values.map { it.first }.sortedByDescending { it.createdAt } }
    override suspend fun upload(info: BackupInfoDTO, data: ByteArray, sha256: String, progress: (Double) -> Unit) {
        if (BackupArchive.sha256Hex(data) != sha256) throw BackupError.ServerUnavailable
        synchronized(items) {
            if (items.size >= 10 && info.id !in items) throw BackupError.ServerUnavailable
            items[info.id] = info to data
        }
        progress(1.0)
    }
    override suspend fun download(id: String): ByteArray = synchronized(items) { items[id]?.second } ?: throw BackupError.NotABackup
    override suspend fun delete(id: String) { synchronized(items) { items.remove(id) } }
}

data class StoredBackup(val name: String, val modifiedAt: Instant, val sizeBytes: Long)

/** Папка с файлами копий (filesDir/backups). */
class FileBackupStore(val directory: File) {
    private fun safe(name: String): File {
        if (name.isEmpty() || name.contains('/') || name.contains("..")) throw BackupError.Io("Недопустимое имя файла")
        return File(directory, name)
    }
    fun list(): List<StoredBackup> =
        directory.listFiles()?.filter { it.isFile }?.map { StoredBackup(it.name, Instant.ofEpochMilli(it.lastModified()), it.length()) } ?: emptyList()
    fun write(name: String, data: ByteArray) {
        directory.mkdirs()
        try { safe(name).writeBytes(data) } catch (e: java.io.IOException) { throw BackupError.Io("Не удалось выполнить операцию") }
    }
    fun read(name: String): ByteArray {
        val f = safe(name)
        if (!f.isFile) throw BackupError.NotABackup
        return try { f.readBytes() } catch (e: java.io.IOException) { throw BackupError.Io("Не удалось выполнить операцию") }
    }
    fun delete(name: String) { safe(name).delete() }
}

interface BackupSettings {
    var lastBackup: Instant?
    var auto: Boolean
}

class MemoryBackupSettings : BackupSettings {
    override var lastBackup: Instant? = null
    override var auto: Boolean = false
}

class PrefsBackupSettings(context: Context) : BackupSettings {
    private val p = context.getSharedPreferences("lokey.backup", Context.MODE_PRIVATE)
    override var lastBackup: Instant?
        get() = p.getLong("last", 0L).takeIf { it > 0 }?.let { Instant.ofEpochMilli(it) }
        set(v) { p.edit().putLong("last", v?.toEpochMilli() ?: 0L).apply() }
    override var auto: Boolean
        get() = p.getBoolean("auto", false)
        set(v) { p.edit().putBoolean("auto", v).apply() }
}
// endregion

/** Монотонный прогресс 0…1. */
class ProgressTracker(private val sink: (Double) -> Unit) {
    private var last = 0.0
    @Synchronized fun report(v: Double) {
        val nv = minOf(1.0, maxOf(last, v))
        val changed = nv > last || last == 0.0
        last = nv
        if (changed) sink(nv)
    }
}

class BackupService(
    private val repo: VaultRepository,
    private val server: BackupServerApi,
    private val phone: FileBackupStore,
    private val settings: BackupSettings,
    private val rounds: Int = BackupArchive.MINIMUM_ROUNDS,
    private val appVersion: String = "1.0",
    private val deviceName: String = "Android",
    private val isDecoy: suspend () -> Boolean = { false },
) {
    suspend fun lastBackupDate(): Instant? = if (isDecoy()) null else settings.lastBackup
    suspend fun autoBackupEnabled(): Boolean = settings.auto
    suspend fun setAutoBackup(enabled: Boolean) { if (isDecoy()) return; settings.auto = enabled }

    // region Создание
    suspend fun createBackup(destination: BackupDestination, passphrase: String, progress: (Double) -> Unit = {}): BackupSummary {
        if (isDecoy()) throw BackupError.Unavailable
        if (PassphraseRules.length(passphrase) < 10) throw BackupError.WeakPassphrase
        val tracker = ProgressTracker(progress)
        tracker.report(0.02)
        try {
            val cases = repo.listCases()
            val open = cases.filter { it.isUnlocked }
            val skipped = cases.filter { !it.isUnlocked }.map { it.name }
            if (open.isEmpty()) throw BackupError.NothingToBackUp

            val fileList = ArrayList<VaultFile>()
            for (c in open) {
                currentCoroutineContext().ensureActive()
                fileList += repo.listFiles(c.id).filter { it.deletedAt == null }
            }
            val writer = withContext(Dispatchers.Default) { BackupArchive.Writer(passphrase, rounds) }
            tracker.report(0.10)

            val entries = ArrayList<BackupManifest.FileEntry>()
            val blobs = ArrayList<ByteArray>()
            fileList.forEachIndexed { i, f ->
                currentCoroutineContext().ensureActive()
                val plain = repo.openFile(f.id)
                entries += BackupManifest.FileEntry(
                    id = f.id, caseId = f.caseID, name = f.name, kind = f.kind.raw, note = f.note, ocr = f.ocr,
                    favorite = f.favorite, plainBytes = plain.size.toLong(), sha256 = BackupArchive.sha256Hex(plain),
                )
                blobs += plain
                tracker.report(0.10 + 0.60 * (i + 1) / maxOf(fileList.size, 1))
            }
            val created = Instant.now().truncatedTo(ChronoUnit.SECONDS)
            val manifest = BackupManifest(
                formatVersion = BackupArchive.CURRENT_VERSION, createdAt = created, appVersion = appVersion, device = deviceName,
                cases = open.map { BackupManifest.CaseEntry(it.id, it.name, it.icon.raw, it.level.raw, it.favorite) },
                files = entries, skippedLockedCases = skipped,
            )
            withContext(Dispatchers.Default) {
                writer.append(BackupManifest.encode(manifest))
                blobs.forEachIndexed { i, b ->
                    currentCoroutineContext().ensureActive()
                    writer.append(b)
                    tracker.report(0.70 + 0.15 * (i + 1) / maxOf(blobs.size, 1))
                }
            }
            val archive = writer.data
            val sha = BackupArchive.sha256Hex(archive)
            val name = "loKEY-${fileStamp(created)}.$EXT"
            var summary = BackupSummary(
                id = "", destination = destination, createdAt = created, sizeBytes = archive.size.toLong(), deviceName = deviceName,
                appVersion = appVersion, formatVersion = BackupArchive.CURRENT_VERSION, remoteName = name, sha256 = sha,
            )
            currentCoroutineContext().ensureActive()
            when (destination) {
                BackupDestination.Phone -> {
                    withContext(Dispatchers.IO) { phone.write(name, archive) }
                    summary = summary.copy(id = "phone:$name")
                }
                BackupDestination.File -> summary = summary.copy(id = "file:$name", fileBytes = archive)
                BackupDestination.Server -> {
                    val info = BackupInfoDTO(UUID.randomUUID().toString(), created, archive.size.toLong(), sha, deviceName, appVersion, BackupArchive.CURRENT_VERSION)
                    try {
                        server.upload(info, archive, sha) { p -> tracker.report(0.85 + 0.15 * p) }
                    } catch (e: CancellationException) { throw e } catch (e: Exception) { throw BackupError.ServerUnavailable }
                    summary = summary.copy(id = "server:${info.id}", remoteName = info.id)
                }
            }
            tracker.report(1.0)
            settings.lastBackup = created
            return summary
        } catch (e: CancellationException) {
            throw e
        }
    }
    // endregion

    // region Список / удаление
    suspend fun listBackups(): List<BackupSummary> {
        if (isDecoy()) return emptyList()
        val out = ArrayList<BackupSummary>()
        runCatching { withContext(Dispatchers.IO) { phone.list() } }.getOrNull()?.filter { it.name.endsWith(".$EXT") }?.forEach {
            out += BackupSummary("phone:${it.name}", BackupDestination.Phone, it.modifiedAt, it.sizeBytes, deviceName, appVersion,
                BackupArchive.CURRENT_VERSION, it.name, null)
        }
        try { server.list() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }?.forEach {
            out += BackupSummary("server:${it.id}", BackupDestination.Server, it.createdAt, it.sizeBytes, it.deviceName, it.appVersion,
                it.formatVersion, it.id, it.sha256)
        }
        return out.sortedByDescending { it.createdAt }
    }

    suspend fun delete(s: BackupSummary) {
        if (isDecoy()) throw BackupError.Unavailable
        try {
            when (s.destination) {
                BackupDestination.Phone -> withContext(Dispatchers.IO) { phone.delete(s.remoteName) }
                BackupDestination.Server -> server.delete(s.remoteName)
                BackupDestination.File -> {}
            }
        } catch (e: CancellationException) { throw e } catch (e: BackupError) { throw e } catch (e: Exception) { throw map(e) }
    }
    // endregion

    // region Восстановление
    suspend fun restore(s: BackupSummary, passphrase: String, progress: (Double) -> Unit = {}): RestoreReport {
        if (isDecoy()) throw BackupError.Unavailable
        val data = try {
            when (s.destination) {
                BackupDestination.Phone -> withContext(Dispatchers.IO) { phone.read(s.remoteName) }
                BackupDestination.Server -> server.download(s.remoteName).also {
                    val expected = s.sha256
                    if (expected != null && BackupArchive.sha256Hex(it) != expected) throw BackupError.WrongPassphraseOrCorrupted
                }
                BackupDestination.File -> throw BackupError.NotABackup
            }
        } catch (e: CancellationException) { throw e } catch (e: BackupError) { throw e } catch (e: Exception) { throw map(e) }
        return restore(data, passphrase, progress)
    }

    suspend fun restore(archive: ByteArray, passphrase: String, progress: (Double) -> Unit = {}): RestoreReport {
        if (isDecoy()) throw BackupError.Unavailable
        val tracker = ProgressTracker(progress)
        tracker.report(0.02)
        val reader = withContext(Dispatchers.Default) { BackupArchive.Reader(archive, passphrase) }
        tracker.report(0.15)
        val manifest = BackupManifest.decode(reader.next()) ?: throw BackupError.WrongPassphraseOrCorrupted
        if (manifest.formatVersion > BackupArchive.CURRENT_VERSION) throw BackupError.UnsupportedVersion(manifest.formatVersion)

        var restoredCases = 0; var restoredFiles = 0
        val skippedFiles = ArrayList<String>(); val warnings = ArrayList<String>(); val newIds = ArrayList<String>()
        val map = HashMap<String, String>()
        for (c in manifest.cases) {
            currentCoroutineContext().ensureActive()
            try {
                val r = repo.createCase(c.name + " (из копии)", CaseIcon.fromRaw(c.icon) ?: CaseIcon.Document, SecurityLevel.fromRaw(c.level) ?: SecurityLevel.Standard)
                map[c.id] = r.vaultCase.id; newIds += r.vaultCase.id; restoredCases += 1
            } catch (e: CancellationException) { throw e } catch (e: Exception) { warnings += "Кейс не создан: ${c.name}" }
        }
        val total = maxOf(manifest.files.size, 1)
        manifest.files.forEachIndexed { i, f ->
            currentCoroutineContext().ensureActive()
            val plain = reader.next() // ошибка GCM = подмена/повреждение → прерываем
            try {
                val newCase = map[f.caseId]
                if (newCase == null) { skippedFiles += f.name }
                else if (BackupArchive.sha256Hex(plain) != f.sha256) {
                    skippedFiles += f.name; warnings += "Контрольная сумма не сошлась: ${f.name}"
                } else {
                    try {
                        repo.addFile(newCase, f.name, FileKind.fromRaw(f.kind) ?: FileKind.Other, plain, f.note, f.ocr)
                        restoredFiles += 1
                    } catch (e: CancellationException) { throw e } catch (e: Exception) { skippedFiles += f.name }
                }
            } finally { tracker.report(0.15 + 0.85 * (i + 1) / total) }
        }
        if (reader.hasMore) warnings += "В конце архива есть лишние данные"
        if (manifest.skippedLockedCases.isNotEmpty()) warnings += "Закрытые кейсы не вошли в копию"
        warnings += "Новые кейсы получили новые ключи: сохраните их заново"
        tracker.report(1.0)
        return RestoreReport(restoredCases, restoredFiles, manifest.skippedLockedCases, skippedFiles, warnings, newIds)
    }
    // endregion

    private fun map(e: Throwable): BackupError = when (e) {
        is BackupError -> e
        is APIError -> BackupError.ServerUnavailable
        else -> BackupError.Io("Не удалось выполнить операцию")
    }

    companion object {
        const val EXT = "lokeybackup"
        fun fileStamp(d: Instant): String {
            val f = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
            return f.format(java.util.Date.from(d)) + "-" + UUID.randomUUID().toString().take(4).lowercase()
        }
    }
}

/** Точка входа для UI/навигации: ленивая сборка из ServiceLocator. */
object BackupModule {
    /** Проверка режима приманки; подменяется при появлении `isDecoy` в репозитории/AppStore. */
    @Volatile var decoyCheck: suspend () -> Boolean = { false }

    private val mockServer by lazy { InMemoryBackupServer() }

    val service: BackupService by lazy {
        val ctx = ServiceLocator.appContext
        BackupService(
            repo = ServiceLocator.repository,
            server = ServiceLocator.apiClient?.let { ApiBackupServer(it) } ?: mockServer,
            phone = FileBackupStore(File(ctx.filesDir, "backups")),
            settings = PrefsBackupSettings(ctx),
            appVersion = BuildConfig.VERSION_NAME,
            isDecoy = { decoyCheck() },
        )
    }
}
