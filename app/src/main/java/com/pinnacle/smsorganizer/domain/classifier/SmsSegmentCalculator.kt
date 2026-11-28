package com.pinnacle.smsorganizer.domain.classifier

data class SmsSegmentInfo(
    val characterCount: Int,
    val segmentCount: Int,
    val remainingInCurrentSegment: Int,
    val isUnicode: Boolean
)

/**
 * Deterministic SMS segment calculator following 3GPP TS 23.038 (GSM-7) and UCS-2 rules.
 * - GSM-7: 160 chars for single SMS, 153 chars per part for multipart SMS.
 * - UCS-2 (Unicode/emoji/non-GSM): 70 chars for single SMS, 67 chars per part for multipart SMS.
 */
object SmsSegmentCalculator {

    private const val GSM7_SINGLE_LIMIT = 160
    private const val GSM7_MULTI_LIMIT = 153
    private const val UCS2_SINGLE_LIMIT = 70
    private const val UCS2_MULTI_LIMIT = 67

    private val GSM7_BASIC_CHARS: Set<Char> = (
        "@£\$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞÆæßÉ !\"#¤%&'()*+,-./0123456789:;<=>?¡" +
            "ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§¿abcdefghijklmnopqrstuvwxyzäöñüà"
        ).toSet()

    private val GSM7_EXTENDED_CHARS: Set<Char> = setOf('^', '{', '}', '\\', '[', '~', ']', '|', '€')

    fun calculate(text: String): SmsSegmentInfo {
        if (text.isEmpty()) {
            return SmsSegmentInfo(
                characterCount = 0,
                segmentCount = 0,
                remainingInCurrentSegment = GSM7_SINGLE_LIMIT,
                isUnicode = false
            )
        }

        var isUnicode = false
        var septetCount = 0
        for (ch in text) {
            when {
                ch in GSM7_BASIC_CHARS -> septetCount += 1
                ch in GSM7_EXTENDED_CHARS -> septetCount += 2
                else -> {
                    isUnicode = true
                    break
                }
            }
        }

        return if (isUnicode) {
            val len = text.length
            if (len <= UCS2_SINGLE_LIMIT) {
                SmsSegmentInfo(len, 1, UCS2_SINGLE_LIMIT - len, true)
            } else {
                val segments = (len + UCS2_MULTI_LIMIT - 1) / UCS2_MULTI_LIMIT
                val remaining = (segments * UCS2_MULTI_LIMIT) - len
                SmsSegmentInfo(len, segments, remaining, true)
            }
        } else {
            if (septetCount <= GSM7_SINGLE_LIMIT) {
                SmsSegmentInfo(septetCount, 1, GSM7_SINGLE_LIMIT - septetCount, false)
            } else {
                val segments = (septetCount + GSM7_MULTI_LIMIT - 1) / GSM7_MULTI_LIMIT
                val remaining = (segments * GSM7_MULTI_LIMIT) - septetCount
                SmsSegmentInfo(septetCount, segments, remaining, false)
            }
        }
    }
}
