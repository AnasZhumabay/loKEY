package com.anasjumabay.lokey.core.chat

import com.anasjumabay.lokey.core.api.Base64Serializer
import com.anasjumabay.lokey.core.crypto.CryptoService
import kotlinx.serialization.Serializable
import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Сырая X25519-личность (32+32 байта). */
class ChatIdentity(val privateKey: ByteArray, val publicKey: ByteArray)

class ChatCryptoException(val kind: Failure) : Exception(kind.name) {
    enum class Failure { BadKey, Malformed, TooFarAhead, Replay, AuthFailed }
}

/** Состояние сессии одного собеседника. Индексы — UInt32 в Long. */
@Serializable
class ChatSessionState(
    @Serializable(with = Base64Serializer::class) var sendKey: ByteArray,
    var sendIndex: Long,
    @Serializable(with = Base64Serializer::class) var recvKey: ByteArray,
    var recvIndex: Long,
    val skipped: MutableMap<Long, @Serializable(with = Base64Serializer::class) ByteArray> = HashMap(),
) {
    fun copy() = ChatSessionState(sendKey.copyOf(), sendIndex, recvKey.copyOf(), recvIndex, HashMap(skipped.mapValues { it.value.copyOf() }))
}

/**
 * Байт-в-байт iOS ChatCrypto: статический X25519 + симметричное храповое колесо, AES-256-GCM с AAD.
 * Спецификация: docs/SPEC_CHAT_CRYPTO.md.
 */
object ChatCrypto {
    const val VERSION = 1
    const val MAX_SKIP = 200
    private val rng = SecureRandom()
    private val infoV1 = "lokey.chat.v1".toByteArray(Charsets.UTF_8)

    fun generateIdentity(): ChatIdentity {
        val priv = X25519PrivateKeyParameters(rng)
        return ChatIdentity(priv.encoded, priv.generatePublicKey().encoded)
    }

    fun identityFromPrivate(priv: ByteArray): ChatIdentity {
        if (priv.size != 32) throw ChatCryptoException(ChatCryptoException.Failure.BadKey)
        return ChatIdentity(priv.copyOf(), X25519PrivateKeyParameters(priv, 0).generatePublicKey().encoded)
    }

    /** Беззнаковое лексикографическое сравнение. */
    fun compareUnsigned(a: ByteArray, b: ByteArray): Int {
        val n = minOf(a.size, b.size)
        for (i in 0 until n) {
            val x = a[i].toInt() and 0xFF
            val y = b[i].toInt() and 0xFF
            if (x != y) return x - y
        }
        return a.size - b.size
    }

    private fun dh(myPriv: ByteArray, theirPub: ByteArray): ByteArray {
        if (theirPub.size != 32 || myPriv.size != 32) throw ChatCryptoException(ChatCryptoException.Failure.BadKey)
        return try {
            val agr = X25519Agreement()
            agr.init(X25519PrivateKeyParameters(myPriv, 0))
            val out = ByteArray(agr.agreementSize)
            agr.calculateAgreement(X25519PublicKeyParameters(theirPub, 0), out, 0)
            out
        } catch (e: Exception) {
            throw ChatCryptoException(ChatCryptoException.Failure.BadKey)   // в т.ч. нулевой общий секрет
        }
    }

    fun makeSession(mine: ChatIdentity, theirPublic: ByteArray): ChatSessionState {
        val secret = dh(mine.privateKey, theirPublic)
        val myPub = mine.publicKey
        val iAmLow = compareUnsigned(myPub, theirPublic) < 0
        val (lo, hi) = if (iAmLow) myPub to theirPublic else theirPublic to myPub
        val salt = CryptoService.sha256(lo + hi)
        val okm = CryptoService.hkdfSha256(secret, salt, infoV1, 64)
        val first = okm.copyOfRange(0, 32)
        val second = okm.copyOfRange(32, 64)
        return ChatSessionState(
            sendKey = if (iAmLow) first else second, sendIndex = 0,
            recvKey = if (iAmLow) second else first, recvIndex = 0,
        )
    }

    private fun hmac(key: ByteArray, byte: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(byteArrayOf(byte.toByte()))
    }

    private fun aad(from: String, to: String, n: Long): ByteArray {
        val f = from.toByteArray(Charsets.UTF_8)
        val t = to.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(f.size + 1 + t.size + 1 + 4).put(f).put(0).put(t).put(0).putInt(n.toInt()).array()
    }

    internal fun gcmSeal(plain: ByteArray, key: ByteArray, ad: ByteArray): ByteArray {
        val nonce = ByteArray(12).also { rng.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        c.updateAAD(ad)
        return nonce + c.doFinal(plain)
    }

    internal fun gcmOpen(body: ByteArray, key: ByteArray, ad: ByteArray): ByteArray = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, body, 0, 12))
        c.updateAAD(ad)
        c.doFinal(body, 12, body.size - 12)
    } catch (e: Exception) {
        throw ChatCryptoException(ChatCryptoException.Failure.AuthFailed)
    }

    /** blob = UInt32BE(n) || AES-GCM-combined. Меняет [state] (ключ потрачен). */
    fun seal(plain: ByteArray, state: ChatSessionState, from: String, to: String): ByteArray {
        val n = state.sendIndex
        val mk = hmac(state.sendKey, 0x01)
        val next = hmac(state.sendKey, 0x02)
        val box = gcmSeal(plain, mk, aad(from, to, n))
        state.sendKey = next
        state.sendIndex = (n + 1) and 0xFFFFFFFFL
        return ByteBuffer.allocate(4 + box.size).putInt(n.toInt()).put(box).array()
    }

    /** Состояние меняется только после успешной расшифровки. */
    fun open(data: ByteArray, state: ChatSessionState, from: String, to: String): ByteArray {
        if (data.size <= 4 + 28) throw ChatCryptoException(ChatCryptoException.Failure.Malformed)
        val n = ByteBuffer.wrap(data, 0, 4).int.toLong() and 0xFFFFFFFFL
        val body = data.copyOfRange(4, data.size)
        val ad = aad(from, to, n)
        state.skipped[n]?.let { key ->
            val plain = gcmOpen(body, key, ad)
            state.skipped.remove(n)
            return plain
        }
        if (n < state.recvIndex) throw ChatCryptoException(ChatCryptoException.Failure.Replay)
        if (n - state.recvIndex > MAX_SKIP) throw ChatCryptoException(ChatCryptoException.Failure.TooFarAhead)
        var ck = state.recvKey
        var idx = state.recvIndex
        val newSkipped = HashMap<Long, ByteArray>()
        while (idx < n) {
            newSkipped[idx] = hmac(ck, 0x01)
            ck = hmac(ck, 0x02)
            idx++
        }
        val mk = hmac(ck, 0x01)
        val next = hmac(ck, 0x02)
        val plain = gcmOpen(body, mk, ad)
        state.recvKey = next
        state.recvIndex = (n + 1) and 0xFFFFFFFFL
        state.skipped.putAll(newSkipped)
        if (state.skipped.size > MAX_SKIP * 2) {
            val drop = state.skipped.size - MAX_SKIP
            state.skipped.keys.sorted().take(drop).forEach { state.skipped.remove(it) }
        }
        return plain
    }

    /** 60 цифр кода безопасности (12 групп по 5), одинаков у обоих собеседников. */
    fun safetyNumber(a: ByteArray, b: ByteArray): String {
        val (lo, hi) = if (compareUnsigned(a, b) < 0) a to b else b to a
        val d1 = CryptoService.sha256("lokey.safety.v1".toByteArray(Charsets.UTF_8) + lo + hi)
        val digest = d1 + CryptoService.sha256(d1)
        val sb = StringBuilder()
        for (g in 0 until 12) {
            var chunk = 0L
            for (i in 0 until 5) chunk = (chunk shl 8) or (digest[g * 5 + i].toLong() and 0xFF)
            sb.append(String.format(java.util.Locale.ROOT, "%05d", chunk % 100_000))
            if (g < 11) sb.append(if (g % 4 == 3) "\n" else " ")
        }
        return sb.toString()
    }
}
