package com.ayomidade.journal.android.data.local

import android.content.ContentValues
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
class Migration1To2Test {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        JournalDatabase::class.java,
    )

    @Test
    fun migrate1To2_preservesAllDataAndBackfillsUniqueUuids() {
        val dbName = "migration_1_2_test_${UUID.randomUUID()}.db"
        helper.createDatabase(dbName, 1).use { db ->
            db.execSQL("PRAGMA foreign_keys = ON")

            db.insert(
                "entries",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 1L)
                    put("title", "Morning pages")
                    put("body", "Quiet coffee before sunrise.")
                    put("mood", 4)
                    put("entryDate", "2026-12-10")
                    put("createdAt", 1_700_000_001_000L)
                    put("updatedAt", 1_700_000_002_000L)
                },
            )
            db.insert(
                "entries",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 2L)
                    put("title", "Evening walk")
                    put("body", "Cool air along the canal.")
                    put("mood", 5)
                    put("entryDate", "2026-12-11")
                    put("createdAt", 1_700_000_100_000L)
                    put("updatedAt", 1_700_000_200_000L)
                },
            )
            db.insert(
                "tags",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 10L)
                    put("name", "Gratitude")
                    put("normalizedName", "gratitude")
                },
            )
            db.insert(
                "tags",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 11L)
                    put("name", "Outdoors")
                    put("normalizedName", "outdoors")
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
                "entry_tags",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("entryId", 2L)
                    put("tagId", 11L)
                },
            )
            db.insert(
                "drafts",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("key", 0L)
                    putNull("entryId")
                    put("title", "Half thought")
                    put("body", "Finish later")
                    put("mood", 3)
                    put("entryDate", "2026-12-12")
                    put("tagsSerialized", "Gratitude")
                    put("updatedAt", 1_700_000_300_000L)
                },
            )
            db.insert(
                "entries_fts",
                SQLiteDatabase.CONFLICT_REPLACE,
                ContentValues().apply {
                    put("rowid", 1L)
                    put("title", "Morning pages")
                    put("body", "Quiet coffee before sunrise.")
                    put("tags", "Gratitude")
                },
            )
        }

        val migrated = helper.runMigrationsAndValidate(
            dbName,
            2,
            true,
            DatabaseMigrations.MIGRATION_1_2,
        )

        migrated.use { db ->
            val entryUuids = mutableSetOf<String>()
            db.query("SELECT id, uuid, title, body, mood, entryDate, createdAt, updatedAt FROM entries ORDER BY id ASC")
                .use { cursor ->
                    assertEquals(2, cursor.count)
                    assertTrue(cursor.moveToFirst())
                    assertEquals(1L, cursor.getLong(0))
                    val uuid1 = cursor.getString(1)
                    assertNotNull(UUID.fromString(uuid1))
                    entryUuids.add(uuid1)
                    assertEquals("Morning pages", cursor.getString(2))
                    assertEquals("Quiet coffee before sunrise.", cursor.getString(3))
                    assertEquals(4, cursor.getInt(4))
                    assertEquals("2026-12-10", cursor.getString(5))
                    assertEquals(1_700_000_001_000L, cursor.getLong(6))
                    assertEquals(1_700_000_002_000L, cursor.getLong(7))

                    assertTrue(cursor.moveToNext())
                    assertEquals(2L, cursor.getLong(0))
                    val uuid2 = cursor.getString(1)
                    assertNotNull(UUID.fromString(uuid2))
                    entryUuids.add(uuid2)
                    assertEquals("Evening walk", cursor.getString(2))
                }
            assertEquals(2, entryUuids.size)

            val tagUuids = mutableSetOf<String>()
            db.query("SELECT id, uuid, name, normalizedName FROM tags ORDER BY id ASC").use { cursor ->
                assertEquals(2, cursor.count)
                assertTrue(cursor.moveToFirst())
                val t1 = cursor.getString(1)
                assertNotNull(UUID.fromString(t1))
                tagUuids.add(t1)
                assertEquals("Gratitude", cursor.getString(2))

                assertTrue(cursor.moveToNext())
                val t2 = cursor.getString(1)
                assertNotNull(UUID.fromString(t2))
                tagUuids.add(t2)
                assertEquals("Outdoors", cursor.getString(2))
            }
            assertEquals(2, tagUuids.size)

            // Cross references and drafts remain intact.
            db.query("SELECT COUNT(*) FROM entry_tags").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(2, c.getInt(0))
            }
            db.query("SELECT title FROM drafts WHERE `key` = 0").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Half thought", c.getString(0))
            }

            // Unique UUID index rejects duplicate UUIDs on entries and tags.
            val existingEntryUuid = entryUuids.first()
            try {
                db.insert(
                    "entries",
                    SQLiteDatabase.CONFLICT_ABORT,
                    ContentValues().apply {
                        put("uuid", existingEntryUuid)
                        put("title", "Dup")
                        put("body", "Dup")
                        put("mood", 3)
                        put("entryDate", "2026-12-13")
                        put("createdAt", 1L)
                        put("updatedAt", 1L)
                    },
                )
                fail("Expected duplicate entry UUID to fail unique constraint")
            } catch (_: SQLiteConstraintException) {
                // Expected.
            }

            val existingTagUuid = tagUuids.first()
            try {
                db.insert(
                    "tags",
                    SQLiteDatabase.CONFLICT_ABORT,
                    ContentValues().apply {
                        put("uuid", existingTagUuid)
                        put("name", "Duplicate")
                        put("normalizedName", "duplicate")
                    },
                )
                fail("Expected duplicate tag UUID to fail unique constraint")
            } catch (_: SQLiteConstraintException) {
                // Expected.
            }
        }
    }
}
