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
class Migration4To5Test {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        JournalDatabase::class.java,
    )

    @Test
    fun migrate4To5_preservesDataAddsPinnedAtAndTemplatesTable() {
        val dbName = "migration_4_5_test_${UUID.randomUUID()}.db"
        val entryUuid = UUID.randomUUID().toString()
        val tagUuid = UUID.randomUUID().toString()
        val attachmentUuid = UUID.randomUUID().toString()

        helper.createDatabase(dbName, 4).use { db ->
            db.execSQL("PRAGMA foreign_keys = ON")
            db.insert(
                "entries",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 1L)
                    put("uuid", entryUuid)
                    put("title", "Quiet morning")
                    put("body", "Coffee by the window before work.")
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
                    put("name", "Routine")
                    put("normalizedName", "routine")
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
                    put("byteSize", 18_400L)
                    putNull("durationMs")
                    put("width", 1024)
                    put("height", 768)
                    put("sha256", "b".repeat(64))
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
                    put("title", "In progress")
                    put("body", "Add closing thoughts tonight.")
                    put("mood", 3)
                    put("entryDate", "2026-12-17")
                    put("tagsSerialized", "Routine")
                    put("updatedAt", 1_700_000_004_000L)
                },
            )
        }

        helper.runMigrationsAndValidate(
            dbName,
            5,
            true,
            DatabaseMigrations.MIGRATION_4_5,
        ).use { db ->
            db.query("SELECT uuid, title, mood, entryDate, pinnedAt FROM entries WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(entryUuid, c.getString(0))
                assertEquals("Quiet morning", c.getString(1))
                assertEquals(4, c.getInt(2))
                assertEquals("2026-12-12", c.getString(3))
                assertTrue(c.isNull(4))
            }
            db.query("SELECT uuid, name FROM tags WHERE id = 2").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(tagUuid, c.getString(0))
                assertEquals("Routine", c.getString(1))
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
                assertEquals("In progress", c.getString(0))
            }

            val entryIndexes = indexNames(db, "entries")
            assertTrue(entryIndexes.contains("index_entries_pinnedAt"))

            val templateUuid = UUID.randomUUID().toString()
            val insertedId = db.insert(
                "templates",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("uuid", templateUuid)
                    put("name", "Evening check-in")
                    put("body", "Highlight:\n\nLesson:")
                    put("createdAt", 1_700_000_005_000L)
                    put("updatedAt", 1_700_000_005_000L)
                    put("sortOrder", 0)
                },
            )
            assertTrue(insertedId > 0L)
            db.query("SELECT uuid, name, sortOrder FROM templates WHERE id = $insertedId").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(templateUuid, c.getString(0))
                assertEquals("Evening check-in", c.getString(1))
                assertEquals(0, c.getInt(2))
            }

            val templateIndexes = indexNames(db, "templates")
            assertTrue(templateIndexes.contains("index_templates_uuid"))
            assertTrue(templateIndexes.contains("index_templates_sortOrder_id"))
        }
    }

    @Test
    fun migrate1To5_runsFullChainCleanly() {
        val dbName = "migration_1_5_test_${UUID.randomUUID()}.db"
        helper.createDatabase(dbName, 1).use { db ->
            db.insert(
                "entries",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 1L)
                    put("title", "Earliest note")
                    put("body", "Migrated cleanly from schema version 1.")
                    put("mood", 5)
                    put("entryDate", "2026-01-01")
                    put("createdAt", 100L)
                    put("updatedAt", 200L)
                },
            )
        }

        helper.runMigrationsAndValidate(
            dbName,
            5,
            true,
            *DatabaseMigrations.ALL_MIGRATIONS,
        ).use { db ->
            db.query("SELECT title, uuid, pinnedAt FROM entries WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Earliest note", c.getString(0))
                assertTrue(c.getString(1).isNotBlank())
                assertTrue(c.isNull(2))
            }
            db.query("SELECT COUNT(*) FROM templates").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }
            val entryIndexes = indexNames(db, "entries")
            assertTrue(entryIndexes.contains("index_entries_uuid"))
            assertTrue(entryIndexes.contains("index_entries_pinnedAt"))

            val templateIndexes = indexNames(db, "templates")
            assertTrue(templateIndexes.contains("index_templates_uuid"))
            assertTrue(templateIndexes.contains("index_templates_sortOrder_id"))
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
