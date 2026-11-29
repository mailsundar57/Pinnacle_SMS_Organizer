package com.pinnacle.smsorganizer.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

@Database(
    entities = [
        CategoryOverrideEntity::class,
        ThreadStateEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class SmsDatabase : RoomDatabase() {

    abstract fun categoryOverrideDao(): CategoryOverrideDao
    abstract fun threadStateDao(): ThreadStateDao

    companion object {
        @Volatile
        private var INSTANCE: SmsDatabase? = null

        val MIGRATIONS: Array<Migration> = emptyArray()

        fun getInstance(context: Context): SmsDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    SmsDatabase::class.java,
                    "pinnacle_sms_organizer.db"
                )
                    .addMigrations(*MIGRATIONS)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
