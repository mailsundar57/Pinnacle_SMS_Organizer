package com.pinnacle.smsorganizer.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Persists deterministic on-device classification per message ID so large inboxes (10k-50k+ SMS)
 * only run regex classification on newly arrived messages instead of re-classifying everything on cold start.
 * Note: Never stores message body text or extracted OTP codes.
 */
@Entity(tableName = "message_classifications")
data class MessageClassificationEntity(
    @PrimaryKey
    val messageId: Long,
    val category: String,
    val bodyHash: Int
)
