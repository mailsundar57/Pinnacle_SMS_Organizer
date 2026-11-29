package com.pinnacle.smsorganizer.domain

import com.pinnacle.smsorganizer.data.local.SettingsBackupCodec
import com.pinnacle.smsorganizer.data.local.SettingsBackupPayload
import com.pinnacle.smsorganizer.data.local.ThemeMode
import com.pinnacle.smsorganizer.data.model.SmsCategory
import com.pinnacle.smsorganizer.data.model.SmsMessage
import com.pinnacle.smsorganizer.data.model.TransactionInfo
import com.pinnacle.smsorganizer.data.model.TransactionType
import com.pinnacle.smsorganizer.domain.classifier.TransactionSummaryCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class TransactionSummaryAndBackupTest {

    @Test
    fun transactionSummary_aggregatesCurrentMonthAndIgnoresOlderMonths() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 20, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nov = cal.timeInMillis
        val oct = (cal.clone() as Calendar).apply { set(2026, Calendar.OCTOBER, 20) }.timeInMillis

        val messages = listOf(
            SmsMessage(
                id = 1, threadId = 1, address = "HDFCBK", body = "Debit 1", date = nov,
                category = SmsCategory.TRANSACTIONS,
                transactionInfo = TransactionInfo(1500.0, "₹", TransactionType.DEBIT, "XX1234", null, null)
            ),
            SmsMessage(
                id = 2, threadId = 2, address = "ICICIB", body = "Debit 2", date = nov - 1000,
                category = SmsCategory.TRANSACTIONS,
                transactionInfo = TransactionInfo(500.5, "₹", TransactionType.DEBIT, "XX5678", null, null)
            ),
            SmsMessage(
                id = 3, threadId = 3, address = "HDFCBK", body = "Salary", date = nov - 2000,
                category = SmsCategory.TRANSACTIONS,
                transactionInfo = TransactionInfo(50000.0, "₹", TransactionType.CREDIT, "XX1234", null, null)
            ),
            SmsMessage(
                id = 4, threadId = 4, address = "HDFCBK", body = "Old October debit", date = oct,
                category = SmsCategory.TRANSACTIONS,
                transactionInfo = TransactionInfo(9999.0, "₹", TransactionType.DEBIT, "XX1234", null, null)
            )
        )

        val summaries = TransactionSummaryCalculator.summarizeCurrentMonth(messages, nowMillis = nov)
        assertEquals(1, summaries.size)
        val inr = summaries.first()
        assertEquals("₹", inr.currency)
        assertEquals(2000.5, inr.totalDebited, 0.01)
        assertEquals(50000.0, inr.totalCredited, 0.01)
        assertEquals(3, inr.transactionCount)
    }

    @Test
    fun settingsBackupCodec_roundTripsCleanlyAndEscapesSpecialChars() {
        val original = SettingsBackupPayload(
            themeMode = ThemeMode.DARK,
            hideNotificationContentOnLockScreen = false,
            hideExpiredOtps = true,
            mutedCategories = setOf(SmsCategory.PROMOTIONS, SmsCategory.OTHER),
            categoryOverrides = mapOf(
                "HDFCBK" to SmsCategory.TRANSACTIONS,
                "WEIRD|SENDER\\1" to SmsCategory.PERSONAL
            ),
            blockedSenders = listOf("+919876543210", "SPAM|CO")
        )

        val encoded = SettingsBackupCodec.encode(original)
        val decoded = SettingsBackupCodec.decode(encoded)

        assertNotNull(decoded)
        assertEquals(original.themeMode, decoded?.themeMode)
        assertEquals(original.hideNotificationContentOnLockScreen, decoded?.hideNotificationContentOnLockScreen)
        assertEquals(original.hideExpiredOtps, decoded?.hideExpiredOtps)
        assertEquals(original.mutedCategories, decoded?.mutedCategories)
        assertEquals(original.categoryOverrides, decoded?.categoryOverrides)
        assertEquals(original.blockedSenders.sorted(), decoded?.blockedSenders?.sorted())
    }

    @Test
    fun settingsBackupCodec_rejectsInvalidFileHeader() {
        assertNull(SettingsBackupCodec.decode("random garbage"))
        assertNull(SettingsBackupCodec.decode(""))
    }
}
