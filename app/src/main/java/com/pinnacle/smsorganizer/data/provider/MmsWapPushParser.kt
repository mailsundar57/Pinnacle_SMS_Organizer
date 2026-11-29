package com.pinnacle.smsorganizer.data.provider

import java.nio.charset.StandardCharsets

data class MmsNotificationInd(
    val contentLocation: String,
    val transactionId: String?,
    val fromAddress: String?
)

/**
 * Lightweight, zero-dependency OMA-TS-MMS-ENC parser for incoming WAP Push
 * MMS Notification Indication (m-notification-ind, X-Mms-Message-Type = 0x82) PDUs.
 * Extracts the carrier Content-Location URL so Android's SmsManager.downloadMultimediaMessage
 * can fetch the incoming MMS instead of silently dropping it.
 */
object MmsWapPushParser {

    private const val HEADER_CONTENT_LOCATION = 0x83
    private const val HEADER_FROM = 0x89
    private const val HEADER_MESSAGE_TYPE = 0x8C
    private const val HEADER_TRANSACTION_ID = 0x98
    private const val MESSAGE_TYPE_NOTIFICATION_IND = 0x82

    fun parseNotificationInd(pdu: ByteArray?): MmsNotificationInd? {
        if (pdu == null || pdu.size < 4) return null

        var index = 0
        var isNotificationInd = false
        var contentLocation: String? = null
        var transactionId: String? = null
        var fromAddress: String? = null

        while (index < pdu.size) {
            val field = pdu[index].toInt() and 0xFF
            index++
            if (index >= pdu.size) break

            when (field) {
                HEADER_MESSAGE_TYPE -> {
                    val value = pdu[index].toInt() and 0xFF
                    index++
                    if (value == MESSAGE_TYPE_NOTIFICATION_IND) {
                        isNotificationInd = true
                    } else {
                        return null
                    }
                }

                HEADER_TRANSACTION_ID -> {
                    val (str, nextIdx) = readNullTerminatedString(pdu, index)
                    transactionId = str
                    index = nextIdx
                }

                HEADER_CONTENT_LOCATION -> {
                    val (str, nextIdx) = readNullTerminatedString(pdu, index)
                    contentLocation = str
                    index = nextIdx
                }

                HEADER_FROM -> {
                    // Value-length followed by address-present-token (0x80) + encoded-string-value
                    val (valueLen, lenEnd) = readValueLength(pdu, index)
                    val endOfFrom = (lenEnd + valueLen).coerceAtMost(pdu.size)
                    if (lenEnd < endOfFrom) {
                        val token = pdu[lenEnd].toInt() and 0xFF
                        if (token == 0x80 && lenEnd + 1 < endOfFrom) {
                            var strStart = lenEnd + 1
                            // Skip optional charset short-integer if present (high bit set)
                            if (strStart < endOfFrom && (pdu[strStart].toInt() and 0x80) != 0) {
                                strStart++
                            }
                            val raw = readNullTerminatedString(pdu, strStart, endOfFrom).first
                            fromAddress = raw.substringBefore("/TYPE=").takeIf { it.isNotBlank() }
                        }
                    }
                    index = endOfFrom
                }

                else -> {
                    // Fallback scan: if we encounter an unknown header, advance safely
                    val nextByte = pdu[index].toInt() and 0xFF
                    index = when {
                        // Short-integer value (bit 7 set)
                        (nextByte and 0x80) != 0 -> index + 1
                        // Value-length encoded field (0..31)
                        nextByte <= 31 -> {
                            val (len, afterLen) = readValueLength(pdu, index)
                            (afterLen + len).coerceAtMost(pdu.size)
                        }
                        // Text-string value terminated by 0x00
                        else -> readNullTerminatedString(pdu, index).second
                    }
                }
            }
        }

        // Fallback URL scan if carrier added non-standard extension headers before Content-Location
        if (contentLocation.isNullOrBlank()) {
            contentLocation = findHttpUrlFallback(pdu)
        }

        val url = contentLocation?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
            ?: return null

        if (!isNotificationInd && transactionId == null) {
            return null
        }

        return MmsNotificationInd(
            contentLocation = url,
            transactionId = transactionId?.takeIf { it.isNotBlank() },
            fromAddress = fromAddress
        )
    }

    private fun readNullTerminatedString(
        data: ByteArray,
        start: Int,
        limit: Int = data.size
    ): Pair<String, Int> {
        var i = start
        while (i < limit && data[i].toInt() != 0) {
            i++
        }
        val str = if (i > start) {
            String(data, start, i - start, StandardCharsets.UTF_8)
        } else {
            ""
        }
        val next = if (i < limit && data[i].toInt() == 0) i + 1 else i
        return str to next
    }

    private fun readValueLength(data: ByteArray, start: Int): Pair<Int, Int> {
        if (start >= data.size) return 0 to start
        val first = data[start].toInt() and 0xFF
        if (first < 31) {
            return first to (start + 1)
        }
        if (first == 31) {
            // uintvar
            var result = 0
            var idx = start + 1
            while (idx < data.size) {
                val b = data[idx].toInt() and 0xFF
                idx++
                result = (result shl 7) or (b and 0x7F)
                if ((b and 0x80) == 0) break
            }
            return result to idx
        }
        return 0 to (start + 1)
    }

    private fun findHttpUrlFallback(data: ByteArray): String? {
        val ascii = String(data, StandardCharsets.ISO_8859_1)
        val start = ascii.indexOf("http://", ignoreCase = true)
            .takeIf { it >= 0 }
            ?: ascii.indexOf("https://", ignoreCase = true).takeIf { it >= 0 }
            ?: return null
        var end = start
        while (end < ascii.length && ascii[end].code in 0x21..0x7E) {
            end++
        }
        return ascii.substring(start, end)
    }
}
