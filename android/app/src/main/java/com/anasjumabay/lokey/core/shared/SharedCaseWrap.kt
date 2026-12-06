package com.anasjumabay.lokey.core.shared

import com.anasjumabay.lokey.core.crypto.CryptoService
import com.anasjumabay.lokey.core.crypto.KeyFormat
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Обёрнутый ключ общего кейса, байт-в-байт iOS SharedCaseWrap (docs/SPEC_SHARED.md).
 * blob = 0x01 || nonce(12) || ciphertext(20) || tag(16); wrapKey = HKDF-SHA256(sharedSecret, SHA-256(caseId), info, 32);
 * AAD = UTF-8("caseId|inviter|invitee").
 */
object SharedCaseWrap {
    const val VERSION: Byte = 1
    private val info = "lokey.sharedcase.wrap.v1".toByteArray(Charsets.UTF_8)
    private val rng = SecureRandom()
    /** nonce + tag. */
    private const val SEAL_OVERHEAD = 28

    fun aad(caseId: String, inviter: String, invitee: String): ByteArray = "$caseId|$inviter|$invitee".toByteArray(Charsets.UTF_8)

    fun wrapKey(sharedSecret: ByteArray, caseId: String): ByteArray =
        CryptoService.hkdfSha256(sharedSecret, CryptoService.sha256(caseId.toByteArray(Charsets.UTF_8)), info, 32)

    fun wrap(secret: ByteArray, sharedSecret: ByteArray, caseId: String, inviter: String, invitee: String): ByteArray {
        if (secret.size != KeyFormat.SECRET_LENGTH || sharedSecret.size < 32) throw SharedCaseError.InviteMalformed
        return try {
            val nonce = ByteArray(12).also { rng.nextBytes(it) }
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(wrapKey(sharedSecret, caseId), "AES"), GCMParameterSpec(128, nonce))
            c.updateAAD(aad(caseId, inviter, invitee))
            byteArrayOf(VERSION) + nonce + c.doFinal(secret)
        } catch (e: Exception) { throw SharedCaseError.InviteMalformed }
    }

    fun unwrap(blob: ByteArray, sharedSecret: ByteArray, caseId: String, inviter: String, invitee: String): ByteArray {
        if (blob.size <= 1 + SEAL_OVERHEAD || blob[0] != VERSION || sharedSecret.size < 32) throw SharedCaseError.InviteMalformed
        val plain = try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, SecretKeySpec(wrapKey(sharedSecret, caseId), "AES"), GCMParameterSpec(128, blob, 1, 12))
            c.updateAAD(aad(caseId, inviter, invitee))
            c.doFinal(blob, 13, blob.size - 13)
        } catch (e: Exception) { throw SharedCaseError.WrongKey }
        if (plain.size != KeyFormat.SECRET_LENGTH) throw SharedCaseError.InviteMalformed
        return plain
    }
}

/**
 * Только мок-режим: у демо-собеседницы нет доступного приватного ключа, «общий секрет» выводится из id.
 * НЕ защищает ничего. Используется, только если chat.demoInvite() != null.
 */
object DemoKeyAgreement {
    fun secret(a: String, b: String): ByteArray {
        val ids = listOf(a, b).sorted().joinToString("|")
        return CryptoService.sha256(("lokey.demo.dh.v1|$ids").toByteArray(Charsets.UTF_8))
    }
}
