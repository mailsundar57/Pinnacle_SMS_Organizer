package com.pinnacle.smsorganizer.data

import com.pinnacle.smsorganizer.data.provider.MmsWapPushParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

class MmsWapPushParserTest {

    private fun buildNotificationIndPdu(
        url: String,
        txId: String = "tx-12345",
        from: String? = "+14155552671/TYPE=PLMN"
    ): ByteArray {
        val out = ByteArrayOutputStream()
        // X-Mms-Message-Type (0x8C) = m-notification-ind (0x82)
        out.write(0x8C)
        out.write(0x82)
        // X-Mms-Transaction-Id (0x98)
        out.write(0x98)
        out.write(txId.toByteArray(StandardCharsets.UTF_8))
        out.write(0x00)
        // X-Mms-MMS-Version (0x8D) = 1.2 (0x92)
        out.write(0x8D)
        out.write(0x92)
        // From (0x89)
        if (from != null) {
            val fromBytes = from.toByteArray(StandardCharsets.UTF_8)
            val valueLen = 1 + fromBytes.size + 1 // 0x80 token + string + NUL
            out.write(0x89)
            out.write(valueLen)
            out.write(0x80) // address-present-token
            out.write(fromBytes)
            out.write(0x00)
        }
        // X-Mms-Content-Location (0x83)
        out.write(0x83)
        out.write(url.toByteArray(StandardCharsets.UTF_8))
        out.write(0x00)
        return out.toByteArray()
    }

    @Test
    fun parsesValidNotificationIndPdu() {
        val pdu = buildNotificationIndPdu(
            url = "http://mmsc.carrier.example/mms/abc123",
            txId = "tx-9876",
            from = "+919876543210/TYPE=PLMN"
        )
        val parsed = MmsWapPushParser.parseNotificationInd(pdu)
        assertNotNull(parsed)
        assertEquals("http://mmsc.carrier.example/mms/abc123", parsed?.contentLocation)
        assertEquals("tx-9876", parsed?.transactionId)
        assertEquals("+919876543210", parsed?.fromAddress)
    }

    @Test
    fun rejectsNonNotificationIndMessageType() {
        // Message type = m-send-req (0x80) instead of m-notification-ind (0x82)
        val pdu = byteArrayOf(0x8C.toByte(), 0x80.toByte(), 0x83.toByte()) +
            "http://example.com/1".toByteArray() + byteArrayOf(0)
        assertNull(MmsWapPushParser.parseNotificationInd(pdu))
    }

    @Test
    fun handlesNullEmptyAndMalformedPdusGracefully() {
        assertNull(MmsWapPushParser.parseNotificationInd(null))
        assertNull(MmsWapPushParser.parseNotificationInd(byteArrayOf()))
        assertNull(MmsWapPushParser.parseNotificationInd(byteArrayOf(0x01, 0x02)))
        assertNull(MmsWapPushParser.parseNotificationInd(byteArrayOf(0x8C.toByte(), 0x82.toByte(), 0x99.toByte())))
    }
}
