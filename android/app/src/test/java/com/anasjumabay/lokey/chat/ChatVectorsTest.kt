package com.anasjumabay.lokey.chat

import com.anasjumabay.lokey.core.chat.ChatCrypto
import com.anasjumabay.lokey.core.chat.ChatCryptoException
import com.anasjumabay.lokey.core.chat.ChatInviteCodec
import com.anasjumabay.lokey.core.chat.ChatPayload
import com.anasjumabay.lokey.core.chat.ChatVerifyCodec
import com.anasjumabay.lokey.core.crypto.CryptoService
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class ChatVectorsTest {
    private val v: JsonObject = Json.parseToJsonElement(
        javaClass.classLoader!!.getResourceAsStream("ios_chat_vectors.json")!!.readBytes().toString(Charsets.UTF_8),
    ).jsonObject

    private fun s(k: String) = v[k]!!.jsonPrimitive.content
    private fun h(k: String) = CryptoService.fromHex(s(k))
    private val a = ChatCrypto.identityFromPrivate(CryptoService.fromHex("1112131415161718191a1b1c1d1e1f202122232425262728292a2b2c2d2e2f30"))
    private val b = ChatCrypto.identityFromPrivate(CryptoService.fromHex("7778797a7b7c7d7e7f808182838485868788898a8b8c8d8e8f90919293949596"))
    private val msgs: JsonArray get() = v["messages"]!!.jsonArray
    private fun cipher(i: Int) = CryptoService.fromHex(msgs[i].jsonObject["ciphertext_hex"]!!.jsonPrimitive.content)
    private fun plain(i: Int) = msgs[i].jsonObject["plain_json"]!!.jsonPrimitive.content
    private fun sem(json: String) = Json.parseToJsonElement(json)

    @Test fun publicKeysAndSessionKeys() {
        assertArrayEquals(h("a_pub_hex"), a.publicKey)
        assertArrayEquals(h("b_pub_hex"), b.publicKey)
        val sa = ChatCrypto.makeSession(a, b.publicKey)
        val sb = ChatCrypto.makeSession(b, a.publicKey)
        assertArrayEquals(h("a_send_key_hex"), sa.sendKey)
        assertArrayEquals(h("a_recv_key_hex"), sa.recvKey)
        assertArrayEquals(h("b_send_key_hex"), sb.sendKey)
        assertArrayEquals(h("b_recv_key_hex"), sb.recvKey)
        assertEquals(0L, sa.sendIndex); assertEquals(0L, sb.recvIndex)
    }

    @Test fun opensIosCiphertextsIncludingSkippedKeys() {
        val sb = ChatCrypto.makeSession(b, a.publicKey)
        // сначала сообщение №3 (n=2), затем n=0 и n=1 из пропущенных
        assertEquals(sem(plain(2)), sem(String(ChatCrypto.open(cipher(2), sb, "acc-alice", "acc-bob"), Charsets.UTF_8)))
        assertEquals(2, sb.skipped.size)
        val p0 = ChatCrypto.open(cipher(0), sb, "acc-alice", "acc-bob")
        assertEquals(sem(plain(0)), sem(String(p0, Charsets.UTF_8)))
        val p1 = ChatCrypto.open(cipher(1), sb, "acc-alice", "acc-bob")
        assertEquals(sem(plain(1)), sem(String(p1, Charsets.UTF_8)))
        assertTrue(sb.skipped.isEmpty())
        assertEquals(3L, sb.recvIndex)
        // семантика payload
        val pl0 = ChatPayload.fromBytes(p0)
        assertEquals("Привет, Боб! 🔐", pl0.t); assertEquals(30.0, pl0.ttl!!, 0.0); assertEquals(1, pl0.v)
        assertEquals("heart", ChatPayload.fromBytes(p1).s)
        val pl2 = ChatPayload.fromBytes(ChatCrypto.open(cipher(2), ChatCrypto.makeSession(b, a.publicKey).also { it.recvIndex = 0 }, "acc-alice", "acc-bob"))
        assertEquals(true, pl2.nf); assertEquals("Привет", pl2.rt)
        // реплей
        try { ChatCrypto.open(cipher(0), sb, "acc-alice", "acc-bob"); fail() } catch (e: ChatCryptoException) { assertEquals(ChatCryptoException.Failure.Replay, e.kind) }
        // Алиса открывает ответ Боба
        val sa = ChatCrypto.makeSession(a, b.publicKey)
        val back = ChatPayload.fromBytes(ChatCrypto.open(cipher(3), sa, "acc-bob", "acc-alice"))
        assertEquals("react", back.k); assertEquals("❤️", back.e); assertEquals("11111111-2222-4333-8444-555555555555", back.r)
    }

    @Test fun wrongAadFailsAndStateUntouched() {
        val sb = ChatCrypto.makeSession(b, a.publicKey)
        try { ChatCrypto.open(cipher(0), sb, "acc-bob", "acc-alice"); fail() } catch (e: ChatCryptoException) { assertEquals(ChatCryptoException.Failure.AuthFailed, e.kind) }
        assertEquals(0L, sb.recvIndex)
        ChatCrypto.open(cipher(0), sb, "acc-alice", "acc-bob")
    }

    @Test fun tooFarAheadRejectedAndLimitAccepted() {
        val sa = ChatCrypto.makeSession(a, b.publicKey)
        val all = (0..201).map { ChatCrypto.seal("x".toByteArray(), sa, "acc-alice", "acc-bob") }
        val sb = ChatCrypto.makeSession(b, a.publicKey)
        try { ChatCrypto.open(all[201], sb, "acc-alice", "acc-bob"); fail() } catch (e: ChatCryptoException) { assertEquals(ChatCryptoException.Failure.TooFarAhead, e.kind) }
        assertEquals(0L, sb.recvIndex)
        ChatCrypto.open(all[200], sb, "acc-alice", "acc-bob")
        assertEquals(200, sb.skipped.size)
    }

    @Test fun skippedPruning400To200() {
        val sa = ChatCrypto.makeSession(a, b.publicKey)
        val all = (0..450).map { ChatCrypto.seal("x".toByteArray(), sa, "acc-alice", "acc-bob") }
        val sb = ChatCrypto.makeSession(b, a.publicKey)
        ChatCrypto.open(all[200], sb, "acc-alice", "acc-bob")     // 200 пропущенных
        ChatCrypto.open(all[401], sb, "acc-alice", "acc-bob")     // +200 -> 400, ещё не больше 400
        assertEquals(400, sb.skipped.size)
        ChatCrypto.open(all[450], sb, "acc-alice", "acc-bob")     // +48 -> 448 > 400 -> оставить 200 старшие
        assertEquals(200, sb.skipped.size)
        assertEquals(249L, sb.skipped.keys.min())     // остались 200 старших индексов
        assertTrue(sb.skipped.containsKey(449L) && !sb.skipped.containsKey(248L))
    }

    @Test fun androidRoundTripAndWriteVectors() {
        val sa = ChatCrypto.makeSession(a, b.publicKey)
        val sb = ChatCrypto.makeSession(b, a.publicKey)
        val plains = listOf(
            ChatPayload(t = "Привет с Android! 🤖", ttl = 30.0).toJson(),
            ChatPayload(t = "", s = "heart").toJson(),
            ChatPayload(t = "ответ", rp = "11111111-2222-4333-8444-555555555555", rt = "Привет", nf = true, an = "a.txt", ad = byteArrayOf(1, 2, 3)).toJson(),
        )
        val sealed = plains.map { ChatCrypto.seal(it.toByteArray(Charsets.UTF_8), sa, "acc-alice", "acc-bob") }
        for (i in plains.indices) assertEquals(plains[i], String(ChatCrypto.open(sealed[i], sb, "acc-alice", "acc-bob"), Charsets.UTF_8))
        val arr = buildJsonArray {
            for (i in plains.indices) add(buildJsonObject {
                put("from", JsonPrimitive("acc-alice")); put("to", JsonPrimitive("acc-bob"))
                put("ciphertext_hex", JsonPrimitive(CryptoService.hex(sealed[i]))); put("plain_json", JsonPrimitive(plains[i]))
            })
        }
        val out = JsonObject(mapOf(
            "a_priv_hex" to JsonPrimitive(s("a_priv_hex")), "b_priv_hex" to JsonPrimitive(s("b_priv_hex")),
            "a_id" to JsonPrimitive("acc-alice"), "b_id" to JsonPrimitive("acc-bob"), "messages" to arr,
        ))
        val f = File("build/android_chat_vectors.json")
        f.parentFile.mkdirs()
        f.writeText(Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), out))
        assertTrue(f.length() > 0)
    }

    @Test fun safetyNumbers() {
        assertEquals(s("safety_number"), ChatCrypto.safetyNumber(a.publicKey, b.publicKey))
        assertEquals(s("safety_number_ba"), ChatCrypto.safetyNumber(b.publicKey, a.publicKey))
        assertEquals(ChatCrypto.safetyNumber(a.publicKey, b.publicKey), ChatCrypto.safetyNumber(b.publicKey, a.publicKey))
    }

    @Test fun invites() {
        assertEquals(s("invite_a"), ChatInviteCodec.encode("acc-alice", "alice_k", a.publicKey))
        assertEquals(s("invite_cyr"), ChatInviteCodec.encode("id/7 x", "Анна", b.publicKey))
        val d = ChatInviteCodec.decode(s("invite_cyr"))!!
        assertEquals("id/7 x", d.id); assertEquals("Анна", d.username); assertArrayEquals(b.publicKey, d.key)
        val da = ChatInviteCodec.decode("  " + s("invite_a") + "\n")!!
        assertEquals("acc-alice", da.id); assertArrayEquals(a.publicKey, da.key)
        assertNull(ChatInviteCodec.decode("lokey://add?id=&u=x&k=" + s("invite_a").substringAfter("&k=")))
        assertNull(ChatInviteCodec.decode("lokey://add?id=x&u=y&k=AAAA"))
        assertNull(ChatInviteCodec.decode("http://add?id=x&u=y&k=AAAA"))
        assertNull(ChatInviteCodec.decode("lokey://verify?id=x&u=y"))
    }

    @Test fun verifyQr() {
        val sn = s("safety_number")
        assertEquals(s("verify_hash"), ChatVerifyCodec.hash(sn))
        assertEquals(s("verify_qr_a"), ChatVerifyCodec.encode("acc-alice", "acc-bob", sn))
        val p = ChatVerifyCodec.decode(s("verify_qr_a"))!!
        assertEquals(ChatVerifyCodec.Result.match, ChatVerifyCodec.compare(p, "acc-bob", "acc-alice", sn))
        assertEquals(ChatVerifyCodec.Result.wrongContact, ChatVerifyCodec.compare(p, "acc-alice", "acc-bob", sn))
        assertEquals(ChatVerifyCodec.Result.mismatch, ChatVerifyCodec.compare(p, "acc-bob", "acc-alice", sn.replace('9', '8')))
        assertNull(ChatVerifyCodec.decode("lokey://add?a=1&b=2&h=3"))
    }

    @Test fun payloadJsonShape() {
        val j = ChatPayload(t = "hi").toJson()
        assertEquals("""{"v":1,"t":"hi"}""", j)
        assertEquals("""{"v":1,"t":"","ttl":30,"nf":true}""", ChatPayload(t = "", ttl = 30.0, nf = true).toJson())
        assertTrue(ChatPayload(t = "", ttl = 1.5).toJson().contains("\"ttl\":1.5"))
        val tol = ChatPayload.fromJson("""{"t":"x","ttl":30.0,"k":"zzz","extra":1}""")
        assertEquals(1, tol.v); assertEquals(30.0, tol.ttl!!, 0.0); assertEquals("zzz", tol.k)
        assertEquals(30.0, ChatPayload.fromJson("""{"v":1,"t":"x","ttl":30}""").ttl!!, 0.0)
        assertFalse(ChatPayload(t = "").toJson().contains("null"))
        assertNotNull(ChatPayload.fromJson("""{"v":1,"t":"","ad":"AQID"}""").ad)
    }
}
