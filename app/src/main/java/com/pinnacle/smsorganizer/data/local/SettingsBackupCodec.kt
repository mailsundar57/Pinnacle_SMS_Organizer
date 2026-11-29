package com.pinnacle.smsorganizer.data.local

import com.pinnacle.smsorganizer.data.model.SmsCategory

data class SettingsBackupPayload(
    val version: Int = 1,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val hideNotificationContentOnLockScreen: Boolean = true,
    val hideExpiredOtps: Boolean = false,
    val mutedCategories: Set<SmsCategory> = setOf(SmsCategory.PROMOTIONS),
    val categoryOverrides: Map<String, SmsCategory> = emptyMap(),
    val blockedSenders: List<String> = emptyList()
)

/**
 * Pure Kotlin, zero-dependency serializer/deserializer for user preferences, category overrides,
 * and blocked senders. Strictly excludes SMS content, message bodies, and OTP codes.
 */
object SettingsBackupCodec {

    private const val HEADER = "PINNACLE_SMS_BACKUP_V1"

    fun encode(payload: SettingsBackupPayload): String = buildString {
        appendLine(HEADER)
        appendLine("theme=${payload.themeMode.name}")
        appendLine("hide_lockscreen=${payload.hideNotificationContentOnLockScreen}")
        appendLine("hide_expired_otps=${payload.hideExpiredOtps}")
        appendLine("muted=${payload.mutedCategories.joinToString(",") { it.name }}")
        payload.categoryOverrides.entries.sortedBy { it.key }.forEach { (sender, category) ->
            appendLine("override=${escape(sender)}|${category.name}")
        }
        payload.blockedSenders.distinct().sorted().forEach { sender ->
            appendLine("blocked=${escape(sender)}")
        }
    }

    fun decode(raw: String): SettingsBackupPayload? {
        val lines = raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.isEmpty() || lines.first() != HEADER) return null

        var theme = ThemeMode.SYSTEM
        var hideLockscreen = true
        var hideExpiredOtps = false
        var muted: Set<SmsCategory> = setOf(SmsCategory.PROMOTIONS)
        val overrides = mutableMapOf<String, SmsCategory>()
        val blocked = mutableListOf<String>()

        for (line in lines.drop(1)) {
            val eqIdx = line.indexOf('=')
            if (eqIdx <= 0) continue
            val key = line.substring(0, eqIdx)
            val value = line.substring(eqIdx + 1)

            when (key) {
                "theme" -> theme = runCatching { ThemeMode.valueOf(value) }.getOrDefault(ThemeMode.SYSTEM)
                "hide_lockscreen" -> hideLockscreen = value.toBooleanStrictOrNull() ?: true
                "hide_expired_otps" -> hideExpiredOtps = value.toBooleanStrictOrNull() ?: false
                "muted" -> {
                    muted = value.split(',')
                        .filter { it.isNotBlank() }
                        .mapNotNull { runCatching { SmsCategory.valueOf(it) }.getOrNull() }
                        .toSet()
                }
                "override" -> {
                    val pipeIdx = value.lastIndexOf('|')
                    if (pipeIdx > 0) {
                        val sender = unescape(value.substring(0, pipeIdx))
                        val cat = runCatching { SmsCategory.valueOf(value.substring(pipeIdx + 1)) }.getOrNull()
                        if (sender.isNotBlank() && cat != null) {
                            overrides[sender] = cat
                        }
                    }
                }
                "blocked" -> {
                    val sender = unescape(value)
                    if (sender.isNotBlank()) blocked.add(sender)
                }
            }
        }

        return SettingsBackupPayload(
            version = 1,
            themeMode = theme,
            hideNotificationContentOnLockScreen = hideLockscreen,
            hideExpiredOtps = hideExpiredOtps,
            mutedCategories = muted,
            categoryOverrides = overrides,
            blockedSenders = blocked.distinct()
        )
    }

    private fun escape(value: String): String =
        value.replace("\\", "\\\\")
            .replace("\n", "\\n")
            .replace("|", "\\p")

    private fun unescape(value: String): String {
        val sb = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) {
                when (val next = value[i + 1]) {
                    '\\' -> sb.append('\\')
                    'n' -> sb.append('\n')
                    'p' -> sb.append('|')
                    else -> sb.append(next)
                }
                i += 2
            } else {
                sb.append(ch)
                i += 1
            }
        }
        return sb.toString()
    }
}
