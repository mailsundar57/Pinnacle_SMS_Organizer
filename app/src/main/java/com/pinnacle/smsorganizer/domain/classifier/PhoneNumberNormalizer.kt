package com.pinnacle.smsorganizer.domain.classifier

/**
 * Deterministic, locale-independent phone number normalizer.
 * Ensures "+91 98765 43210", "09876543210", and "98765-43210" map to the same canonical sender key
 * for category overrides, contact caching, and blocking, while preserving alphanumeric sender IDs.
 */
object PhoneNumberNormalizer {

    fun isNumericAddress(address: String): Boolean {
        val trimmed = address.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.any { it.isLetter() }) return false
        val digits = trimmed.filter { it.isDigit() }
        return digits.length >= 3
    }

    /**
     * Canonical comparison key:
     * - For phone numbers with >= 10 digits: last 10 digits (handles +91/+1/0 trunk prefixes).
     * - For short codes (3..9 digits): raw digits.
     * - For alphanumeric senders (e.g. "VK-HDFCBK"): trimmed uppercase.
     */
    fun canonicalKey(address: String): String {
        val trimmed = address.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.any { it.isLetter() }) {
            return trimmed.uppercase()
        }
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return trimmed.uppercase()
        return if (digits.length > 10) {
            digits.takeLast(10)
        } else {
            digits
        }
    }

    /**
     * Strips formatting characters while keeping leading '+' for dialing/SMS sending.
     */
    fun normalizeForDialing(address: String): String {
        val trimmed = address.trim()
        if (trimmed.isEmpty()) return ""
        val hasLeadingPlus = trimmed.startsWith("+")
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return trimmed
        return if (hasLeadingPlus) "+$digits" else digits
    }

    fun areSameSender(a: String, b: String): Boolean {
        val ka = canonicalKey(a)
        val kb = canonicalKey(b)
        return ka.isNotEmpty() && ka == kb
    }
}
