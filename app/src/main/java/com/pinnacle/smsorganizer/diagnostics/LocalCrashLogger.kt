package com.pinnacle.smsorganizer.diagnostics

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Privacy-safe, offline local crash logger.
 * Because Pinnacle declares no INTERNET permission, this captures uncaught exceptions
 * locally with sensitive numeric patterns (phone numbers, OTPs, account numbers) redacted
 * so users can voluntarily share bug reports from Settings.
 */
object LocalCrashLogger {

    private const val LOG_FILE_NAME = "pinnacle_crash_log.txt"
    private const val MAX_LOG_BYTES = 64 * 1024

    // Redact any sequence of 4+ digits (OTPs, phone numbers, account numbers) in exception messages
    private val SENSITIVE_DIGITS_REGEX = Regex("""\+?\d[\d\-\s()]{3,16}\d|\b\d{4,}\b""")

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                writeCrash(appContext, thread.name, throwable)
            } catch (_: Throwable) {
                // Never interfere with default crash propagation
            } finally {
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    fun formatSanitizedCrash(
        threadName: String,
        throwable: Throwable,
        androidVersion: String = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val rawTrace = sw.toString()
        val sanitizedTrace = sanitizeText(rawTrace)
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(timestampMillis))
        return buildString {
            appendLine("=== Crash @ $time ===")
            appendLine("Android: $androidVersion")
            appendLine("Thread: $threadName")
            appendLine(sanitizedTrace.trimEnd())
            appendLine()
        }
    }

    fun sanitizeText(input: String): String {
        return input.lineSequence().joinToString("\n") { line ->
            // Preserve stack frame line numbers like "(Foo.kt:123)" while redacting numbers in messages
            if (line.trimStart().startsWith("at ")) {
                line
            } else {
                SENSITIVE_DIGITS_REGEX.replace(line, "[REDACTED]")
            }
        }
    }

    fun readLog(context: Context): String {
        val file = File(context.filesDir, LOG_FILE_NAME)
        return if (file.exists()) {
            try {
                file.readText()
            } catch (_: Exception) {
                ""
            }
        } else {
            ""
        }
    }

    fun clearLog(context: Context) {
        try {
            File(context.filesDir, LOG_FILE_NAME).delete()
        } catch (_: Exception) {
            // Ignore
        }
    }

    private fun writeCrash(context: Context, threadName: String, throwable: Throwable) {
        val file = File(context.filesDir, LOG_FILE_NAME)
        val entry = formatSanitizedCrash(threadName, throwable)
        val existing = if (file.exists()) file.readText() else ""
        val combined = (existing + entry)
        val trimmed = if (combined.length > MAX_LOG_BYTES) {
            combined.takeLast(MAX_LOG_BYTES)
        } else {
            combined
        }
        file.writeText(trimmed)
    }
}
