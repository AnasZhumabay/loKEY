package com.anasjumabay.lokey.core.crypto

import com.anasjumabay.lokey.domain.VaultError
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Секрет кейса: 20 случайных байт, показывается как Crockford Base32 (32 символа) 4-4-4-4-4-4-4-4. */
object KeyFormat {
    const val SECRET_LENGTH = 20
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    fun generateSecret(): ByteArray = CryptoService.randomBytes(SECRET_LENGTH)

    fun format(secret: ByteArray): String {
        val out = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in secret) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF); bits += 8
            while (bits >= 5) { bits -= 5; out.append(ALPHABET[(buffer shr bits) and 31]) }
            buffer = buffer and ((1 shl bits) - 1)
        }
        if (bits > 0) out.append(ALPHABET[(buffer shl (5 - bits)) and 31])
        return out.chunked(4).joinToString("-")
    }

    /** Терпимый разбор: регистр, пробелы, дефисы; O->0, I/L->1. Бросает [VaultError.InvalidKeyFormat]. */
    fun parse(string: String): ByteArray {
        val cleaned = string.uppercase().filter { !it.isWhitespace() && it != '-' }
            .map { c -> if (c == 'O') '0' else if (c == 'I' || c == 'L') '1' else c }
        if (cleaned.size != 32) throw VaultError.InvalidKeyFormat
        val bytes = ArrayList<Byte>()
        var buffer = 0
        var bits = 0
        for (c in cleaned) {
            val v = ALPHABET.indexOf(c)
            if (v < 0) throw VaultError.InvalidKeyFormat
            buffer = (buffer shl 5) or v; bits += 5
            if (bits >= 8) { bits -= 8; bytes.add(((buffer shr bits) and 255).toByte()); buffer = buffer and ((1 shl bits) - 1) }
        }
        if (bytes.size != SECRET_LENGTH) throw VaultError.InvalidKeyFormat
        return bytes.toByteArray()
    }

    /** `{"case":"…","key":"…","v":1}` — ключи по алфавиту, без пробелов. */
    fun keyFileData(caseID: String, secret: ByteArray): ByteArray {
        val obj = JsonObject(
            mapOf("case" to JsonPrimitive(caseID), "key" to JsonPrimitive(format(secret)), "v" to JsonPrimitive(1)),
        )
        return obj.toString().toByteArray(Charsets.UTF_8)
    }

    data class KeyFileContent(val caseID: String, val secret: ByteArray)

    fun parseKeyFile(data: ByteArray): KeyFileContent {
        val obj = try {
            Json.parseToJsonElement(String(data, Charsets.UTF_8)).jsonObject
        } catch (e: Exception) {
            throw VaultError.InvalidKeyFormat
        }
        val v = obj["v"]?.jsonPrimitive?.intOrNull
        val case = obj["case"]?.jsonPrimitive?.contentOrNull
        val key = obj["key"]?.jsonPrimitive?.contentOrNull
        if (v != 1 || case == null || key == null) throw VaultError.InvalidKeyFormat
        return KeyFileContent(case, parse(key))
    }

    fun keyFileName(caseName: String): String {
        val slug = StringBuilder()
        var i = 0
        while (i < caseName.length) {
            val cp = caseName.codePointAt(i)
            i += Character.charCount(cp)
            val keep = Character.isLetter(cp) || when (Character.getType(cp).toByte()) {
                Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER,
                Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
                else -> false
            }
            if (keep) slug.appendCodePoint(cp) else slug.append('-')
        }
        return "loKEY-${if (slug.isEmpty()) "key" else slug}.key"
    }
}
