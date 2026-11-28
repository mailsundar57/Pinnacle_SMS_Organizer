package com.pinnacle.smsorganizer.domain

import com.pinnacle.smsorganizer.data.model.OtpInfo
import com.pinnacle.smsorganizer.data.model.SmsCategory
import com.pinnacle.smsorganizer.data.model.TransactionType
import com.pinnacle.smsorganizer.domain.classifier.OtpExtractor
import com.pinnacle.smsorganizer.domain.classifier.SmsClassifier
import com.pinnacle.smsorganizer.domain.classifier.TransactionExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransactionAndOtpEdgeCaseTest {

    @Test
    fun otpInfo_expirationAndRemainingSeconds() {
        val receivedAt = 1_000_000L
        val otp = OtpInfo(
            code = "482916",
            serviceName = "Google",
            expiryMinutes = 5,
            receivedAt = receivedAt
        )

        // 2 minutes later: still valid, 180 seconds left
        assertFalse(otp.isExpired(receivedAt + 120_000L))
        assertEquals(180L, otp.remainingValiditySeconds(receivedAt + 120_000L))

        // 6 minutes later: expired, 0 seconds left
        assertTrue(otp.isExpired(receivedAt + 360_000L))
        assertEquals(0L, otp.remainingValiditySeconds(receivedAt + 360_000L))
    }

    @Test
    fun otpInfo_defaultExpiryWhenNullUsesTenMinutes() {
        val receivedAt = 2_000_000L
        val otp = OtpInfo(code = "1234", serviceName = null, expiryMinutes = null, receivedAt = receivedAt)

        assertFalse(otp.isExpired(receivedAt + 5 * 60_000L))
        assertTrue(otp.isExpired(receivedAt + 11 * 60_000L))
    }

    @Test
    fun otpExtractor_rejectsNonOtpYearsAndPlainChat() {
        assertNull(OtpExtractor.extractOtp("Happy New Year 2026! See you soon.", "+15551234567", 0L))
        assertNull(OtpExtractor.extractOtp("Your delivery pin code is 560001", "BLUEDART", 0L))
    }

    @Test
    fun transactionExtractor_handlesUsdEurAndGbp() {
        val usd = TransactionExtractor.extractTransaction("Your card was debited for \$49.99 at NETFLIX")
        assertNotNull(usd)
        assertEquals(49.99, usd?.amount ?: 0.0, 0.01)
        assertEquals(TransactionType.DEBIT, usd?.type)

        val eur = TransactionExtractor.extractTransaction("Refund of €120.50 credited to your account")
        assertNotNull(eur)
        assertEquals(120.50, eur?.amount ?: 0.0, 0.01)
        assertEquals(TransactionType.REFUND, eur?.type)

        val gbp = TransactionExtractor.extractTransaction("Spent £15.00 at TESCO")
        assertNotNull(gbp)
        assertEquals(15.0, gbp?.amount ?: 0.0, 0.01)
        assertEquals(TransactionType.DEBIT, gbp?.type)
    }

    @Test
    fun transactionExtractor_returnsNullForPlainPersonalMessage() {
        assertNull(TransactionExtractor.extractTransaction("Hey, want to grab coffee at 5pm?"))
    }

    @Test
    fun smsClassifier_handlesInternationalAndCorporateSenders() {
        assertTrue(SmsClassifier.isPhoneNumber("+91 98765-43210"))
        assertTrue(SmsClassifier.isPhoneNumber("(415) 555-2671"))
        assertFalse(SmsClassifier.isPhoneNumber("VK-HDFCBK"))
        assertTrue(SmsClassifier.isCorporateSender("VK-HDFCBK"))
        assertTrue(SmsClassifier.isCorporateSender("AMAZON"))
        assertFalse(SmsClassifier.isCorporateSender("+14155552671"))

        assertEquals(
            SmsCategory.OTHER,
            SmsClassifier.classify("Your appointment is confirmed for tomorrow.", "CLINIC")
        )
    }
}
