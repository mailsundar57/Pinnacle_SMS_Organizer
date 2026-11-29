package com.pinnacle.smsorganizer.data

import com.pinnacle.smsorganizer.data.receiver.ActiveConversationTracker
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ActiveConversationTrackerTest {

    @Before
    fun setup() {
        ActiveConversationTracker.setActiveThread(null)
    }

    @After
    fun teardown() {
        ActiveConversationTracker.setActiveThread(null)
    }

    @Test
    fun tracksActiveThreadAndClearsCleanly() {
        assertNull(ActiveConversationTracker.getActiveThread())
        assertFalse(ActiveConversationTracker.isThreadActive(42L))

        ActiveConversationTracker.setActiveThread(42L)
        assertEquals(42L, ActiveConversationTracker.getActiveThread())
        assertTrue(ActiveConversationTracker.isThreadActive(42L))
        assertFalse(ActiveConversationTracker.isThreadActive(99L))

        ActiveConversationTracker.setActiveThread(null)
        assertNull(ActiveConversationTracker.getActiveThread())
        assertFalse(ActiveConversationTracker.isThreadActive(42L))
    }

    @Test
    fun notificationIdIsDeterministicAndPositive() {
        val id1 = ActiveConversationTracker.notificationIdForThread(101L)
        val id2 = ActiveConversationTracker.notificationIdForThread(101L)
        val id3 = ActiveConversationTracker.notificationIdForThread(202L)

        assertEquals(id1, id2)
        assertNotEquals(id1, id3)
        assertTrue(id1 > 0)
        assertTrue(id3 > 0)
    }
}
