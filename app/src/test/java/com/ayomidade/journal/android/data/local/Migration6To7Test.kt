package com.ayomidade.journal.android.data.local

import android.content.ContentValues
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class Migration6To7Test {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        JournalDatabase::class.java,
    )

    @Test
    fun migrate6To7_preservesAllDataAndAddsBackupDestinationsTable() {
        val dbName = "migration_6_7_test_${UUID.randomUUID()}.db"
        val entryUuid = UUID.randomUUID().toString()
        val hiddenUuid = UUID.randomUUID().toString()
        val tagUuid = UUID.randomUUID().toString()
        val attachmentUuid = UUID.randomUUID().toString()
        val templateUuid = UUID.randomUUID().toString()

        helper.createDatabase(dbName, 6).use { db ->
            db.execSQL("PRAGMA foreign_keys = ON")
            db.insert(
                "entries",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 1L)
                    put("uuid", entryUuid)
                    put("title", "Visible note")
                    put("body", "Quiet morning walk.")
                    put("mood", 5)
                    put("entryDate", "2026-12-17")
                    put("createdAt", 1_700_000_001_000L)
                    put("updatedAt", 1_700_000_002_000L)
                    put("pinnedAt", 1_700_000_002_500L)
                    put("hidden", 0)
                },
            )
            db.insert(
                "entries",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 2L)
                    put("uuid", hiddenUuid)
                    put("title", "Vault note")
                    put("body", "Private thoughts.")
                    put("mood", 3)
                    put("entryDate", "2026-12-17")
                    put("createdAt", 1_700_000_003_000L)
                    put("updatedAt", 1_700_000_003_000L)
                    putNull("pinnedAt")
                    put("hidden", 1)
                },
            )
            db.insert(
                "tags",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 10L)
                    put("uuid", tagUuid)
                    put("name", "Morning")
                    put("normalizedName", "morning")
                },
            )
            db.insert(
                "entry_tags",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("entryId", 1L)
                    put("tagId", 10L)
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
                    put("byteSize", 2048L)
                    putNull("durationMs")
                    put("width", 640)
                    put("height", 480)
                    put("sha256", "b".repeat(64))
                    put("createdAt", 1_700_000_004_000L)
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
                    put("title", "Draft title")
                    put("body", "Draft body")
                    put("mood", 4)
                    put("entryDate", "2026-12-18")
                    put("tagsSerialized", "Morning")
                    put("updatedAt", 1_700_000_005_000L)
                },
            )
            db.insert(
                "templates",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("uuid", templateUuid)
                    put("name", "Evening wrap")
                    put("body", "Highlights:")
                    put("createdAt", 1_700_000_006_000L)
                    put("updatedAt", 1_700_000_006_000L)
                    put("sortOrder", 0)
                },
            )
        }

        helper.runMigrationsAndValidate(
            dbName,
            7,
            true,
            DatabaseMigrations.MIGRATION_6_7,
        ).use { db ->
            db.query("SELECT id, uuid, title, hidden FROM entries ORDER BY id ASC").use { c ->
                assertEquals(2, c.count)
                assertTrue(c.moveToFirst())
                assertEquals(entryUuid, c.getString(1))
                assertEquals("Visible note", c.getString(2))
                assertEquals(0, c.getInt(3))
                assertTrue(c.moveToNext())
                assertEquals(hiddenUuid, c.getString(1))
                assertEquals(1, c.getInt(3))
            }
            db.query("SELECT uuid, name FROM tags WHERE id = 10").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(tagUuid, c.getString(0))
                assertEquals("Morning", c.getString(1))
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
                assertEquals("Draft title", c.getString(0))
            }
            db.query("SELECT uuid, name FROM templates").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(templateUuid, c.getString(0))
                assertEquals("Evening wrap", c.getString(1))
            }

            val destIndexes = indexNames(db, "backup_destinations")
            assertTrue(destIndexes.contains("index_backup_destinations_uri"))
            assertTrue(destIndexes.contains("index_backup_destinations_type_enabled"))

            val insertedId = db.insert(
                "backup_destinations",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("type", "local_folder")
                    put("label", "SD Backups")
                    put("uri", "content://com.example.docs/tree/backups")
                    putNull("lastAttemptAt")
                    putNull("lastSuccessAt")
                    put("lastStatus", "never_run")
                    putNull("lastSizeBytes")
                    put("keepCount", 5)
                    put("enabled", 1)
                },
            )
            assertTrue(insertedId > 0L)

            try {
                db.insert(
                    "backup_destinations",
                    SQLiteDatabase.CONFLICT_ABORT,
                    ContentValues().apply {
                        put("type", "local_folder")
                        put("label", "Duplicate")
                        put("uri", "content://com.example.docs/tree/backups")
                        put("lastStatus", "never_run")
                        put("keepCount", 5)
                        put("enabled", 1)
                    },
                )
                fail("Expected SQLiteConstraintException for duplicate destination uri")
            } catch (_: SQLiteConstraintException) {
                // Expected unique constraint enforcement.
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
