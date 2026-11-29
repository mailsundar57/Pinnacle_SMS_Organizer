package com.pinnacle.smsorganizer.domain.classifier

enum class DetectedEntityType {
    URL,
    EMAIL,
    PHONE
}

data class DetectedEntity(
    val type: DetectedEntityType,
    val text: String,
    val start: Int,
    val end: Int,
    val normalizedTarget: String
)

/**
 * Pure, deterministic detector for URLs, email addresses, and phone numbers inside SMS text.
 * Used to highlight clickable entities and show a domain-confirmation prompt before opening web links.
 */
object MessageLinkExtractor {

    private val URL_REGEX = Regex(
        """(?i)\b((?:https?://|www\.)[^\s<>()"\]]+[^\s<>()"\],.?!:;])"""
    )
    private val EMAIL_REGEX = Regex(
        """(?i)\b([A-Z0-9._%+\-]+@[A-Z0-9.\-]+\.[A-Z]{2,})\b"""
    )
    private val PHONE_REGEX = Regex(
        """(?<!\d)(\+?\d[\d\-\s()]{7,16}\d)(?!\d)"""
    )

    fun extract(body: String): List<DetectedEntity> {
        if (body.isBlank()) return emptyList()
        val raw = mutableListOf<DetectedEntity>()

        URL_REGEX.findAll(body).forEach { match ->
            val value = match.value
            val target = if (value.startsWith("http://", true) || value.startsWith("https://", true)) {
                value
            } else {
                "https://$value"
            }
            raw.add(
                DetectedEntity(
                    type = DetectedEntityType.URL,
                    text = value,
                    start = match.range.first,
                    end = match.range.last + 1,
                    normalizedTarget = target
                )
            )
        }

        EMAIL_REGEX.findAll(body).forEach { match ->
            raw.add(
                DetectedEntity(
                    type = DetectedEntityType.EMAIL,
                    text = match.value,
                    start = match.range.first,
                    end = match.range.last + 1,
                    normalizedTarget = "mailto:${match.value}"
                )
            )
        }

        PHONE_REGEX.findAll(body).forEach { match ->
            val digits = match.value.filter { it.isDigit() }
            if (digits.length in 8..15) {
                raw.add(
                    DetectedEntity(
                        type = DetectedEntityType.PHONE,
                        text = match.value,
                        start = match.range.first,
                        end = match.range.last + 1,
                        normalizedTarget = "tel:${PhoneNumberNormalizer.normalizeForDialing(match.value)}"
                    )
                )
            }
        }

        // Resolve overlaps (URL > EMAIL > PHONE)
        val sorted = raw.sortedWith(compareBy<DetectedEntity> { it.start }.thenBy { it.type.ordinal })
        val result = mutableListOf<DetectedEntity>()
        var lastEnd = -1
        for (entity in sorted) {
            if (entity.start >= lastEnd) {
                result.add(entity)
                lastEnd = entity.end
            }
        }
        return result
    }

    fun extractHostForDisplay(url: String): String {
        val withoutScheme = url.substringAfter("://", url)
        return withoutScheme.substringBefore('/').substringBefore('?').substringBefore('#')
    }
}
