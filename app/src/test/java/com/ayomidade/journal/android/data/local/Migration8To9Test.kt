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
class Migration8To9Test {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        JournalDatabase::class.java,
    )

    @Test
    fun migrate8To9_normalizesFtsMergesCollidingTagsAndExcludesSealedLetters() {
        val dbName = "migration_8_9_${UUID.randomUUID()}.db"

        helper.createDatabase(dbName, 8).use { db ->
            db.execSQL("PRAGMA foreign_keys = ON")

            // Visible entry with Yoruba, Igbo, and Hausa diacritics.
            db.insert(
                "entries",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 1L)
                    put("uuid", UUID.randomUUID().toString())
                    put("title", "Ìrìn sí ọdọ̀ ẹbí")
                    put("body", "Mo ṣe oúnjẹ ní ụlọ̀ pẹ̀lú ɓaba.")
                    put("mood", 5)
                    put("entryDate", "2026-12-10")
                    put("createdAt", 1_765_000_000_000L)
                    put("updatedAt", 1_765_000_000_000L)
                    putNull("pinnedAt")
                    put("hidden", 0)
                    put("kind", "ENTRY")
                    put("openedEarly", 0)
                },
            )

            // Hidden vault entry must stay indexed in entries_fts for unlocked vault search.
            db.insert(
                "entries",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 2L)
                    put("uuid", UUID.randomUUID().toString())
                    put("title", "Àṣírí ilé")
                    put("body", "Private ọ̀rọ̀ inside vault.")
                    put("mood", 3)
                    put("entryDate", "2026-12-11")
                    put("createdAt", 1_765_000_010_000L)
                    put("updatedAt", 1_765_000_010_000L)
                    putNull("pinnedAt")
                    put("hidden", 1)
                    put("kind", "ENTRY")
                    put("openedEarly", 0)
                },
            )

            // Unopened sealed letter must NOT appear in entries_fts after rebuild.
            db.insert(
                "entries",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 3L)
                    put("uuid", UUID.randomUUID().toString())
                    put("title", "Secret ṣe letter")
                    put("body", "Unopened sealedtokenfuture content.")
                    put("mood", 4)
                    put("entryDate", "2026-12-12")
                    put("createdAt", 1_765_000_020_000L)
                    put("updatedAt", 1_765_000_020_000L)
                    putNull("pinnedAt")
                    put("hidden", 0)
                    put("kind", "LETTER")
                    put("sealedUntil", "2027-12-12")
                    put("sealedAt", 1_765_000_020_000L)
                    putNull("openedAt")
                    put("openedEarly", 0)
                    put("label", "Next year")
                },
            )

            // Two tags that differ only by diacritics in schema v8.
            db.insert(
                "tags",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 10L)
                    put("uuid", UUID.randomUUID().toString())
                    put("name", "ẹbí")
                    put("normalizedName", "ẹbí")
                },
            )
            db.insert(
                "tags",
                SQLiteDatabase.CONFLICT_ABORT,
                ContentValues().apply {
                    put("id", 11L)
                    put("uuid", UUID.randomUUID().toString())
                    put("name", "ebi")
                    put("normalizedName", "ebi")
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
                    put("entryId", 1L)
                    put("tagId", 11L)
                },
            )
        }

        helper.runMigrationsAndValidate(
            dbName,
            9,
            true,
            DatabaseMigrations.MIGRATION_8_9,
        ).use { db ->
            // Original display text stays NFC-intact.
            db.query("SELECT title, body FROM entries WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Ìrìn sí ọdọ̀ ẹbí", c.getString(0))
                assertEquals("Mo ṣe oúnjẹ ní ụlọ̀ pẹ̀lú ɓaba.", c.getString(1))
            }

            // Colliding tags merged into earliest id (10) with normalized key "ebi".
            db.query("SELECT id, normalizedName FROM tags ORDER BY id ASC").use { c ->
                assertEquals(1, c.count)
                assertTrue(c.moveToFirst())
                assertEquals(10L, c.getLong(0))
                assertEquals("ebi", c.getString(1))
            }
            db.query("SELECT entryId, tagId FROM entry_tags").use { c ->
                assertEquals(1, c.count)
                assertTrue(c.moveToFirst())
                assertEquals(1L, c.getLong(0))
                assertEquals(10L, c.getLong(1))
            }

            // FTS contains entries 1 and 2, excludes unopened sealed letter 3.
            val ftsIds = mutableListOf<Long>()
            db.query("SELECT rowid FROM entries_fts ORDER BY rowid ASC").use { c ->
                while (c.moveToNext()) {
                    ftsIds.add(c.getLong(0))
                }
            }
            assertEquals(listOf(1L, 2L), ftsIds)

            // Plain ASCII queries match folded Yoruba/Igbo/Hausa text.
            for (query in listOf("se*", "odo*", "ulo*", "baba*", "ebi*")) {
                db.query("SELECT rowid FROM entries_fts WHERE entries_fts MATCH ?", arrayOf(query)).use { c ->
                    assertTrue("Expected query '$query' to match entry 1", c.moveToFirst())
                    assertEquals(1L, c.getLong(0))
                }
            }

            // Hidden vault entry is present in FTS.
            db.query("SELECT rowid FROM entries_fts WHERE entries_fts MATCH 'asiri*'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(2L, c.getLong(0))
            }

            // Unopened sealed letter token is absent from FTS.
            db.query("SELECT rowid FROM entries_fts WHERE entries_fts MATCH 'sealedtokenfuture*'").use { c ->
                assertEquals(0, c.count)
            }
        }
    }
}
