package com.ayomidade.journal.android.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ayomidade.journal.android.i18n.TextNormalizer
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

    /**
     * Adds letter columns and index to entries so sealed letters can be filtered out in SQL.
     */
    val MIGRATION_7_8: Migration = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `entries` ADD COLUMN `kind` TEXT NOT NULL DEFAULT 'ENTRY'")
            db.execSQL("ALTER TABLE `entries` ADD COLUMN `sealedUntil` TEXT")
            db.execSQL("ALTER TABLE `entries` ADD COLUMN `sealedAt` INTEGER")
            db.execSQL("ALTER TABLE `entries` ADD COLUMN `openedAt` INTEGER")
            db.execSQL("ALTER TABLE `entries` ADD COLUMN `openedEarly` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `entries` ADD COLUMN `label` TEXT")
            db.execSQL("ALTER TABLE `entries` ADD COLUMN `moodNow` INTEGER")
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_entries_kind_openedAt_sealedUntil` ON `entries` (`kind`, `openedAt`, `sealedUntil`)",
            )
        }
    }

    /**
     * Re-normalizes tag keys using diacritic-insensitive folding (merging any colliding tags
     * safely while keeping the earliest tag row) and rebuilds entries_fts with diacritic-folded
     * text so queries like "se" match "ṣe" and "odo" match "ọdọ" on every SQLCipher build.
     * Unopened sealed letters remain excluded from entries_fts.
     */
    val MIGRATION_8_9: Migration = object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            class TagRow(val id: Long, val name: String, val oldNormalized: String)
            val tags = mutableListOf<TagRow>()
            db.query("SELECT id, name, normalizedName FROM tags ORDER BY id ASC").use { c ->
                while (c.moveToNext()) {
                    tags.add(TagRow(c.getLong(0), c.getString(1), c.getString(2)))
                }
            }
            val winnerByKey = LinkedHashMap<String, TagRow>()
            val duplicateToWinner = mutableListOf<Pair<Long, Long>>()
            for (tag in tags) {
                val newKey = TextNormalizer.normalizeTagKey(tag.name)
                val existing = winnerByKey[newKey]
                if (existing == null) {
                    winnerByKey[newKey] = tag
                } else {
                    duplicateToWinner.add(tag.id to existing.id)
                }
            }
            if (duplicateToWinner.isNotEmpty()) {
                val insertLink = db.compileStatement(
                    "INSERT OR IGNORE INTO entry_tags (entryId, tagId) SELECT entryId, ? FROM entry_tags WHERE tagId = ?",
                )
                val deleteLinks = db.compileStatement("DELETE FROM entry_tags WHERE tagId = ?")
                val deleteTag = db.compileStatement("DELETE FROM tags WHERE id = ?")
                try {
                    for ((dupId, winnerId) in duplicateToWinner) {
                        insertLink.clearBindings()
                        insertLink.bindLong(1, winnerId)
                        insertLink.bindLong(2, dupId)
                        insertLink.executeInsert()

                        deleteLinks.clearBindings()
                        deleteLinks.bindLong(1, dupId)
                        deleteLinks.executeUpdateDelete()

                        deleteTag.clearBindings()
                        deleteTag.bindLong(1, dupId)
                        deleteTag.executeUpdateDelete()
                    }
                } finally {
                    insertLink.close()
                    deleteLinks.close()
                    deleteTag.close()
                }
            }
            val updateTag = db.compileStatement("UPDATE tags SET normalizedName = ? WHERE id = ?")
            try {
                for ((newKey, winner) in winnerByKey) {
                    if (winner.oldNormalized != newKey) {
                        updateTag.clearBindings()
                        updateTag.bindString(1, "\u0000mig89_${winner.id}")
                        updateTag.bindLong(2, winner.id)
                        updateTag.executeUpdateDelete()
                    }
                }
                for ((newKey, winner) in winnerByKey) {
                    if (winner.oldNormalized != newKey) {
                        updateTag.clearBindings()
                        updateTag.bindString(1, newKey)
                        updateTag.bindLong(2, winner.id)
                        updateTag.executeUpdateDelete()
                    }
                }
            } finally {
                updateTag.close()
            }

            val tagNameById = HashMap<Long, String>()
            db.query("SELECT id, name FROM tags").use { c ->
                while (c.moveToNext()) {
                    tagNameById[c.getLong(0)] = c.getString(1)
                }
            }
            val tagNamesByEntry = HashMap<Long, MutableList<String>>()
            db.query("SELECT entryId, tagId FROM entry_tags").use { c ->
                while (c.moveToNext()) {
                    val name = tagNameById[c.getLong(1)] ?: continue
                    tagNamesByEntry.getOrPut(c.getLong(0)) { mutableListOf() }.add(name)
                }
            }
            db.execSQL("DELETE FROM entries_fts")
            val insertFts = db.compileStatement(
                "INSERT INTO entries_fts (docid, title, body, tags) VALUES (?, ?, ?, ?)",
            )
            try {
                db.query(
                    "SELECT id, title, body FROM entries WHERE kind != 'LETTER' OR openedAt IS NOT NULL",
                ).use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        val title = c.getString(1)
                        val body = c.getString(2)
                        val joinedTags = tagNamesByEntry[id].orEmpty().joinToString(" ")
                        insertFts.clearBindings()
                        insertFts.bindLong(1, id)
                        insertFts.bindString(2, TextNormalizer.normalizeForSearchIndex(title))
                        insertFts.bindString(3, TextNormalizer.normalizeForSearchIndex(body))
                        insertFts.bindString(4, TextNormalizer.normalizeForSearchIndex(joinedTags))
                        insertFts.executeInsert()
                    }
                }
            } finally {
                insertFts.close()
            }
        }
    }

    val ALL_MIGRATIONS: Array<Migration> = arrayOf(
        MIGRATION_1_2,
        MIGRATION_2_3,
        MIGRATION_3_4,
        MIGRATION_4_5,
        MIGRATION_5_6,
        MIGRATION_6_7,
        MIGRATION_7_8,
        MIGRATION_8_9,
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
