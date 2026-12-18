package com.ayomidade.journal.android.data.local

import android.content.ContentValues
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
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
class EndToEndMigration1To9Test {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        JournalDatabase::class.java,
    )

    @Test
    fun migrate1To9_fullChainPreservesEntriesTagsDraftsAndRebuildsNormalizedFts() {
        val dbName = "migration_e2e_1_9_${UUID.randomUUID()}.db"
        helper.createDatabase(dbName, 1).use { db ->
            db.execSQL("PRAGMA foreign_keys = ON")
            seedV1Data(db)
            db.insert(
                "attachments",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 100L)
                    put("entryId", 1L)
                    put("type", "photo")
                    put("filePath", "/legacy/unused.jpg")
                    put("sizeBytes", 512L)
                    putNull("durationMs")
                    put("createdAt", 1_700_000_003_000L)
                },
            )
        }

        helper.runMigrationsAndValidate(
            dbName,
            9,
            true,
            *DatabaseMigrations.ALL_MIGRATIONS,
        ).use { db ->
            val entryUuids = mutableSetOf<String>()
            db.query(
                "SELECT id, uuid, title, body, mood, entryDate, pinnedAt, hidden, kind, sealedUntil, openedAt, openedEarly, label, moodNow FROM entries ORDER BY id ASC",
            ).use { c ->
                assertEquals(2, c.count)
                assertTrue(c.moveToFirst())
                assertEquals(1L, c.getLong(0))
                val uuid1 = c.getString(1)
                assertNotNull(UUID.fromString(uuid1))
                entryUuids.add(uuid1)
                assertEquals("First note", c.getString(2))
                assertEquals("Started writing on schema v1.", c.getString(3))
                assertEquals(5, c.getInt(4))
                assertEquals("2025-05-01", c.getString(5))
                assertTrue(c.isNull(6))
                assertEquals(0, c.getInt(7))
                assertEquals("ENTRY", c.getString(8))
                assertTrue(c.isNull(9))
                assertTrue(c.isNull(10))
                assertEquals(0, c.getInt(11))
                assertTrue(c.isNull(12))
                assertTrue(c.isNull(13))

                assertTrue(c.moveToNext())
                assertEquals(2L, c.getLong(0))
                val uuid2 = c.getString(1)
                assertNotNull(UUID.fromString(uuid2))
                entryUuids.add(uuid2)
                assertEquals("Second note", c.getString(2))
                assertEquals(0, c.getInt(7))
                assertEquals("ENTRY", c.getString(8))
            }
            assertEquals(2, entryUuids.size)

            db.query("SELECT id, uuid, name, normalizedName FROM tags ORDER BY id ASC").use { c ->
                assertEquals(1, c.count)
                assertTrue(c.moveToFirst())
                assertEquals(10L, c.getLong(0))
                assertNotNull(UUID.fromString(c.getString(1)))
                assertEquals("Journal", c.getString(2))
                assertEquals("journal", c.getString(3))
            }
            db.query("SELECT entryId, tagId FROM entry_tags").use { c ->
                assertEquals(1, c.count)
                assertTrue(c.moveToFirst())
                assertEquals(1L, c.getLong(0))
                assertEquals(10L, c.getLong(1))
            }
            db.query("SELECT title, body FROM drafts WHERE `key` = 0").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Legacy draft", c.getString(0))
                assertEquals("Still waiting to finish.", c.getString(1))
            }
            db.query("SELECT COUNT(*) FROM attachments").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }

            // Both v1 entries are indexed in entries_fts after 8 -> 9 rebuild.
            db.query("SELECT COUNT(*) FROM entries_fts").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(2, c.getInt(0))
            }

            val entryIndexes = indexNames(db, "entries")
            assertTrue(entryIndexes.contains("index_entries_uuid"))
            assertTrue(entryIndexes.contains("index_entries_entryDate_mood"))
            assertTrue(entryIndexes.contains("index_entries_entryDate_createdAt_id"))
            assertTrue(entryIndexes.contains("index_entries_pinnedAt"))
            assertTrue(entryIndexes.contains("index_entries_hidden"))
            assertTrue(entryIndexes.contains("index_entries_kind_openedAt_sealedUntil"))

            val destIndexes = indexNames(db, "backup_destinations")
            assertTrue(destIndexes.contains("index_backup_destinations_uri"))
            assertTrue(destIndexes.contains("index_backup_destinations_type_enabled"))

            val destId = db.insert(
                "backup_destinations",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("type", "cloud_file")
                    put("label", "velora.journalbackup")
                    put("uri", "content://com.example.cloud/document/42")
                    put("lastStatus", "never_run")
                    put("keepCount", 1)
                    put("enabled", 1)
                },
            )
            assertTrue(destId > 0L)

            try {
                db.insert(
                    "backup_destinations",
                    SQLiteDatabase.CONFLICT_ABORT,
                    ContentValues().apply {
                        put("type", "cloud_file")
                        put("label", "dup.journalbackup")
                        put("uri", "content://com.example.cloud/document/42")
                        put("lastStatus", "never_run")
                        put("keepCount", 1)
                        put("enabled", 1)
                    },
                )
                fail("Expected unique URI violation on backup_destinations")
            } catch (_: SQLiteConstraintException) {
                // Expected.
            }
        }
    }

    @Test
    fun migrate1To3To9_preservesV3AttachmentThroughLatestVersion() {
        val dbName = "migration_e2e_1_3_9_${UUID.randomUUID()}.db"
        val attachmentUuid = UUID.randomUUID().toString()

        helper.createDatabase(dbName, 1).use { db ->
            db.execSQL("PRAGMA foreign_keys = ON")
            seedV1Data(db)
        }

        helper.runMigrationsAndValidate(
            dbName,
            3,
            true,
            DatabaseMigrations.MIGRATION_1_2,
            DatabaseMigrations.MIGRATION_2_3,
        ).use { db ->
            db.insert(
                "attachments",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("uuid", attachmentUuid)
                    put("entryId", 1L)
                    putNull("draftKey")
                    put("type", "audio")
                    put("mimeType", "audio/mp4")
                    put("byteSize", 42_000L)
                    put("durationMs", 42_000L)
                    putNull("width")
                    putNull("height")
                    put("sha256", "a".repeat(64))
                    put("createdAt", 1_700_000_010_000L)
                    put("state", "ACTIVE")
                    putNull("pendingDeleteAt")
                    put("isFileMissing", 0)
                },
            )
        }

        helper.runMigrationsAndValidate(
            dbName,
            9,
            true,
            DatabaseMigrations.MIGRATION_3_4,
            DatabaseMigrations.MIGRATION_4_5,
            DatabaseMigrations.MIGRATION_5_6,
            DatabaseMigrations.MIGRATION_6_7,
            DatabaseMigrations.MIGRATION_7_8,
            DatabaseMigrations.MIGRATION_8_9,
        ).use { db ->
            db.query("SELECT uuid, entryId, type, durationMs, state FROM attachments").use { c ->
                assertEquals(1, c.count)
                assertTrue(c.moveToFirst())
                assertEquals(attachmentUuid, c.getString(0))
                assertEquals(1L, c.getLong(1))
                assertEquals("audio", c.getString(2))
                assertEquals(42_000L, c.getLong(3))
                assertEquals("ACTIVE", c.getString(4))
            }
            db.query("SELECT COUNT(*) FROM entries WHERE hidden = 0 AND kind = 'ENTRY'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(2, c.getInt(0))
            }
            db.query("SELECT COUNT(*) FROM drafts WHERE `key` = 0").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1, c.getInt(0))
            }
            db.query("SELECT COUNT(*) FROM backup_destinations").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }
            db.query("SELECT rowid FROM entries_fts WHERE entries_fts MATCH 'odo*'").use { c ->
                assertTrue("Expected diacritic-folded match for v1 entry 2", c.moveToFirst())
                assertEquals(2L, c.getLong(0))
            }
        }
    }

    private fun seedV1Data(db: SupportSQLiteDatabase) {
        db.insert(
            "entries",
            SQLiteDatabase.CONFLICT_ABORT,
            ContentValues().apply {
                put("id", 1L)
                put("title", "First note")
                put("body", "Started writing on schema v1.")
                put("mood", 5)
                put("entryDate", "2025-05-01")
                put("createdAt", 1_700_000_001_000L)
                put("updatedAt", 1_700_000_002_000L)
            },
        )
        db.insert(
            "entries",
            SQLiteDatabase.CONFLICT_ABORT,
            ContentValues().apply {
                put("id", 2L)
                put("title", "Second note")
                put("body", "Visited ọdọ̀ on another v1 day.")
                put("mood", 3)
                put("entryDate", "2025-05-02")
                put("createdAt", 1_700_000_004_000L)
                put("updatedAt", 1_700_000_005_000L)
            },
        )
        db.insert(
            "tags",
            SQLiteDatabase.CONFLICT_ABORT,
            ContentValues().apply {
                put("id", 10L)
                put("name", "Journal")
                put("normalizedName", "journal")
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
            "drafts",
            SQLiteDatabase.CONFLICT_ABORT,
            ContentValues().apply {
                put("key", 0L)
                putNull("entryId")
                put("title", "Legacy draft")
                put("body", "Still waiting to finish.")
                put("mood", 4)
                put("entryDate", "2025-05-03")
                put("tagsSerialized", "Journal")
                put("updatedAt", 1_700_000_006_000L)
            },
        )
        db.insert(
            "entries_fts",
            SQLiteDatabase.CONFLICT_REPLACE,
            ContentValues().apply {
                put("rowid", 1L)
                put("title", "First note")
                put("body", "Started writing on schema v1.")
                put("tags", "Journal")
            },
        )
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
