package com.anasjumabay.lokey.shared

import com.anasjumabay.lokey.core.crypto.CryptoService
import com.anasjumabay.lokey.core.crypto.KeyFormat
import com.anasjumabay.lokey.core.shared.SecureStoreKeyAgreement
import com.anasjumabay.lokey.core.shared.SharedCaseError
import com.anasjumabay.lokey.core.shared.SharedCaseWrap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class SharedCaseWrapTest {
    private val v: JsonObject = Json.parseToJsonElement(
        javaClass.classLoader!!.getResourceAsStream("ios_p3_vectors.json")!!.readBytes().toString(Charsets.UTF_8),
    ).jsonObject
    private fun s(k: String) = v[k]!!.jsonPrimitive.content
    private fun h(k: String) = CryptoService.fromHex(s(k))

    private val caseId get() = s("shared_case_id")
    private val inviter get() = s("shared_inviter")
    private val invitee get() = s("shared_invitee")
    private fun pub(priv: ByteArray) = X25519PrivateKeyParameters(priv, 0).generatePublicKey().encoded

    private inline fun expect(e: SharedCaseError, f: () -> Unit) {
        try { f(); fail("expected $e") } catch (x: SharedCaseError) { assertEquals(e, x) }
    }

    @Test fun sharedSecretAndWrapKeyMatchIos() {
        val owner = h("shared_owner_priv_hex"); val member = h("shared_member_priv_hex")
        val a = SecureStoreKeyAgreement.x25519(owner, pub(member))
        val b = SecureStoreKeyAgreement.x25519(member, pub(owner))
        assertArrayEquals(h("shared_secret_hex"), a)
        assertArrayEquals(a, b)
        assertArrayEquals(h("shared_wrap_key_hex"), SharedCaseWrap.wrapKey(a, caseId))
    }

    @Test fun unwrapRealIosBlob() {
        val member = h("shared_member_priv_hex"); val owner = h("shared_owner_priv_hex")
        val secret = SecureStoreKeyAgreement.x25519(member, pub(owner))
        val blob = h("shared_blob_hex")
        assertEquals(49, blob.size)
        assertArrayEquals(h("shared_case_secret_hex"), SharedCaseWrap.unwrap(blob, secret, caseId, inviter, invitee))
    }

    @Test fun roundTripAndFormat() {
        val ss = h("shared_secret_hex"); val secret = KeyFormat.generateSecret()
        val blob = SharedCaseWrap.wrap(secret, ss, caseId, inviter, invitee)
        assertEquals(49, blob.size); assertEquals(1, blob[0].toInt())
        assertArrayEquals(secret, SharedCaseWrap.unwrap(blob, ss, caseId, inviter, invitee))
        // случайный nonce: две обёртки различаются
        assertTrue(!blob.contentEquals(SharedCaseWrap.wrap(secret, ss, caseId, inviter, invitee)))
    }

    @Test fun wrongAadFails() {
        val ss = h("shared_secret_hex"); val blob = h("shared_blob_hex")
        expect(SharedCaseError.WrongKey) { SharedCaseWrap.unwrap(blob, ss, caseId, inviter, "someone") }
        expect(SharedCaseError.WrongKey) { SharedCaseWrap.unwrap(blob, ss, caseId, invitee, inviter) }
        expect(SharedCaseError.WrongKey) { SharedCaseWrap.unwrap(blob, ss, "case-43", inviter, invitee) }
        expect(SharedCaseError.WrongKey) { SharedCaseWrap.unwrap(blob, ByteArray(32) { 7 }, caseId, inviter, invitee) }
        val tampered = blob.copyOf().also { it[20] = (it[20].toInt() xor 1).toByte() }
        expect(SharedCaseError.WrongKey) { SharedCaseWrap.unwrap(tampered, ss, caseId, inviter, invitee) }
    }

    @Test fun malformed() {
        val ss = h("shared_secret_hex"); val blob = h("shared_blob_hex")
        expect(SharedCaseError.InviteMalformed) { SharedCaseWrap.unwrap(ByteArray(0), ss, caseId, inviter, invitee) }
        expect(SharedCaseError.InviteMalformed) { SharedCaseWrap.unwrap(blob.copyOf(29), ss, caseId, inviter, invitee) }
        expect(SharedCaseError.InviteMalformed) { SharedCaseWrap.unwrap(blob.copyOf().also { it[0] = 2 }, ss, caseId, inviter, invitee) }
        expect(SharedCaseError.InviteMalformed) { SharedCaseWrap.unwrap(blob, ByteArray(16), caseId, inviter, invitee) }
        expect(SharedCaseError.InviteMalformed) { SharedCaseWrap.wrap(ByteArray(19), ss, caseId, inviter, invitee) }
        expect(SharedCaseError.InviteMalformed) { SharedCaseWrap.wrap(ByteArray(20), ByteArray(8), caseId, inviter, invitee) }
    }

    /** Артефакт для оркестратора: blob, обёрнутый Android, чтобы распаковать его iOS-кодом. */
    @Test fun writeAndroidBlobForIos() {
        val owner = h("shared_owner_priv_hex"); val member = h("shared_member_priv_hex")
        val ss = SecureStoreKeyAgreement.x25519(owner, pub(member))
        val secret = h("shared_case_secret_hex")
        val blob = SharedCaseWrap.wrap(secret, ss, caseId, inviter, invitee)
        assertArrayEquals(secret, SharedCaseWrap.unwrap(blob, SecureStoreKeyAgreement.x25519(member, pub(owner)), caseId, inviter, invitee))
        val json = """{"owner_priv_hex":"${s("shared_owner_priv_hex")}","member_priv_hex":"${s("shared_member_priv_hex")}",""" +
            """"case_id":"$caseId","inviter":"$inviter","invitee":"$invitee",""" +
            """"secret_hex":"${CryptoService.hex(secret)}","blob_hex":"${CryptoService.hex(blob)}"}"""
        val f = File("build/android_shared.json")
        f.parentFile?.mkdirs(); f.writeText(json)
    }
}
