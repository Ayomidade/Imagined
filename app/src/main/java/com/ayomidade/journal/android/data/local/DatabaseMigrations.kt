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

    val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)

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
