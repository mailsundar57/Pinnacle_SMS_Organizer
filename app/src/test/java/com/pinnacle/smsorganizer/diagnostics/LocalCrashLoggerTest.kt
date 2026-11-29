package com.pinnacle.smsorganizer.diagnostics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalCrashLoggerTest {

    @Test
    fun sanitizeText_redactsPhoneNumbersAndOtpsWhileKeepingStackLineNumbers() {
        val sample = """
            java.lang.IllegalStateException: Failed sending OTP 492019 to +91 98765 43210
                at com.pinnacle.smsorganizer.data.provider.SmsSender.sendSms(SmsSender.kt:142)
                at com.pinnacle.smsorganizer.MainActivity.onCreate(MainActivity.kt:35)
        """.trimIndent()

        val sanitized = LocalCrashLogger.sanitizeText(sample)
        assertFalse("OTP must be redacted", sanitized.contains("492019"))
        assertFalse("Phone number must be redacted", sanitized.contains("98765"))
        assertTrue("Redaction placeholder expected", sanitized.contains("[REDACTED]"))
        assertTrue("Stack trace line numbers must be preserved", sanitized.contains("SmsSender.kt:142"))
        assertTrue("Stack trace line numbers must be preserved", sanitized.contains("MainActivity.kt:35"))
    }

    @Test
    fun formatSanitizedCrash_includesMetadataAndSanitizedStack() {
        val ex = RuntimeException("Bad number +14155552671")
        val report = LocalCrashLogger.formatSanitizedCrash(
            threadName = "main",
            throwable = ex,
            androidVersion = "16 (API 36)",
            timestampMillis = 1_700_000_000_000L
        )
        assertTrue(report.contains("Android: 16 (API 36)"))
        assertTrue(report.contains("Thread: main"))
        assertFalse(report.contains("4155552671"))
    }
}
