package com.pinnacle.smsorganizer.domain

import com.pinnacle.smsorganizer.domain.classifier.DateHeaderFormatter
import com.pinnacle.smsorganizer.domain.classifier.DetectedEntityType
import com.pinnacle.smsorganizer.domain.classifier.MessageLinkExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale

class MessageLinkAndDateTest {

    @Test
    fun extractsUrlEmailAndPhoneWithoutOverlap() {
        val body = "Track at https://example.com/order?id=123, email help@example.com or call +91 98765 43210."
        val entities = MessageLinkExtractor.extract(body)

        assertEquals(3, entities.size)
        assertEquals(DetectedEntityType.URL, entities[0].type)
        assertEquals("https://example.com/order?id=123", entities[0].normalizedTarget)
        assertEquals("example.com", MessageLinkExtractor.extractHostForDisplay(entities[0].normalizedTarget))

        assertEquals(DetectedEntityType.EMAIL, entities[1].type)
        assertEquals("mailto:help@example.com", entities[1].normalizedTarget)

        assertEquals(DetectedEntityType.PHONE, entities[2].type)
        assertEquals("tel:+919876543210", entities[2].normalizedTarget)
    }

    @Test
    fun normalizesWwwLinksWithHttpsScheme() {
        val entities = MessageLinkExtractor.extract("Visit www.bank.example/login now")
        assertEquals(1, entities.size)
        assertEquals("https://www.bank.example/login", entities[0].normalizedTarget)
    }

    @Test
    fun ignoresShortOtpDigitsAsPhoneNumbers() {
        val entities = MessageLinkExtractor.extract("Your OTP is 492019 valid for 10 mins")
        assertTrue(entities.isEmpty())
    }

    @Test
    fun dateHeaderFormatter_formatsTodayYesterdayAndOlder() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 29, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val now = cal.timeInMillis

        assertEquals("Today", DateHeaderFormatter.formatDateHeader(now - 3600_000L, now, Locale.US))
        assertEquals("Yesterday", DateHeaderFormatter.formatDateHeader(now - 24 * 3600_000L, now, Locale.US))

        val olderSameYear = (cal.clone() as Calendar).apply { set(2026, Calendar.OCTOBER, 15, 10, 0, 0) }.timeInMillis
        assertEquals("Thu, Oct 15", DateHeaderFormatter.formatDateHeader(olderSameYear, now, Locale.US))

        val prevYear = (cal.clone() as Calendar).apply { set(2025, Calendar.DECEMBER, 25, 10, 0, 0) }.timeInMillis
        assertEquals("Dec 25, 2025", DateHeaderFormatter.formatDateHeader(prevYear, now, Locale.US))
        assertNotEquals(
            DateHeaderFormatter.dayBucketKey(now),
            DateHeaderFormatter.dayBucketKey(now - 24 * 3600_000L)
        )
    }
}
