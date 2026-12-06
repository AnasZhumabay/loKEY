package com.anasjumabay.lokey.core.chat

import com.anasjumabay.lokey.core.crypto.CryptoService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

/** Зашифрованное локальное хранилище истории чатов (по одному блобу на собеседника). */
interface ChatHistoryStore {
    /** contactId -> открытый блоб. Нечитаемые файлы пропускаются. */
    suspend fun load(accountId: String): Map<String, ByteArray>
    suspend fun save(accountId: String, contactId: String, data: ByteArray)
    suspend fun delete(accountId: String, contactId: String)
    suspend fun wipe(accountId: String)
    /** Именованные зашифрованные блобы (вложения, очередь неотправленных). */
    suspend fun putBlob(accountId: String, name: String, data: ByteArray)
    suspend fun getBlob(accountId: String, name: String): ByteArray?
    suspend fun deleteBlob(accountId: String, name: String)
}

/**
 * Файлы в [dir] (noBackupFilesDir/chat), AES-256-GCM ключом устройства, AAD = "lokey.history|<accountId>".
 * Открытый текст файла: UInt32BE(len) || utf8(contactId) || data.
 */
class FileChatHistoryStore(private val dir: File, private val deviceKey: () -> ByteArray) : ChatHistoryStore {
    private fun prefix(accountId: String) = CryptoService.sha256Hex(accountId.toByteArray(Charsets.UTF_8)).take(16) + "_"
    private fun file(accountId: String, contactId: String) =
        File(dir, prefix(accountId) + CryptoService.sha256Hex(contactId.toByteArray(Charsets.UTF_8)).take(16) + ".chat")
    private fun aad(accountId: String) = "lokey.history|$accountId".toByteArray(Charsets.UTF_8)

    override suspend fun load(accountId: String): Map<String, ByteArray> = withContext(Dispatchers.IO) {
        val out = HashMap<String, ByteArray>()
        val p = prefix(accountId)
        val files = dir.listFiles { f -> f.name.startsWith(p) && f.name.endsWith(".chat") } ?: return@withContext out
        for (f in files) {
            try {
                val plain = ChatCrypto.gcmOpen(f.readBytes(), deviceKey(), aad(accountId))
                val n = ByteBuffer.wrap(plain, 0, 4).int
                val cid = String(plain, 4, n, Charsets.UTF_8)
                out[cid] = plain.copyOfRange(4 + n, plain.size)
            } catch (_: Exception) { /* повреждённый файл пропускаем */ }
        }
        out
    }

    override suspend fun save(accountId: String, contactId: String, data: ByteArray) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val cid = contactId.toByteArray(Charsets.UTF_8)
        val plain = ByteBuffer.allocate(4 + cid.size + data.size).putInt(cid.size).put(cid).put(data).array()
        val target = file(accountId, contactId)
        val tmp = File(dir, target.name + ".tmp")
        tmp.writeBytes(ChatCrypto.gcmSeal(plain, deviceKey(), aad(accountId)))
        if (!tmp.renameTo(target)) { target.delete(); tmp.renameTo(target) }
        Unit
    }

    override suspend fun delete(accountId: String, contactId: String) = withContext(Dispatchers.IO) {
        file(accountId, contactId).delete(); Unit
    }

    private fun blobFile(accountId: String, name: String) =
        File(dir, prefix(accountId) + "b_" + CryptoService.sha256Hex(name.toByteArray(Charsets.UTF_8)).take(24) + ".blob")
    private fun blobAad(accountId: String, name: String) = "lokey.history|$accountId|blob|$name".toByteArray(Charsets.UTF_8)

    override suspend fun putBlob(accountId: String, name: String, data: ByteArray) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val target = blobFile(accountId, name)
        val tmp = File(dir, target.name + ".tmp")
        tmp.writeBytes(ChatCrypto.gcmSeal(data, deviceKey(), blobAad(accountId, name)))
        if (!tmp.renameTo(target)) { target.delete(); tmp.renameTo(target) }
        Unit
    }

    override suspend fun getBlob(accountId: String, name: String): ByteArray? = withContext(Dispatchers.IO) {
        try { ChatCrypto.gcmOpen(blobFile(accountId, name).readBytes(), deviceKey(), blobAad(accountId, name)) } catch (_: Exception) { null }
    }

    override suspend fun deleteBlob(accountId: String, name: String) = withContext(Dispatchers.IO) { blobFile(accountId, name).delete(); Unit }

    override suspend fun wipe(accountId: String) = withContext(Dispatchers.IO) {
        val p = prefix(accountId)
        dir.listFiles { f -> f.name.startsWith(p) }?.forEach { it.delete() }
        Unit
    }
}

/** Только для тестов: история в памяти (без шифрования). */
class InMemoryChatHistoryStore : ChatHistoryStore {
    val files = HashMap<Pair<String, String>, ByteArray>()
    val blobs = HashMap<Pair<String, String>, ByteArray>()
    override suspend fun putBlob(accountId: String, name: String, data: ByteArray) { blobs[accountId to name] = data }
    override suspend fun getBlob(accountId: String, name: String) = blobs[accountId to name]
    override suspend fun deleteBlob(accountId: String, name: String) { blobs.remove(accountId to name) }
    override suspend fun load(accountId: String) = files.filterKeys { it.first == accountId }.mapKeys { it.key.second }
    override suspend fun save(accountId: String, contactId: String, data: ByteArray) { files[accountId to contactId] = data }
    override suspend fun delete(accountId: String, contactId: String) { files.remove(accountId to contactId) }
    override suspend fun wipe(accountId: String) { files.keys.removeAll { it.first == accountId } }
}
