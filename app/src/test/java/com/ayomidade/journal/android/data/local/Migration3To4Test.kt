package com.ayomidade.journal.android.data.local

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class Migration3To4Test {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        JournalDatabase::class.java,
    )

    @Test
    fun migrate3To4_preservesDataAndAddsCompositeIndexes() {
        val dbName = "migration_3_4_test_${UUID.randomUUID()}.db"
        val entryUuid = UUID.randomUUID().toString()
        val tagUuid = UUID.randomUUID().toString()
        val attachmentUuid = UUID.randomUUID().toString()

        helper.createDatabase(dbName, 3).use { db ->
            db.execSQL("PRAGMA foreign_keys = ON")
            db.insert(
                "entries",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 1L)
                    put("uuid", entryUuid)
                    put("title", "December walk")
                    put("body", "Crisp air along the river.")
                    put("mood", 4)
                    put("entryDate", "2026-12-12")
                    put("createdAt", 1_700_000_001_000L)
                    put("updatedAt", 1_700_000_002_000L)
                },
            )
            db.insert(
                "tags",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 2L)
                    put("uuid", tagUuid)
                    put("name", "Outdoors")
                    put("normalizedName", "outdoors")
                },
            )
            db.insert(
                "entry_tags",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("entryId", 1L)
                    put("tagId", 2L)
                },
            )
            db.insert(
                "attachments",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("uuid", attachmentUuid)
                    put("entryId", 1L)
                    putNull("draftKey")
                    put("type", "photo")
                    put("mimeType", "image/jpeg")
                    put("byteSize", 24_000L)
                    putNull("durationMs")
                    put("width", 800)
                    put("height", 600)
                    put("sha256", "a".repeat(64))
                    put("createdAt", 1_700_000_003_000L)
                    put("state", "ACTIVE")
                    putNull("pendingDeleteAt")
                    put("isFileMissing", 0)
                },
            )
            db.insert(
                "drafts",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("key", 0L)
                    putNull("entryId")
                    put("title", "Unfinished note")
                    put("body", "Finish after dinner.")
                    put("mood", 3)
                    put("entryDate", "2026-12-17")
                    put("tagsSerialized", "Outdoors")
                    put("updatedAt", 1_700_000_004_000L)
                },
            )
        }

        helper.runMigrationsAndValidate(
            dbName,
            4,
            true,
            DatabaseMigrations.MIGRATION_3_4,
        ).use { db ->
            db.query("SELECT uuid, title, mood, entryDate FROM entries WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(entryUuid, c.getString(0))
                assertEquals("December walk", c.getString(1))
                assertEquals(4, c.getInt(2))
                assertEquals("2026-12-12", c.getString(3))
            }
            db.query("SELECT uuid, name FROM tags WHERE id = 2").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(tagUuid, c.getString(0))
                assertEquals("Outdoors", c.getString(1))
            }
            db.query("SELECT entryId, tagId FROM entry_tags").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1L, c.getLong(0))
                assertEquals(2L, c.getLong(1))
            }
            db.query("SELECT uuid, type, state FROM attachments").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(attachmentUuid, c.getString(0))
                assertEquals("photo", c.getString(1))
                assertEquals("ACTIVE", c.getString(2))
            }
            db.query("SELECT title FROM drafts WHERE `key` = 0").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Unfinished note", c.getString(0))
            }

            val entryIndexes = indexNames(db, "entries")
            assertTrue(entryIndexes.contains("index_entries_entryDate_mood"))
            assertTrue(entryIndexes.contains("index_entries_entryDate_createdAt_id"))

            val attachmentIndexes = indexNames(db, "attachments")
            assertTrue(attachmentIndexes.contains("index_attachments_entryId_state_type"))
        }
    }

    @Test
    fun migrate1To4_runsFullChainCleanly() {
        val dbName = "migration_1_4_test_${UUID.randomUUID()}.db"
        helper.createDatabase(dbName, 1).use { db ->
            db.insert(
                "entries",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 1L)
                    put("title", "First memory")
                    put("body", "Migrated across every version.")
                    put("mood", 5)
                    put("entryDate", "2026-01-01")
                    put("createdAt", 100L)
                    put("updatedAt", 200L)
                },
            )
        }

        helper.runMigrationsAndValidate(
            dbName,
            4,
            true,
            DatabaseMigrations.MIGRATION_1_2,
            DatabaseMigrations.MIGRATION_2_3,
            DatabaseMigrations.MIGRATION_3_4,
        ).use { db ->
            db.query("SELECT title, uuid FROM entries WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("First memory", c.getString(0))
                assertTrue(c.getString(1).isNotBlank())
            }
            val entryIndexes = indexNames(db, "entries")
            assertTrue(entryIndexes.contains("index_entries_uuid"))
            assertTrue(entryIndexes.contains("index_entries_entryDate_mood"))
            assertTrue(entryIndexes.contains("index_entries_entryDate_createdAt_id"))

            val attachmentIndexes = indexNames(db, "attachments")
            assertTrue(attachmentIndexes.contains("index_attachments_entryId_state_type"))
        }
    }

    private fun indexNames(db: SupportSQLiteDatabase, table: String): Set<String> {
        val names = LinkedHashSet<String>()
        db.query("PRAGMA index_list('$table')").use { c ->
            val nameIdx = c.getColumnIndex("name")
            while (c.moveToNext()) {
                names.add(c.getString(nameIdx))
            }
        }
        return names
    }
}
