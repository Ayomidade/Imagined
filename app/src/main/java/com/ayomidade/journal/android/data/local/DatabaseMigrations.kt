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

    /**
     * Adds pinnedAt (with index) to entries and creates the templates table for reusable outlines.
     */
    val MIGRATION_4_5: Migration = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `entries` ADD COLUMN `pinnedAt` INTEGER")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_entries_pinnedAt` ON `entries` (`pinnedAt`)")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `templates` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `uuid` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `body` TEXT NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL,
                    `sortOrder` INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_templates_uuid` ON `templates` (`uuid`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_templates_sortOrder_id` ON `templates` (`sortOrder`, `id`)")
        }
    }

    /**
     * Adds hidden flag (with index) to entries so private vault entries stay filtered out in SQL.
     */
    val MIGRATION_5_6: Migration = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `entries` ADD COLUMN `hidden` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_entries_hidden` ON `entries` (`hidden`)")
        }
    }

    /**
     * Adds local-only backup_destinations table for SAF folders and linked cloud files.
     * This table is intentionally excluded from backup archives.
     */
    val MIGRATION_6_7: Migration = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `backup_destinations` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `type` TEXT NOT NULL,
                    `label` TEXT NOT NULL,
                    `uri` TEXT NOT NULL,
                    `lastAttemptAt` INTEGER,
                    `lastSuccessAt` INTEGER,
                    `lastStatus` TEXT NOT NULL,
                    `lastSizeBytes` INTEGER,
                    `keepCount` INTEGER NOT NULL,
                    `enabled` INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_backup_destinations_uri` ON `backup_destinations` (`uri`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_backup_destinations_type_enabled` ON `backup_destinations` (`type`, `enabled`)")
        }
    }

    val ALL_MIGRATIONS: Array<Migration> = arrayOf(
        MIGRATION_1_2,
        MIGRATION_2_3,
        MIGRATION_3_4,
        MIGRATION_4_5,
        MIGRATION_5_6,
        MIGRATION_6_7,
    )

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
