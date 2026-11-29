package com.pinnacle.smsorganizer.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CategoryOverrideEntity::class,
        ThreadStateEntity::class,
        BlockedSenderEntity::class,
        MessageClassificationEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class SmsDatabase : RoomDatabase() {

    abstract fun categoryOverrideDao(): CategoryOverrideDao
    abstract fun threadStateDao(): ThreadStateDao
    abstract fun blockedSenderDao(): BlockedSenderDao
    abstract fun messageClassificationDao(): MessageClassificationDao

    companion object {
        @Volatile
        private var INSTANCE: SmsDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE thread_states ADD COLUMN isArchived INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE thread_states ADD COLUMN draftText TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `blocked_senders` (
                        `canonicalKey` TEXT NOT NULL,
                        `displayAddress` TEXT NOT NULL,
                        `blockedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`canonicalKey`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `message_classifications` (
                        `messageId` INTEGER NOT NULL,
                        `category` TEXT NOT NULL,
                        `bodyHash` INTEGER NOT NULL,
                        PRIMARY KEY(`messageId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)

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
