package com.ayomidade.journal.android.data.local

import android.content.ContentValues
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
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
class Migration2To3Test {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        JournalDatabase::class.java,
    )

    @Test
    fun migrate2To3_preservesDataAndCreatesV3AttachmentsTable() {
        val dbName = "migration_2_3_test_${UUID.randomUUID()}.db"
        val entryUuid = UUID.randomUUID().toString()
        val tagUuid = UUID.randomUUID().toString()

        helper.createDatabase(dbName, 2).use { db ->
            db.execSQL("PRAGMA foreign_keys = ON")
            db.insert(
                "entries",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 1L)
                    put("uuid", entryUuid)
                    put("title", "Quiet tea")
                    put("body", "Rain against the window.")
                    put("mood", 4)
                    put("entryDate", "2026-12-16")
                    put("createdAt", 1_700_000_001_000L)
                    put("updatedAt", 1_700_000_002_000L)
                },
            )
            db.insert(
                "tags",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 5L)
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
                    put("tagId", 5L)
                },
            )
            db.insert(
                "drafts",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("key", 0L)
                    putNull("entryId")
                    put("title", "Later note")
                    put("body", "Keep going")
                    put("mood", 3)
                    put("entryDate", "2026-12-17")
                    put("tagsSerialized", "Calm")
                    put("updatedAt", 1_700_000_003_000L)
                },
            )
        }

        helper.runMigrationsAndValidate(
            dbName,
            3,
            true,
            DatabaseMigrations.MIGRATION_2_3,
        ).use { db ->
            db.execSQL("PRAGMA foreign_keys = ON")

            db.query("SELECT uuid, title, body FROM entries WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(entryUuid, c.getString(0))
                assertEquals("Quiet tea", c.getString(1))
                assertEquals("Rain against the window.", c.getString(2))
            }
            db.query("SELECT uuid, name FROM tags WHERE id = 5").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(tagUuid, c.getString(0))
                assertEquals("Calm", c.getString(1))
            }
            db.query("SELECT title FROM drafts WHERE `key` = 0").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Later note", c.getString(0))
            }

            // Insert a v3 attachment row and verify unique UUID enforcement.
            val attUuid = UUID.randomUUID().toString()
            val rowValues = ContentValues().apply {
                put("uuid", attUuid)
                put("entryId", 1L)
                putNull("draftKey")
                put("type", "photo")
                put("mimeType", "image/jpeg")
                put("byteSize", 12_345L)
                putNull("durationMs")
                put("width", 1024)
                put("height", 768)
                put("sha256", "c".repeat(64))
                put("createdAt", 1_700_000_010_000L)
                put("state", "ACTIVE")
                putNull("pendingDeleteAt")
                put("isFileMissing", 0)
            }
            val insertedId = db.insert("attachments", SQLiteDatabase.CONFLICT_ABORT, rowValues)
            assertTrue(insertedId > 0L)

            try {
                db.insert("attachments", SQLiteDatabase.CONFLICT_ABORT, rowValues)
                fail("Expected duplicate attachment UUID to fail unique index")
            } catch (_: SQLiteConstraintException) {
                // Expected.
            }

            // Deleting the parent entry sets entryId to NULL instead of cascading away the row.
            db.execSQL("DELETE FROM entries WHERE id = 1")
            db.query("SELECT entryId FROM attachments WHERE uuid = ?", arrayOf(attUuid)).use { c ->
                assertTrue(c.moveToFirst())
                assertTrue(c.isNull(0))
            }
        }
    }

    @Test
    fun migrate1To3_runsFullChainCleanly() {
        val dbName = "migration_1_3_test_${UUID.randomUUID()}.db"
        helper.createDatabase(dbName, 1).use { db ->
            db.insert(
                "entries",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 1L)
                    put("title", "Legacy entry")
                    put("body", "Still here")
                    put("mood", 5)
                    put("entryDate", "2026-01-01")
                    put("createdAt", 100L)
                    put("updatedAt", 200L)
                },
            )
        }

        helper.runMigrationsAndValidate(
            dbName,
            3,
            true,
            DatabaseMigrations.MIGRATION_1_2,
            DatabaseMigrations.MIGRATION_2_3,
        ).use { db ->
            db.query("SELECT title, uuid FROM entries WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Legacy entry", c.getString(0))
                assertTrue(c.getString(1).isNotBlank())
            }
        }
    }
}
