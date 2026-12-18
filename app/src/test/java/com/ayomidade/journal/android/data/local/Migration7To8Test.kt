package com.ayomidade.journal.android.data.local

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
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
class Migration7To8Test {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        JournalDatabase::class.java,
    )

    @Test
    fun migrate7To8_addsLetterColumnsWithDefaultsAndIndexPreservingExistingEntries() {
        val dbName = "migration_7_8_${UUID.randomUUID()}.db"
        val entryUuid = UUID.randomUUID().toString()

        helper.createDatabase(dbName, 7).use { db ->
            db.execSQL("PRAGMA foreign_keys = ON")
            db.insert(
                "entries",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 1L)
                    put("uuid", entryUuid)
                    put("title", "Regular entry")
                    put("body", "Written on schema v7.")
                    put("mood", 4)
                    put("entryDate", "2026-12-10")
                    put("createdAt", 1_765_000_000_000L)
                    put("updatedAt", 1_765_000_001_000L)
                    putNull("pinnedAt")
                    put("hidden", 0)
                },
            )
            db.insert(
                "backup_destinations",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("type", "local_folder")
                    put("label", "Backups")
                    put("uri", "content://com.android.externalstorage.documents/tree/primary%3ABackups")
                    put("lastStatus", "ok")
                    put("keepCount", 5)
                    put("enabled", 1)
                },
            )
        }

        helper.runMigrationsAndValidate(
            dbName,
            8,
            true,
            DatabaseMigrations.MIGRATION_7_8,
        ).use { db ->
            db.query(
                "SELECT uuid, title, kind, sealedUntil, sealedAt, openedAt, openedEarly, label, moodNow FROM entries WHERE id = 1",
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(entryUuid, c.getString(0))
                assertEquals("Regular entry", c.getString(1))
                assertEquals("ENTRY", c.getString(2))
                assertTrue(c.isNull(3))
                assertTrue(c.isNull(4))
                assertTrue(c.isNull(5))
                assertEquals(0, c.getInt(6))
                assertTrue(c.isNull(7))
                assertTrue(c.isNull(8))
            }

            // Confirm inserting a sealed letter row succeeds on schema v8.
            val letterId = db.insert(
                "entries",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("uuid", UUID.randomUUID().toString())
                    put("title", "Dear future me")
                    put("body", "Remember this quiet week.")
                    put("mood", 5)
                    put("entryDate", "2026-12-18")
                    put("createdAt", 1_766_000_000_000L)
                    put("updatedAt", 1_766_000_000_000L)
                    putNull("pinnedAt")
                    put("hidden", 0)
                    put("kind", "LETTER")
                    put("sealedUntil", "2027-12-18")
                    put("sealedAt", 1_766_000_000_000L)
                    putNull("openedAt")
                    put("openedEarly", 0)
                    put("label", "One year ahead")
                    putNull("moodNow")
                },
            )
            assertTrue(letterId > 0L)

            val indexes = mutableSetOf<String>()
            db.query("PRAGMA index_list('entries')").use { c ->
                val nameIdx = c.getColumnIndex("name")
                while (c.moveToNext()) {
                    indexes.add(c.getString(nameIdx))
                }
            }
            assertTrue(indexes.contains("index_entries_kind_openedAt_sealedUntil"))

            db.query("SELECT COUNT(*) FROM backup_destinations").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1, c.getInt(0))
            }
        }
    }
}
