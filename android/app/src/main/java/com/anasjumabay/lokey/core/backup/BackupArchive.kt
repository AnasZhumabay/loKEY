package com.anasjumabay.lokey.core.backup

import com.anasjumabay.lokey.core.api.InstantSerializer
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Ошибки бэкапа; тексты — как iOS Domain/Backup.swift (BackupError.message). */
sealed class BackupError(override val message: String) : Exception(message) {
    data object WeakPassphrase : BackupError("Фраза слишком короткая: нужно не менее 10 символов")
    data object ServerUnavailable : BackupError("Сервер резервных копий недоступен")
    data object WrongPassphraseOrCorrupted : BackupError("Неверная фраза или файл повреждён")
    data class UnsupportedVersion(val version: Int) : BackupError("Эта копия создана более новой версией (формат $version)")
    data object NotABackup : BackupError("Это не файл резервной копии loKEY")
    data object NothingToBackUp : BackupError("Нет открытых кейсов: откройте хотя бы один")
    data object Cancelled : BackupError("Отменено")
    data object Unavailable : BackupError("Недоступно")
    data class Io(val text: String) : BackupError(text)
}

@Serializable
data class BackupManifest(
    val formatVersion: Int,
    @Serializable(with = InstantSerializer::class) val createdAt: Instant,
    val appVersion: String,
    val device: String,
    val cases: List<CaseEntry>,
    val files: List<FileEntry>,
    val skippedLockedCases: List<String>,
) {
    @Serializable
    data class CaseEntry(val id: String, val name: String, val icon: String, val level: String, val favorite: Boolean)

    @Serializable
    data class FileEntry(
        val id: String, val caseId: String, val name: String, val kind: String,
        val note: String? = null, val ocr: String? = null, val favorite: Boolean,
        val plainBytes: Long, val sha256: String,
    )

    companion object {
        @OptIn(ExperimentalSerializationApi::class)
        val codec: Json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }
        fun encode(m: BackupManifest): ByteArray = codec.encodeToString(serializer(), m).toByteArray(Charsets.UTF_8)
        fun decode(b: ByteArray): BackupManifest? =
            runCatching { codec.decodeFromString(serializer(), String(b, Charsets.UTF_8)) }.getOrNull()
    }
}

/**
 * Формат .lokeybackup v1 (байт-в-байт как iOS BackupArchive):
 * header 27 = "LKBK" | u16 version | u8 kdf=1 | u32 rounds | salt16 (он же AAD);
 * записи: u32 длина + AES-GCM combined (nonce12||ct||tag16), AAD = header || u32 индекс.
 */
object BackupArchive {
    val magic = "LKBK".toByteArray(Charsets.US_ASCII)
    const val CURRENT_VERSION = 1
    const val SALT_LENGTH = 16
    const val HEADER_LENGTH = 4 + 2 + 1 + 4 + 16
    const val MINIMUM_ROUNDS = 600_000
    const val MAX_RECORD = 512 * 1024 * 1024
    private val rng = SecureRandom()

    class Header(val version: Int, val rounds: Int, val salt: ByteArray) {
        val bytes: ByteArray get() {
            val b = ByteBuffer.allocate(HEADER_LENGTH)
            b.put(magic); b.put((version shr 8).toByte()); b.put((version and 0xff).toByte())
            b.put(1); b.putInt(rounds); b.put(salt)
            return b.array()
        }
    }

    fun be32(v: Long): ByteArray = ByteBuffer.allocate(4).putInt(v.toInt()).array()

    fun parseHeader(data: ByteArray): Header {
        if (data.size < HEADER_LENGTH || !data.copyOfRange(0, 4).contentEquals(magic)) throw BackupError.NotABackup
        val version = (data[4].toInt() and 0xff) shl 8 or (data[5].toInt() and 0xff)
        if (version < 1) throw BackupError.NotABackup
        if (version > CURRENT_VERSION) throw BackupError.UnsupportedVersion(version)
        if (data[6].toInt() != 1) throw BackupError.NotABackup
        val rounds = ByteBuffer.wrap(data, 7, 4).int
        if (rounds < 1 || rounds > 10_000_000) throw BackupError.NotABackup
        return Header(version, rounds, data.copyOfRange(11, 27))
    }

    fun deriveKey(passphrase: String, salt: ByteArray, rounds: Int): ByteArray {
        val nfc = java.text.Normalizer.normalize(passphrase, java.text.Normalizer.Form.NFC)
        val spec = PBEKeySpec(nfc.toCharArray(), salt, rounds, 256)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } catch (e: Exception) {
            throw BackupError.Io("kdf")
        } finally {
            spec.clearPassword()
        }
    }

    fun aad(header: ByteArray, index: Int): ByteArray = header + be32(index.toLong())

    fun sha256Hex(d: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(d).joinToString("") { "%02x".format(it) }

    /** Накопитель архива: добавляет записи по одной. */
    class Writer(passphrase: String, rounds: Int, salt: ByteArray = ByteArray(SALT_LENGTH).also { rng.nextBytes(it) }) {
        val header = Header(CURRENT_VERSION, rounds, salt)
        private val headerBytes = header.bytes
        private val key = deriveKey(passphrase, salt, rounds)
        private val out = java.io.ByteArrayOutputStream().also { it.write(headerBytes) }
        var count = 0; private set

        fun append(plain: ByteArray) {
            val nonce = ByteArray(12).also { rng.nextBytes(it) }
            val combined = try {
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
                c.updateAAD(aad(headerBytes, count))
                nonce + c.doFinal(plain)
            } catch (e: Exception) { throw BackupError.Io("seal") }
            out.write(be32(combined.size.toLong())); out.write(combined)
            count += 1
        }

        val data: ByteArray get() = out.toByteArray()
    }

    class Reader(private val data: ByteArray, passphrase: String) {
        val header = parseHeader(data)
        private val headerBytes = data.copyOfRange(0, HEADER_LENGTH)
        private val key = deriveKey(passphrase, header.salt, header.rounds)
        private var offset = HEADER_LENGTH
        var index = 0; private set

        val hasMore: Boolean get() = offset < data.size

        fun next(): ByteArray {
            if (offset + 4 > data.size) throw BackupError.WrongPassphraseOrCorrupted
            val len = ByteBuffer.wrap(data, offset, 4).int.toLong() and 0xffffffffL
            offset += 4
            if (len <= 0 || len > MAX_RECORD || offset + len > data.size || len < 28) throw BackupError.WrongPassphraseOrCorrupted
            val n = len.toInt()
            val plain = try {
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, data, offset, 12))
                c.updateAAD(aad(headerBytes, index))
                c.doFinal(data, offset + 12, n - 12)
            } catch (e: Exception) { throw BackupError.WrongPassphraseOrCorrupted }
            offset += n
            index += 1
            return plain
        }
    }
}

/** Оценка надёжности фразы 0…4 (порт iOS SecurityRules.passphraseStrength; Character = графемный кластер). */
object PassphraseRules {
    fun graphemes(s: String): List<String> {
        val it = java.text.BreakIterator.getCharacterInstance()
        it.setText(s)
        val out = ArrayList<String>()
        var start = it.first()
        var end = it.next()
        while (end != java.text.BreakIterator.DONE) { out.add(s.substring(start, end)); start = end; end = it.next() }
        return out
    }

    fun length(s: String): Int = graphemes(s).size

    private fun isNumber(c: Int) = Character.getType(c).let {
        it == Character.DECIMAL_DIGIT_NUMBER.toInt() || it == Character.LETTER_NUMBER.toInt() || it == Character.OTHER_NUMBER.toInt()
    }

    fun strength(s: String): Int {
        val g = graphemes(s)
        val n = g.size
        var score = 0
        if (n >= 10) score += 1
        if (n >= 14) score += 1
        val cps = g.map { it.codePointAt(0) }
        val classes = listOf(
            cps.any { Character.isLowerCase(it) }, cps.any { Character.isUpperCase(it) },
            cps.any { isNumber(it) }, cps.any { !Character.isLetter(it) && !isNumber(it) },
        ).count { it }
        if (classes >= 3) score += 1
        if (n >= 18 || (n >= 14 && classes >= 3)) score += 1
        if (g.toSet().size < maxOf(4, n / 3)) score = minOf(score, 1)
        return minOf(score, 4)
    }
}
