package com.pinnacle.smsorganizer.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BlockedSenderDao {

    @Query("SELECT * FROM blocked_senders ORDER BY blockedAt DESC")
    fun observeAllBlocked(): Flow<List<BlockedSenderEntity>>

    @Query("SELECT * FROM blocked_senders")
    suspend fun getAllBlocked(): List<BlockedSenderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun block(entity: BlockedSenderEntity)

    @Query("DELETE FROM blocked_senders WHERE canonicalKey = :canonicalKey")
    suspend fun unblock(canonicalKey: String)
}
