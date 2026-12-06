package com.anasjumabay.lokey.core.chat

import com.anasjumabay.lokey.core.api.Base64Serializer
import com.anasjumabay.lokey.core.api.InstantSerializer
import com.anasjumabay.lokey.core.api.formatInstant
import com.anasjumabay.lokey.core.crypto.CryptoService
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.util.Base64

/** Число секунд: целое пишется без дробной части (как Swift JSONEncoder), читается и 30, и 30.0. */
object TtlSerializer : KSerializer<Double> {
    override val descriptor = PrimitiveSerialDescriptor("Ttl", PrimitiveKind.DOUBLE)
    override fun serialize(encoder: Encoder, value: Double) {
        val prim = if (value.isFinite() && value == Math.rint(value) && Math.abs(value) < 1e15) JsonPrimitive(value.toLong()) else JsonPrimitive(value)
        if (encoder is JsonEncoder) encoder.encodeJsonElement(prim) else encoder.encodeDouble(value)
    }
    override fun deserialize(decoder: Decoder): Double =
        if (decoder is JsonDecoder) decoder.decodeJsonElement().let { (it as? JsonPrimitive)?.content?.toDoubleOrNull() ?: 0.0 } else decoder.decodeDouble()
}

/** Открытое содержимое конверта (до шифрования / после расшифровки). Ключи JSON — как у iOS ChatPayload. */
@Serializable
data class ChatPayload(
    val v: Int = 1,
    val t: String = "",
    @Serializable(with = TtlSerializer::class) val ttl: Double? = null,
    val an: String? = null,
    @Serializable(with = Base64Serializer::class) val ad: ByteArray? = null,
    /** null | "edit" | "del" | "react" | "theme" | "ttl" */
    val k: String? = null,
    val r: String? = null,
    val rp: String? = null,
    val rt: String? = null,
    val e: String? = null,
    val s: String? = null,
    val th: String? = null,
    val nf: Boolean? = null,
) {
    fun toJson(): String = codec.encodeToString(serializer(), this)
    fun toBytes(): ByteArray = toJson().toByteArray(Charsets.UTF_8)

    companion object {
        @OptIn(ExperimentalSerializationApi::class)
        val codec: Json = Json { explicitNulls = false; encodeDefaults = true; ignoreUnknownKeys = true; isLenient = true }

        fun fromJson(s: String): ChatPayload = codec.decodeFromString(serializer(), s)
        fun fromBytes(b: ByteArray): ChatPayload = fromJson(String(b, Charsets.UTF_8))
    }
}

/** base64url без паддинга и разбор/сборка URL в точности как Foundation URLComponents. */
internal object ChatUrl {
    private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
    /** Разрешено в значении query-параметра: unreserved + sub-delims и ':@/?', кроме разделителей '&', '=', '+', '#'. */
    private const val QUERY_OK = UNRESERVED + "!\$'()*,;:@/?"

    fun pct(s: String): String {
        val sb = StringBuilder()
        for (b in s.toByteArray(Charsets.UTF_8)) {
            val c = (b.toInt() and 0xFF).toChar()
            if (b >= 0 && QUERY_OK.indexOf(c) >= 0) sb.append(c)
            else { sb.append('%'); sb.append("0123456789ABCDEF"[(b.toInt() shr 4) and 15]); sb.append("0123456789ABCDEF"[b.toInt() and 15]) }
        }
        return sb.toString()
    }

    fun unpct(s: String): String? {
        val out = java.io.ByteArrayOutputStream()
        var i = 0
        val src = s.toByteArray(Charsets.UTF_8)
        while (i < src.size) {
            val b = src[i].toInt()
            if (b == '%'.code) {
                if (i + 2 >= src.size) return null
                val h = Character.digit(src[i + 1].toInt().toChar(), 16)
                val l = Character.digit(src[i + 2].toInt().toChar(), 16)
                if (h < 0 || l < 0) return null
                out.write(h * 16 + l); i += 3
            } else { out.write(b); i++ }
        }
        return try {
            Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(out.toByteArray())).toString()
        } catch (e: Exception) { null }
    }

    fun build(host: String, items: List<Pair<String, String>>): String =
        "lokey://$host?" + items.joinToString("&") { "${it.first}=${pct(it.second)}" }

    /** (host, items) если схема lokey; иначе null. */
    fun parse(raw: String): Pair<String, List<Pair<String, String>>>? {
        val s = raw.trim()
        if (!s.startsWith("lokey://")) return null
        var rest = s.substring("lokey://".length)
        rest.indexOf('#').let { if (it >= 0) rest = rest.substring(0, it) }
        val q = rest.indexOf('?')
        val hostPart = if (q >= 0) rest.substring(0, q) else rest
        val query = if (q >= 0) rest.substring(q + 1) else ""
        val host = hostPart.substringBefore('/')
        val items = ArrayList<Pair<String, String>>()
        if (query.isNotEmpty()) for (part in query.split("&")) {
            if (part.isEmpty()) continue
            val eq = part.indexOf('=')
            val name = unpct(if (eq >= 0) part.substring(0, eq) else part) ?: return null
            val value = if (eq >= 0) unpct(part.substring(eq + 1)) ?: return null else ""
            items.add(name to value)
        }
        return host to items
    }

    fun b64url(d: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(d)

    fun fromB64url(s: String): ByteArray? = try {
        var t = s.replace('-', '+').replace('_', '/')
        while (t.length % 4 != 0) t += "="
        Base64.getDecoder().decode(t)
    } catch (e: Exception) { null }
}

object ChatInviteCodec {
    class Parsed(val id: String, val username: String, val key: ByteArray)

    fun encode(id: String, username: String, key: ByteArray): String =
        ChatUrl.build("add", listOf("id" to id, "u" to username, "k" to ChatUrl.b64url(key)))

    fun decode(s: String): Parsed? {
        val (host, items) = ChatUrl.parse(s) ?: return null
        if (host != "add") return null
        val id = items.firstOrNull { it.first == "id" }?.second?.takeIf { it.isNotEmpty() } ?: return null
        val u = items.firstOrNull { it.first == "u" }?.second ?: return null
        val k = items.firstOrNull { it.first == "k" }?.second ?: return null
        val key = ChatUrl.fromB64url(k)?.takeIf { it.size == 32 } ?: return null
        return Parsed(id, u, key)
    }
}

object ChatVerifyCodec {
    data class Parsed(val a: String, val b: String, val h: String)
    enum class Result { match, mismatch, wrongContact }

    fun hash(safetyNumber: String): String {
        val digits = safetyNumber.filter { it.isDigit() }
        return ChatUrl.b64url(CryptoService.sha256(("lokey.verify.v1|" + digits).toByteArray(Charsets.UTF_8)))
    }

    fun encode(myID: String, theirID: String, safetyNumber: String): String =
        ChatUrl.build("verify", listOf("a" to myID, "b" to theirID, "h" to hash(safetyNumber)))

    fun decode(s: String): Parsed? {
        val (host, items) = ChatUrl.parse(s) ?: return null
        if (host != "verify") return null
        fun get(n: String) = items.firstOrNull { it.first == n }?.second?.takeIf { it.isNotEmpty() }
        return Parsed(get("a") ?: return null, get("b") ?: return null, get("h") ?: return null)
    }

    /** Сканируем QR собеседника: у него a = его id, b = мой id. */
    fun compare(scanned: Parsed, myID: String, theirID: String, safetyNumber: String): Result {
        if (scanned.a != theirID || scanned.b != myID) return Result.wrongContact
        return if (scanned.h == hash(safetyNumber)) Result.match else Result.mismatch
    }
}

// region DTO (wire)
@Serializable
data class ChatUserDTO(val id: String, val username: String, @Serializable(with = Base64Serializer::class) val identityKey: ByteArray)

@Serializable
data class ChatIdentityRequest(@Serializable(with = Base64Serializer::class) val publicKey: ByteArray)

@Serializable
data class ChatEnvelopeDTO(
    val id: String,
    val senderId: String,
    val recipientId: String,
    val version: Int,
    @Serializable(with = Base64Serializer::class) val ciphertext: ByteArray,
    @Serializable(with = InstantSerializer::class) val sentAt: Instant,
    @Serializable(with = InstantSerializer::class) val expiresAt: Instant? = null,
)

@Serializable
data class ChatAckRequest(val ids: List<String>)
// endregion
