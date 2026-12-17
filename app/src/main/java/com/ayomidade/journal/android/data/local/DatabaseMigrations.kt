package com.ayomidade.journal.android.data.local

import androidx.room.migration.Migration

/**
 * Explicit Room migrations. Destructive migration is intentionally disabled so user journal data
 * is never silently dropped during schema updates.
 *
 * When bumping the database version in later phases, export the schema JSON under app/schemas/
 * and register MIGRATION_1_2 (and onward) here.
 */
object DatabaseMigrations {
    val ALL_MIGRATIONS: Array<Migration> = emptyArray()
}
