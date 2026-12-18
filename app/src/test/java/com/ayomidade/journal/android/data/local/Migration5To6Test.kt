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
class Migration5To6Test {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        JournalDatabase::class.java,
    )

    @Test
    fun migrate5To6_preservesAllDataAndAddsHiddenColumnWithIndex() {
        val dbName = "migration_5_6_test_${UUID.randomUUID()}.db"
        val entryUuid = UUID.randomUUID().toString()
        val tagUuid = UUID.randomUUID().toString()
        val attachmentUuid = UUID.randomUUID().toString()
        val templateUuid = UUID.randomUUID().toString()

        helper.createDatabase(dbName, 5).use { db ->
            db.execSQL("PRAGMA foreign_keys = ON")
            db.insert(
                "entries",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 1L)
                    put("uuid", entryUuid)
                    put("title", "Evening reflection")
                    put("body", "Rain against the roof.")
                    put("mood", 4)
                    put("entryDate", "2026-12-17")
                    put("createdAt", 1_700_000_001_000L)
                    put("updatedAt", 1_700_000_002_000L)
                    put("pinnedAt", 1_700_000_002_500L)
                },
            )
            db.insert(
                "tags",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 2L)
                    put("uuid", tagUuid)
                    put("name", "Calm")
                    put("normalizedName", "calm")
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
                    put("byteSize", 12_345L)
                    putNull("durationMs")
                    put("width", 800)
                    put("height", 600)
                    put("sha256", "c".repeat(64))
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
                    put("title", "Unsaved draft")
                    put("body", "Notes for tomorrow.")
                    put("mood", 3)
                    put("entryDate", "2026-12-18")
                    put("tagsSerialized", "Calm")
                    put("updatedAt", 1_700_000_004_000L)
                },
            )
            db.insert(
                "templates",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("uuid", templateUuid)
                    put("name", "Daily check-in")
                    put("body", "Gratitude:\n\nNext step:")
                    put("createdAt", 1_700_000_005_000L)
                    put("updatedAt", 1_700_000_005_000L)
                    put("sortOrder", 0)
                },
            )
        }

        helper.runMigrationsAndValidate(
            dbName,
            6,
            true,
            DatabaseMigrations.MIGRATION_5_6,
        ).use { db ->
            db.query("SELECT uuid, title, mood, pinnedAt, hidden FROM entries WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(entryUuid, c.getString(0))
                assertEquals("Evening reflection", c.getString(1))
                assertEquals(4, c.getInt(2))
                assertEquals(1_700_000_002_500L, c.getLong(3))
                assertEquals(0, c.getInt(4))
            }
            db.query("SELECT uuid, name FROM tags WHERE id = 2").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(tagUuid, c.getString(0))
                assertEquals("Calm", c.getString(1))
            }
            db.query("SELECT COUNT(*) FROM entry_tags").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1, c.getInt(0))
            }
            db.query("SELECT uuid, state FROM attachments").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(attachmentUuid, c.getString(0))
                assertEquals("ACTIVE", c.getString(1))
            }
            db.query("SELECT title FROM drafts WHERE `key` = 0").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Unsaved draft", c.getString(0))
            }
            db.query("SELECT uuid, name FROM templates").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(templateUuid, c.getString(0))
                assertEquals("Daily check-in", c.getString(1))
            }

            assertTrue(indexNames(db, "entries").contains("index_entries_hidden"))

            // Confirm hidden = 1 inserts cleanly after migration.
            val hiddenId = db.insert(
                "entries",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("uuid", UUID.randomUUID().toString())
                    put("title", "Vault entry")
                    put("body", "Private text")
                    put("mood", 2)
                    put("entryDate", "2026-12-18")
                    put("createdAt", 1_700_000_006_000L)
                    put("updatedAt", 1_700_000_006_000L)
                    put("hidden", 1)
                },
            )
            assertTrue(hiddenId > 0L)
            db.query("SELECT hidden FROM entries WHERE id = $hiddenId").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1, c.getInt(0))
            }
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
