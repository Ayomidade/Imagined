package com.ayomidade.journal.android.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.util.UUID

/**
 * Explicit Room migrations. Destructive migration is intentionally disabled so user journal data
 * is never silently dropped during schema updates.
 */
object DatabaseMigrations {

    /**
     * Adds stable, globally unique UUID columns to entries and tags, backfilling all existing rows
     * before adding unique indexes so restore and merge can match records across devices.
     */
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE entries ADD COLUMN uuid TEXT NOT NULL DEFAULT ''")
            backfillUuids(db, tableName = "entries")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_entries_uuid ON entries (uuid)")

            db.execSQL("ALTER TABLE tags ADD COLUMN uuid TEXT NOT NULL DEFAULT ''")
            backfillUuids(db, tableName = "tags")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_tags_uuid ON tags (uuid)")
        }
    }

    /**
     * Recreates the previously unused attachments table with UUID, nullable entry/draft ownership
     * (SET NULL on entry delete so undo can recover attachments), MIME type, plaintext byteSize,
     * dimensions, duration, SHA-256 digest, and lifecycle state columns.
     */
    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("DROP TABLE IF EXISTS attachments")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `attachments` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `uuid` TEXT NOT NULL,
                    `entryId` INTEGER,
                    `draftKey` INTEGER,
                    `type` TEXT NOT NULL,
                    `mimeType` TEXT NOT NULL,
                    `byteSize` INTEGER NOT NULL,
                    `durationMs` INTEGER,
                    `width` INTEGER,
                    `height` INTEGER,
                    `sha256` TEXT NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `state` TEXT NOT NULL,
                    `pendingDeleteAt` INTEGER,
                    `isFileMissing` INTEGER NOT NULL,
                    FOREIGN KEY(`entryId`) REFERENCES `entries`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_attachments_uuid` ON `attachments` (`uuid`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_attachments_entryId` ON `attachments` (`entryId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_attachments_draftKey` ON `attachments` (`draftKey`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_attachments_state` ON `attachments` (`state`)")
        }
    }

    /**
     * Adds composite indexes for covering calendar month summaries, keyset-paginated search/timeline
     * ordering, and fast photo/audio filter existence checks.
     */
    val MIGRATION_3_4: Migration = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_entries_entryDate_mood` ON `entries` (`entryDate`, `mood`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_entries_entryDate_createdAt_id` ON `entries` (`entryDate`, `createdAt`, `id`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_attachments_entryId_state_type` ON `attachments` (`entryId`, `state`, `type`)")
        }
    }

    val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)

    private fun backfillUuids(db: SupportSQLiteDatabase, tableName: String) {
        val ids = mutableListOf<Long>()
        db.query("SELECT id FROM $tableName").use { cursor ->
            while (cursor.moveToNext()) {
                ids.add(cursor.getLong(0))
            }
        }
        val statement = db.compileStatement("UPDATE $tableName SET uuid = ? WHERE id = ?")
        try {
            for (id in ids) {
                statement.clearBindings()
                statement.bindString(1, UUID.randomUUID().toString())
                statement.bindLong(2, id)
                statement.executeUpdateDelete()
            }
        } finally {
            statement.close()
        }
    }
}
