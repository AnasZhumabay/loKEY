package com.anasjumabay.lokey.core.crypto

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class CryptoException(message: String) : Exception(message)

/**
 * Вся криптография приложения (байт-в-байт как iOS CryptoService):
 * AES-256-GCM combined (nonce12 || ciphertext || tag16, без AAD), HKDF-SHA256, SHA-256, PBKDF2-HMAC-SHA256.
 */
object CryptoService {
    val caseKeyInfo: ByteArray = "lokey.case.v1".toByteArray(Charsets.UTF_8)
    val checkPrefix: ByteArray = "lokey.check".toByteArray(Charsets.UTF_8)
    const val NONCE_SIZE = 12
    const val TAG_SIZE = 16
    const val SEAL_OVERHEAD = 28
    const val SALT_SIZE = 16
    const val DEFAULT_ROUNDS = 600_000

    private val rng = SecureRandom()

    fun randomBytes(count: Int): ByteArray = ByteArray(count).also { rng.nextBytes(it) }

    // region AES-256-GCM
    fun seal(plain: ByteArray, key: ByteArray): ByteArray = seal(plain, key, randomBytes(NONCE_SIZE))

    /** Тестовая перегрузка с явным nonce. */
    fun seal(plain: ByteArray, key: ByteArray, nonce: ByteArray): ByteArray {
        require(key.size == 32 && nonce.size == NONCE_SIZE)
        return try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_SIZE * 8, nonce))
            nonce + c.doFinal(plain)
        } catch (e: Exception) {
            throw CryptoException("sealFailed")
        }
    }

    fun open(combined: ByteArray, key: ByteArray): ByteArray {
        if (combined.size < SEAL_OVERHEAD) throw CryptoException("malformed")
        return try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(
                Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"),
                GCMParameterSpec(TAG_SIZE * 8, combined, 0, NONCE_SIZE),
            )
            c.doFinal(combined, NONCE_SIZE, combined.size - NONCE_SIZE)
        } catch (e: Exception) {
            throw CryptoException("authenticationFailed")
        }
    }
    // endregion

    // region Hash / HKDF / key check
    fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

    fun sha256Hex(data: ByteArray): String = hex(sha256(data))

    fun hex(b: ByteArray): String {
        val sb = StringBuilder(b.size * 2)
        for (x in b) { sb.append("0123456789abcdef"[(x.toInt() shr 4) and 15]); sb.append("0123456789abcdef"[x.toInt() and 15]) }
        return sb.toString()
    }

    fun fromHex(s: String): ByteArray = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(if (key.isEmpty()) ByteArray(32) else key, "HmacSHA256"))
        for (p in parts) mac.update(p)
        return mac.doFinal()
    }

    /** RFC 5869. Пустая соль = HMAC-ключ из 32 нулевых байт. */
    fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val prk = hmac(if (salt.isEmpty()) ByteArray(32) else salt, ikm)
        val out = ByteArray(length)
        var t = ByteArray(0)
        var pos = 0
        var i = 1
        while (pos < length) {
            t = hmac(prk, t, info, byteArrayOf(i.toByte()))
            val n = minOf(t.size, length - pos)
            System.arraycopy(t, 0, out, pos, n)
            pos += n; i++
        }
        return out
    }

    /** HKDF-SHA256 от 20-байтного секрета -> 32-байтный ключ кейса. */
    fun caseKey(secret: ByteArray): ByteArray = hkdfSha256(secret, ByteArray(0), caseKeyInfo, 32)

    /** SHA-256("lokey.check" || caseKey), hex. */
    fun keyCheck(caseKey: ByteArray): String = sha256Hex(checkPrefix + caseKey)
    // endregion

    // region PBKDF2 / wrap
    /** PBKDF2-HMAC-SHA256, 32 байта. Пароль — UTF-8 (реализация вручную, чтобы не зависеть от провайдера). */
    fun pbkdf2(password: ByteArray, salt: ByteArray, rounds: Int, length: Int = 32): ByteArray {
        require(password.isNotEmpty() && rounds > 0)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(password, "HmacSHA256"))
        val out = ByteArray(length)
        var block = 1
        var pos = 0
        val u = ByteArray(32)
        while (pos < length) {
            mac.update(salt)
            mac.update(ByteBuffer.allocate(4).putInt(block).array())
            mac.doFinal(u, 0)
            val t = u.copyOf()
            for (r in 1 until rounds) {
                mac.update(u)
                mac.doFinal(u, 0)
                for (k in 0 until 32) t[k] = (t[k].toInt() xor u[k].toInt()).toByte()
            }
            val n = minOf(32, length - pos)
            System.arraycopy(t, 0, out, pos, n)
            pos += n; block++
        }
        return out
    }

    fun pbkdf2(phrase: String, salt: ByteArray, rounds: Int): ByteArray =
        pbkdf2(phrase.toByteArray(Charsets.UTF_8), salt, rounds)

    /** salt(16) || rounds(UInt32 BE) || AES-GCM(KEK, secret). */
    fun wrapSecret(secret: ByteArray, words: List<String>, rounds: Int = DEFAULT_ROUNDS): ByteArray =
        wrapSecret(secret, words, rounds, randomBytes(SALT_SIZE), randomBytes(NONCE_SIZE))

    /** Тестовая перегрузка с явными salt и nonce. */
    fun wrapSecret(secret: ByteArray, words: List<String>, rounds: Int, salt: ByteArray, nonce: ByteArray): ByteArray {
        val kek = pbkdf2(RecoveryWords.phrase(words), salt, rounds)
        return salt + ByteBuffer.allocate(4).putInt(rounds).array() + seal(secret, kek, nonce)
    }

    fun unwrapSecret(wrapped: ByteArray, words: List<String>): ByteArray {
        if (wrapped.size <= 20 + SEAL_OVERHEAD) throw CryptoException("malformed")
        val salt = wrapped.copyOfRange(0, 16)
        val rounds = ByteBuffer.wrap(wrapped, 16, 4).int.toLong() and 0xFFFFFFFFL
        if (rounds !in 1_000L..5_000_000L) throw CryptoException("malformed")
        val kek = pbkdf2(RecoveryWords.phrase(words), salt, rounds.toInt())
        return open(wrapped.copyOfRange(20, wrapped.size), kek)
    }
    // endregion
}
