package com.anasjumabay.lokey.core

import com.anasjumabay.lokey.core.api.CaseHeader
import com.anasjumabay.lokey.core.api.FileMetadata
import com.anasjumabay.lokey.core.crypto.CryptoException
import com.anasjumabay.lokey.core.crypto.CryptoService
import com.anasjumabay.lokey.core.crypto.KeyFormat
import com.anasjumabay.lokey.core.crypto.RecoveryWords
import com.anasjumabay.lokey.domain.CaseIcon
import com.anasjumabay.lokey.domain.FileKind
import com.anasjumabay.lokey.domain.SecurityLevel
import com.anasjumabay.lokey.domain.VaultError
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CryptoVectorsTest {
    private val v = Json.parseToJsonElement(
        javaClass.classLoader!!.getResourceAsStream("ios_vectors.json")!!.readBytes().toString(Charsets.UTF_8),
    ).jsonObject

    private fun s(k: String) = v[k]!!.jsonPrimitive.content
    private fun h(k: String) = CryptoService.fromHex(s(k))

    private val secret get() = h("secret_hex")
    private val words get() = v["words"]!!.jsonArray.map { it.jsonPrimitive.content }
    private val plain get() = s("plain_utf8").toByteArray(Charsets.UTF_8)

    @Test fun caseKeyAndCheck() {
        val key = CryptoService.caseKey(secret)
        assertEquals(s("case_key_hex"), CryptoService.hex(key))
        assertEquals(s("key_check"), CryptoService.keyCheck(key))
    }

    @Test fun keyStringAndParse() {
        assertEquals(s("key_string"), KeyFormat.format(secret))
        assertArrayEquals(secret, KeyFormat.parse(s("key_string")))
        // регистр, пробелы, дефисы
        assertArrayEquals(secret, KeyFormat.parse(s("key_string").lowercase().replace("-", " ")))
        assertArrayEquals(secret, KeyFormat.parse("  " + s("key_string").replace("-", "") + "\n"))
        // O -> 0, I -> 1, L -> 1: в строке ключа 0 и 1 заменяем на O, I и L
        val mangled = s("key_string").replace('0', 'O').replace('1', 'I')
        assertArrayEquals(secret, KeyFormat.parse(mangled))
        assertArrayEquals(secret, KeyFormat.parse(s("key_string").replace('1', 'L')))
        // round-trip случайного секрета
        val r = KeyFormat.generateSecret()
        assertArrayEquals(r, KeyFormat.parse(KeyFormat.format(r)))
        assertEquals(39, KeyFormat.format(r).length)
    }

    @Test fun invalidKeys() {
        assertThrows(VaultError.InvalidKeyFormat::class.java) { KeyFormat.parse("ABCD") }
        assertThrows(VaultError.InvalidKeyFormat::class.java) { KeyFormat.parse(s("key_string").dropLast(1) + "U") }
    }

    @Test fun keyFileAndName() {
        val caseId = "3f2c9a1e-0000-4000-8000-000000000001"
        val data = KeyFormat.keyFileData(caseId, secret)
        assertEquals(s("key_file_json"), data.toString(Charsets.UTF_8))
        val parsed = KeyFormat.parseKeyFile(data)
        assertEquals(caseId, parsed.caseID)
        assertArrayEquals(secret, parsed.secret)
        assertEquals(s("key_file_name_cyr"), KeyFormat.keyFileName("Мои документы 2026!"))
        assertEquals("loKEY-key.key", KeyFormat.keyFileName(""))
        assertThrows(VaultError.InvalidKeyFormat::class.java) {
            KeyFormat.parseKeyFile("""{"case":"x","key":"${s("key_string")}","v":2}""".toByteArray())
        }
    }

    @Test fun normalizedWords() {
        assertEquals(s("words_normalized_joined"), RecoveryWords.normalize(words).joinToString(" "))
        assertEquals(256, RecoveryWords.list.size)
        assertEquals(256, RecoveryWords.list.toSet().size)
        assertEquals(12, RecoveryWords.generate().size)
    }

    @Test fun kekAndWrap() {
        val salt = h("pbkdf2_salt_hex")
        val rounds = v["pbkdf2_rounds"]!!.jsonPrimitive.content.toInt()
        val kek = CryptoService.pbkdf2(RecoveryWords.phrase(words), salt, rounds)
        assertEquals(s("kek_hex"), CryptoService.hex(kek))

        val wrapped = CryptoService.wrapSecret(secret, words, rounds, salt, h("gcm_nonce_hex"))
        assertEquals(s("wrapped_fixed_hex"), CryptoService.hex(wrapped))
        assertEquals(68, wrapped.size)

        assertArrayEquals(secret, CryptoService.unwrapSecret(h("wrapped_fixed_hex"), words))
        assertArrayEquals(secret, CryptoService.unwrapSecret(h("wrapped_random_hex"), words))
        // ввод другого регистра/ё тоже подходит
        assertArrayEquals(secret, CryptoService.unwrapSecret(h("wrapped_random_hex"), listOf(words.joinToString("  ").uppercase())))
        assertThrows(CryptoException::class.java) { CryptoService.unwrapSecret(h("wrapped_random_hex"), words.reversed()) }

        val fresh = CryptoService.wrapSecret(secret, words, 1000)
        assertArrayEquals(secret, CryptoService.unwrapSecret(fresh, words))
    }

    @Test fun fileBlobs() {
        val key = CryptoService.caseKey(secret)
        val fixed = CryptoService.seal(plain, key, h("gcm_nonce_hex"))
        assertEquals(s("file_blob_fixed_hex"), CryptoService.hex(fixed))
        assertEquals(s("ciphertext_sha256_fixed"), CryptoService.sha256Hex(fixed))
        assertArrayEquals(plain, CryptoService.open(h("file_blob_random_hex"), key))
        assertArrayEquals(plain, CryptoService.open(fixed, key))
        val rnd = CryptoService.seal(plain, key)
        assertEquals(plain.size + 28, rnd.size)
        assertArrayEquals(plain, CryptoService.open(rnd, key))
        val tampered = fixed.copyOf().also { it[20] = (it[20].toInt() xor 1).toByte() }
        assertThrows(CryptoException::class.java) { CryptoService.open(tampered, key) }
    }

    @Test fun sealedJson() {
        val key = CryptoService.caseKey(secret)
        val header = CaseHeader("Документы", CaseIcon.Document, SecurityLevel.Critical, true, CryptoService.keyCheck(key))
        assertEquals(s("case_header_json"), header.toSortedJson())
        assertEquals(header, CaseHeader.fromJson(s("case_header_json")))

        val meta = FileMetadata(
            name = "Паспорт.pdf", kind = FileKind.Pdf, plainBytes = 14, note = null, favorite = false, offline = true,
            contentSha256 = CryptoService.sha256Hex(plain),
        )
        assertEquals(s("file_metadata_json"), meta.toSortedJson())
        assertEquals(meta, FileMetadata.fromJson(s("file_metadata_json")))
        val withNote = meta.copy(note = "n", ocrText = "t")
        assertEquals(withNote, FileMetadata.fromJson(withNote.toSortedJson()))
        assertEquals(
            """{"content_sha256":"${meta.contentSha256}","favorite":false,"kind":"pdf","name":"Паспорт.pdf","note":"n","ocr_text":"t","offline":true,"plain_bytes":14}""",
            withNote.toSortedJson(),
        )
    }
}
