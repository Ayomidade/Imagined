package com.ayomidade.journal.android.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.ayomidade.journal.android.security.DatabaseKeyManager
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        EntryEntity::class,
        TagEntity::class,
        EntryTagCrossRef::class,
        AttachmentEntity::class,
        DraftEntity::class,
        EntryFtsEntity::class,
        TemplateEntity::class,
        BackupDestinationEntity::class,
    ],
    version = 9,
    exportSchema = true,
)
abstract class JournalDatabase : RoomDatabase() {
    abstract fun entryDao(): EntryDao
    abstract fun draftDao(): DraftDao
    abstract fun attachmentDao(): AttachmentDao
    abstract fun templateDao(): TemplateDao
    abstract fun backupDestinationDao(): BackupDestinationDao

    companion object {
        const val VERSION = 9
        const val DATABASE_NAME = "ayomidade_journal.db"

        fun buildEncrypted(
            context: Context,
            keyManager: DatabaseKeyManager,
        ): JournalDatabase {
            System.loadLibrary("sqlcipher")
            val passphrase = keyManager.getOrCreatePassphrase()
            // clearPassphrase = true zeroes the buffer once SQLCipher opens the database.
            val factory = SupportOpenHelperFactory(passphrase, null, true)
            return Room.databaseBuilder(
                context.applicationContext,
                JournalDatabase::class.java,
                DATABASE_NAME,
            )
                .openHelperFactory(factory)
                .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
                .build()
        }

        /** Unencrypted in-memory instance for JVM/Robolectric unit tests where native libsqlcipher is absent. */
        fun buildInMemory(context: Context): JournalDatabase {
            return Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                JournalDatabase::class.java,
            )
                .allowMainThreadQueries()
                .build()
        }
    }
}
