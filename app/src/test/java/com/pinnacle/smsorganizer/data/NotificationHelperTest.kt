package com.pinnacle.smsorganizer.data

import com.pinnacle.smsorganizer.data.model.SmsCategory
import com.pinnacle.smsorganizer.data.receiver.NotificationChannelConfig
import com.pinnacle.smsorganizer.data.receiver.NotificationThreadHistory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NotificationHelperTest {

    @Before
    fun setup() {
        NotificationThreadHistory.clearAll()
    }

    @After
    fun tearDown() {
        NotificationThreadHistory.clearAll()
    }

    @Test
    fun everyCategoryHasUniqueNotificationChannel() {
        val specs = NotificationChannelConfig.allSpecs()
        assertEquals(SmsCategory.entries.size, specs.size)
        assertEquals(specs.size, specs.map { it.channelId }.toSet().size)
        assertEquals(NotificationChannelConfig.CHANNEL_OTPS, NotificationChannelConfig.specFor(SmsCategory.OTPS).channelId)
        assertEquals(NotificationChannelConfig.CHANNEL_PROMOTIONS, NotificationChannelConfig.specFor(SmsCategory.PROMOTIONS).channelId)
    }

    @Test
    fun threadHistoryStacksUpToFiveMessagesAndClearsPerThread() {
        repeat(7) { i ->
            NotificationThreadHistory.append(10L, "Alice", "Msg $i", 1000L + i)
        }
        val stacked = NotificationThreadHistory.append(10L, "Alice", "Msg 7", 2000L)
        assertEquals(5, stacked.size)
        assertEquals("Msg 3", stacked.first().body)
        assertEquals("Msg 7", stacked.last().body)

        // Independent thread unaffected
        val other = NotificationThreadHistory.append(20L, "Bob", "Hello", 3000L)
        assertEquals(1, other.size)

        NotificationThreadHistory.clear(10L)
        val afterClear = NotificationThreadHistory.append(10L, "Alice", "Fresh", 4000L)
        assertEquals(1, afterClear.size)
        assertTrue(afterClear.first().body == "Fresh")
    }
}
