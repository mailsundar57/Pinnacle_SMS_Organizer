package com.pinnacle.smsorganizer.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "blocked_senders")
data class BlockedSenderEntity(
    @PrimaryKey
    val canonicalKey: String,
    val displayAddress: String,
    val blockedAt: Long = System.currentTimeMillis()
)
