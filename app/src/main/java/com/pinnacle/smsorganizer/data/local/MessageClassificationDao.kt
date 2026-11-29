package com.pinnacle.smsorganizer.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface MessageClassificationDao {

    @Query("SELECT * FROM message_classifications")
    suspend fun getAll(): List<MessageClassificationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<MessageClassificationEntity>)

    @Query("DELETE FROM message_classifications WHERE messageId = :messageId")
    suspend fun deleteById(messageId: Long)

    @Query("DELETE FROM message_classifications")
    suspend fun clearAll()
}
