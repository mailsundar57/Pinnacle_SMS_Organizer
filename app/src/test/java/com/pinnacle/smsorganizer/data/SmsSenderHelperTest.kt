package com.pinnacle.smsorganizer.data

import com.pinnacle.smsorganizer.data.provider.MultipartSendTracker
import com.pinnacle.smsorganizer.data.provider.SmsUriParser
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SmsSenderHelperTest {

    @Before
    fun setup() {
        MultipartSendTracker.clear()
    }

    @After
    fun teardown() {
        MultipartSendTracker.clear()
    }

    // --- SmsUriParser tests ---

    @Test
    fun parseRecipientsFromUri_smstoSingleNumber() {
        assertEquals(
            listOf("+14155552671"),
            SmsUriParser.parseRecipientsFromUri("smsto:+14155552671")
        )
    }

    @Test
    fun parseRecipientsFromUri_smsWithQueryBodyStripped() {
        assertEquals(
            listOf("+919876543210"),
            SmsUriParser.parseRecipientsFromUri("sms:+919876543210?body=Hello%20world")
        )
    }

    @Test
    fun parseRecipientsFromUri_urlEncodedPlusAndSpaces() {
        assertEquals(
            listOf("+91 98765 43210"),
            SmsUriParser.parseRecipientsFromUri("smsto:%2B91%2098765%2043210")
        )
    }

    @Test
    fun parseRecipientsFromUri_multipleCommaAndSemicolonSeparated() {
        assertEquals(
            listOf("+11111111111", "+22222222222", "+33333333333"),
            SmsUriParser.parseRecipientsFromUri("mmsto:+11111111111;+22222222222, +33333333333")
        )
    }

    @Test
    fun parseRecipientsFromUri_deduplicatesAndHandlesSlashes() {
        assertEquals(
            listOf("+15550001111"),
            SmsUriParser.parseRecipientsFromUri("SMS://+15550001111,+15550001111")
        )
    }

    @Test
    fun parseRecipientsFromUri_rejectsUnsupportedSchemesAndBlanks() {
        assertTrue(SmsUriParser.parseRecipientsFromUri("tel:+14155552671").isEmpty())
        assertTrue(SmsUriParser.parseRecipientsFromUri("https://example.com").isEmpty())
        assertTrue(SmsUriParser.parseRecipientsFromUri("").isEmpty())
        assertTrue(SmsUriParser.parseRecipientsFromUri(null).isEmpty())
        assertTrue(SmsUriParser.parseRecipientsFromUri("smsto:").isEmpty())
    }

    @Test
    fun parseRecipients_rawInputHandlesDelimiters() {
        assertEquals(
            listOf("5551234", "+15559876543"),
            SmsUriParser.parseRecipients(" 5551234 ; , +15559876543 ")
        )
    }

    // --- MultipartSendTracker tests ---

    @Test
    fun multipartTracker_singlePartSuccessAndFailure() {
        assertEquals(
            MultipartSendTracker.Outcome.ALL_SENT,
            MultipartSendTracker.recordPartResult("msg1", 1, success = true)
        )
        assertEquals(
            MultipartSendTracker.Outcome.FAILED,
            MultipartSendTracker.recordPartResult("msg2", 1, success = false)
        )
    }

    @Test
    fun multipartTracker_threePartsAllSucceed() {
        val key = "content://sms/42"
        MultipartSendTracker.register(key, 3)

        assertEquals(
            MultipartSendTracker.Outcome.PENDING,
            MultipartSendTracker.recordPartResult(key, 3, success = true)
        )
        assertEquals(
            MultipartSendTracker.Outcome.PENDING,
            MultipartSendTracker.recordPartResult(key, 3, success = true)
        )
        assertEquals(
            MultipartSendTracker.Outcome.ALL_SENT,
            MultipartSendTracker.recordPartResult(key, 3, success = true)
        )
    }

    @Test
    fun multipartTracker_failsIfMiddlePartFails() {
        val key = "content://sms/43"
        MultipartSendTracker.register(key, 3)

        assertEquals(
            MultipartSendTracker.Outcome.PENDING,
            MultipartSendTracker.recordPartResult(key, 3, success = true)
        )
        assertEquals(
            MultipartSendTracker.Outcome.FAILED,
            MultipartSendTracker.recordPartResult(key, 3, success = false)
        )
        // Final part arriving later still resolves as FAILED and cleans up state
        assertEquals(
            MultipartSendTracker.Outcome.FAILED,
            MultipartSendTracker.recordPartResult(key, 3, success = true)
        )
    }

    @Test
    fun multipartTracker_tracksIndependentMessagesConcurrently() {
        MultipartSendTracker.register("a", 2)
        MultipartSendTracker.register("b", 2)

        assertEquals(MultipartSendTracker.Outcome.PENDING, MultipartSendTracker.recordPartResult("a", 2, true))
        assertEquals(MultipartSendTracker.Outcome.FAILED, MultipartSendTracker.recordPartResult("b", 2, false))
        assertEquals(MultipartSendTracker.Outcome.ALL_SENT, MultipartSendTracker.recordPartResult("a", 2, true))
        assertEquals(MultipartSendTracker.Outcome.FAILED, MultipartSendTracker.recordPartResult("b", 2, true))
    }
}
