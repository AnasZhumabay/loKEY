package com.anasjumabay.lokey.core

import com.anasjumabay.lokey.core.api.AccountDTO
import com.anasjumabay.lokey.core.api.CaseRecordDTO
import com.anasjumabay.lokey.core.api.LKJson
import com.anasjumabay.lokey.core.api.LKJsonExplicitNulls
import com.anasjumabay.lokey.core.api.UpdateAccountRequest
import com.anasjumabay.lokey.core.api.decodeAuditEvents
import com.anasjumabay.lokey.domain.AuditKind
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class JsonCodecTest {
    @Test fun accountRoundTripAndDates() {
        val acc = AccountDTO("1", "a@b.c", "abc", null, false, Instant.parse("2025-01-15T10:30:00.987Z"))
        val s = LKJson.encodeToString(AccountDTO.serializer(), acc)
        assertEquals("""{"id":"1","email":"a@b.c","username":"abc","mfa_enabled":false,"created_at":"2025-01-15T10:30:00Z"}""", s)
        val back = LKJson.decodeFromString(AccountDTO.serializer(), """{"id":"1","email":"a@b.c","username":"abc","mfa_enabled":false,"created_at":"2025-01-15T10:30:00.987Z","extra":1}""")
        assertEquals(Instant.parse("2025-01-15T10:30:00.987Z"), back.createdAt)
    }

    @Test fun base64Dto() {
        val dto = CaseRecordDTO("c", byteArrayOf(1, 2, 3), null, 0, 0, 1, Instant.EPOCH, Instant.EPOCH)
        val s = LKJson.encodeToString(CaseRecordDTO.serializer(), dto)
        assert(s.contains("\"sealed_header\":\"AQID\"")) { s }
        assert(!s.contains("recovery_wrapped_key")) { s }
        assertArrayEquals(byteArrayOf(1, 2, 3), LKJson.decodeFromString(CaseRecordDTO.serializer(), s).sealedHeader)
    }

    @Test fun explicitNullAndAudit() {
        assertEquals("""{"backup_email":null}""", LKJsonExplicitNulls.encodeToString(UpdateAccountRequest.serializer(), UpdateAccountRequest(null)))
        val list = LKJson.decodeAuditEvents(
            """[{"id":"1","kind":"caseUnlocked","device_name":"d","at":"2025-01-15T10:30:00Z"},{"id":"2","kind":"zzz","device_name":"d","at":"2025-01-15T10:30:00Z"}]""",
        )
        assertEquals(1, list.size)
        assertEquals(AuditKind.CaseUnlocked, list[0].kind)
    }
}
