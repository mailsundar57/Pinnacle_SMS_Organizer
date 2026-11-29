package com.pinnacle.smsorganizer.domain

import com.pinnacle.smsorganizer.domain.classifier.PhoneNumberNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneNumberNormalizerTest {

    @Test
    fun canonicalKey_unifiesCountryCodeTrunkZeroAndFormatting() {
        val expected = "9876543210"
        assertEquals(expected, PhoneNumberNormalizer.canonicalKey("+91 98765 43210"))
        assertEquals(expected, PhoneNumberNormalizer.canonicalKey("09876543210"))
        assertEquals(expected, PhoneNumberNormalizer.canonicalKey("98765-43210"))
        assertEquals(expected, PhoneNumberNormalizer.canonicalKey("+1 (987) 654-3210"))
        assertTrue(PhoneNumberNormalizer.areSameSender("+91 98765 43210", "09876543210"))
    }

    @Test
    fun canonicalKey_preservesAlphanumericAndShortCodes() {
        assertEquals("VK-HDFCBK", PhoneNumberNormalizer.canonicalKey("  vk-hdfcbk "))
        assertEquals("56161", PhoneNumberNormalizer.canonicalKey("56161"))
        assertTrue(PhoneNumberNormalizer.isNumericAddress("+91 98765 43210"))
        assertTrue(PhoneNumberNormalizer.isNumericAddress("56161"))
        assertFalse(PhoneNumberNormalizer.isNumericAddress("VK-HDFCBK"))
        assertFalse(PhoneNumberNormalizer.isNumericAddress("GOOGLE"))
    }

    @Test
    fun normalizeForDialing_preservesLeadingPlusOnly() {
        assertEquals("+919876543210", PhoneNumberNormalizer.normalizeForDialing("+91 98765-43210"))
        assertEquals("4155552671", PhoneNumberNormalizer.normalizeForDialing("(415) 555-2671"))
    }
}
