package com.pinnacle.smsorganizer.domain

import com.pinnacle.smsorganizer.domain.classifier.SmsSegmentCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsSegmentCalculatorTest {

    @Test
    fun emptyText_returnsZeroSegmentsAnd160Remaining() {
        val info = SmsSegmentCalculator.calculate("")
        assertEquals(0, info.characterCount)
        assertEquals(0, info.segmentCount)
        assertEquals(160, info.remainingInCurrentSegment)
        assertFalse(info.isUnicode)
    }

    @Test
    fun gsm7SingleSegment_atExactBoundary160() {
        val text = "a".repeat(160)
        val info = SmsSegmentCalculator.calculate(text)
        assertEquals(160, info.characterCount)
        assertEquals(1, info.segmentCount)
        assertEquals(0, info.remainingInCurrentSegment)
        assertFalse(info.isUnicode)
    }

    @Test
    fun gsm7Multipart_switchesTo153PerSegmentAt161() {
        val text = "a".repeat(161)
        val info = SmsSegmentCalculator.calculate(text)
        assertEquals(161, info.characterCount)
        assertEquals(2, info.segmentCount)
        assertEquals(145, info.remainingInCurrentSegment) // 2*153 - 161 = 145
        assertFalse(info.isUnicode)
    }

    @Test
    fun gsm7ExtendedChar_countsAsTwoSeptets() {
        val info = SmsSegmentCalculator.calculate("€")
        assertEquals(2, info.characterCount)
        assertEquals(1, info.segmentCount)
        assertEquals(158, info.remainingInCurrentSegment)
        assertFalse(info.isUnicode)
    }

    @Test
    fun unicodeSingleSegment_atExactBoundary70() {
        val text = "नमस्ते" + "a".repeat(64)
        val info = SmsSegmentCalculator.calculate(text)
        assertEquals(70, info.characterCount)
        assertEquals(1, info.segmentCount)
        assertEquals(0, info.remainingInCurrentSegment)
        assertTrue(info.isUnicode)
    }

    @Test
    fun unicodeMultipart_switchesTo67PerSegmentAt71() {
        val text = "😀" + "a".repeat(69) // emoji is 2 UTF-16 code units => length 71
        val info = SmsSegmentCalculator.calculate(text)
        assertEquals(71, info.characterCount)
        assertEquals(2, info.segmentCount)
        assertEquals(63, info.remainingInCurrentSegment) // 2*67 - 71 = 63
        assertTrue(info.isUnicode)
    }
}
