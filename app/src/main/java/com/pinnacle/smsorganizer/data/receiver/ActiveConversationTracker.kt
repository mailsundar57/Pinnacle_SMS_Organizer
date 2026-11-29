package com.pinnacle.smsorganizer.data.receiver

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import java.util.concurrent.atomic.AtomicLong

/**
 * Tracks the currently visible conversation thread so incoming SMS notifications
 * can be suppressed for the active thread and dismissed deterministically when opened.
 */
object ActiveConversationTracker {

    private const val NO_ACTIVE_THREAD = -1L
    private val activeThreadId = AtomicLong(NO_ACTIVE_THREAD)

    fun setActiveThread(threadId: Long?) {
        activeThreadId.set(threadId ?: NO_ACTIVE_THREAD)
    }

    fun getActiveThread(): Long? {
        val current = activeThreadId.get()
        return if (current == NO_ACTIVE_THREAD) null else current
    }

    fun isThreadActive(threadId: Long): Boolean {
        return threadId > 0L && activeThreadId.get() == threadId
    }

    /**
     * Deterministic notification ID per thread so notifications update in-place
     * and can be reliably cancelled when the user opens or reads the conversation.
     */
    fun notificationIdForThread(threadId: Long): Int {
        return (threadId.hashCode() and 0x7FFFFFFF).coerceAtLeast(1)
    }

    fun cancelNotificationForThread(context: Context, threadId: Long) {
        if (threadId <= 0L) return
        NotificationThreadHistory.clear(threadId)
        try {
            NotificationManagerCompat.from(context).cancel(notificationIdForThread(threadId))
        } catch (_: SecurityException) {
            // Safe to ignore if notifications are disabled.
        }
    }
}
