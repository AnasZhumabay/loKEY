package com.anasjumabay.lokey.core.reminders

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

interface ReminderStore {
    suspend fun load(): List<DocumentReminder>
    suspend fun save(items: List<DocumentReminder>)
}

class InMemoryReminderStore(private var items: List<DocumentReminder> = emptyList()) : ReminderStore {
    override suspend fun load() = items
    override suspend fun save(items: List<DocumentReminder>) { this.items = items }
}

/**
 * В напоминаниях есть имена файлов и кейсов, поэтому на диске только AES-256-GCM
 * (ключ — [key], в приложении SecureStore "reminders.key"), AAD = "lokey.reminders.v1".
 * Формат файла: nonce(12) || ciphertext||tag.
 */
class EncryptedReminderStore(private val file: File, private val key: () -> ByteArray) : ReminderStore {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(DocumentReminder.serializer())

    override suspend fun load(): List<DocumentReminder> = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext emptyList()
        val body = file.readBytes()
        json.decodeFromString(serializer, String(open(body), Charsets.UTF_8))
    }

    override suspend fun save(items: List<DocumentReminder>) = withContext(Dispatchers.IO) {
        file.parentFile?.mkdirs()
        val sealed = seal(json.encodeToString(serializer, items).toByteArray(Charsets.UTF_8))
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeBytes(sealed)
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        Unit
    }

    private fun seal(plain: ByteArray): ByteArray {
        val nonce = ByteArray(12).also { rng.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key(), "AES"), GCMParameterSpec(128, nonce))
        c.updateAAD(AAD)
        return nonce + c.doFinal(plain)
    }

    private fun open(body: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key(), "AES"), GCMParameterSpec(128, body, 0, 12))
        c.updateAAD(AAD)
        return c.doFinal(body, 12, body.size - 12)
    }

    companion object {
        val AAD = "lokey.reminders.v1".toByteArray(Charsets.UTF_8)
        private val rng = SecureRandom()
    }
}
