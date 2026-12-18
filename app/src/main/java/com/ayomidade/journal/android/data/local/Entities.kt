package com.ayomidade.journal.android.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation
import java.util.UUID

@Entity(
    tableName = "entries",
    indices = [
        Index(value = ["uuid"], unique = true),
        Index(value = ["entryDate"]),
        Index(value = ["mood"]),
        Index(value = ["entryDate", "mood"]),
        Index(value = ["entryDate", "createdAt", "id"]),
        Index(value = ["pinnedAt"]),
        Index(value = ["hidden"]),
        Index(value = ["kind", "openedAt", "sealedUntil"]),
    ],
)
data class EntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val uuid: String = UUID.randomUUID().toString(),
    val title: String,
    val body: String,
    val mood: Int,
    /** Plain calendar date stored as ISO yyyy-MM-dd, not derived from a timestamp. */
    val entryDate: String,
    /** UTC epoch milliseconds. */
    val createdAt: Long,
    /** UTC epoch milliseconds. */
    val updatedAt: Long,
    /** UTC epoch milliseconds when pinned, or null when not pinned. */
    val pinnedAt: Long? = null,
    /** True when the entry is stored inside the private vault. */
    @ColumnInfo(defaultValue = "0")
    val hidden: Boolean = false,
    /** "ENTRY" for normal entries or "LETTER" for letters to future you. */
    @ColumnInfo(defaultValue = "'ENTRY'")
    val kind: String = "ENTRY",
    /** ISO yyyy-MM-dd date on which a sealed letter becomes ready to open; null for normal entries. */
    val sealedUntil: String? = null,
    /** UTC epoch milliseconds when a letter was sealed; null for normal entries. */
    val sealedAt: Long? = null,
    /** UTC epoch milliseconds when a letter was opened; null while sealed or ready. */
    val openedAt: Long? = null,
    /** True when a letter was opened before its sealedUntil date. */
    @ColumnInfo(defaultValue = "0")
    val openedEarly: Boolean = false,
    /** Optional short label that stays visible while a letter is sealed. */
    val label: String? = null,
    /** Optional mood (1..5) recorded when a letter is opened. */
    val moodNow: Int? = null,
)

@Entity(
    tableName = "tags",
    indices = [
        Index(value = ["uuid"], unique = true),
        Index(value = ["normalizedName"], unique = true),
    ],
)
data class TagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val uuid: String = UUID.randomUUID().toString(),
    val name: String,
    val normalizedName: String,
)

@Entity(
    tableName = "entry_tags",
    primaryKeys = ["entryId", "tagId"],
    foreignKeys = [
        ForeignKey(
            entity = EntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TagEntity::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["entryId"]),
        Index(value = ["tagId"]),
    ],
)
data class EntryTagCrossRef(
    val entryId: Long,
    val tagId: Long,
)

/**
 * Encrypted photo or voice-note attachment owned by either a saved entry (entryId) or a draft (draftKey).
 * Uses ON DELETE SET NULL on entryId so attachments marked PENDING_DELETE survive the undo window.
 */
@Entity(
    tableName = "attachments",
    foreignKeys = [
        ForeignKey(
            entity = EntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["uuid"], unique = true),
        Index(value = ["entryId"]),
        Index(value = ["draftKey"]),
        Index(value = ["state"]),
        Index(value = ["entryId", "state", "type"]),
    ],
)
data class AttachmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val uuid: String = UUID.randomUUID().toString(),
    val entryId: Long? = null,
    val draftKey: Long? = null,
    /** Stored as "photo" or "audio". */
    val type: String,
    val mimeType: String,
    /** Plaintext byte size. */
    val byteSize: Long,
    /** Audio duration in milliseconds; null for photos. */
    val durationMs: Long? = null,
    /** Photo width in pixels; null for audio. */
    val width: Int? = null,
    /** Photo height in pixels; null for audio. */
    val height: Int? = null,
    /** Lowercase hex SHA-256 digest of the plaintext bytes. */
    val sha256: String,
    /** UTC epoch milliseconds. */
    val createdAt: Long,
    /** "ACTIVE" or "PENDING_DELETE". */
    val state: String = "ACTIVE",
    /** UTC epoch milliseconds when marked PENDING_DELETE; null when ACTIVE. */
    val pendingDeleteAt: Long? = null,
    /** True when orphan cleanup found the encrypted file missing on disk. */
    val isFileMissing: Boolean = false,
)

@Entity(tableName = "drafts")
data class DraftEntity(
    /** 0 for a new unsaved entry, or the entry's id for an unsaved edit. */
    @PrimaryKey val key: Long,
    val entryId: Long?,
    val title: String,
    val body: String,
    val mood: Int,
    /** Plain calendar date stored as ISO yyyy-MM-dd. */
    val entryDate: String,
    /** Unit-separator (\u001F) delimited tag names so commas and spaces remain intact. */
    val tagsSerialized: String,
    val updatedAt: Long,
)

/**
 * Standalone FTS4 index over title, body, and space-joined tag names.
 * rowid mirrors entries.id and is kept strictly in sync inside database transactions.
 */
@Fts4(tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "entries_fts")
data class EntryFtsEntity(
    @PrimaryKey
    @ColumnInfo(name = "rowid")
    val rowId: Long,
    val title: String,
    val body: String,
    val tags: String,
)

data class EntryWithTags(
    @Embedded val entry: EntryEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = EntryTagCrossRef::class,
            parentColumn = "entryId",
            entityColumn = "tagId",
        ),
    )
    val tags: List<TagEntity>,
)

@Entity(
    tableName = "templates",
    indices = [
        Index(value = ["uuid"], unique = true),
        Index(value = ["sortOrder", "id"]),
    ],
)
data class TemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val uuid: String = UUID.randomUUID().toString(),
    val name: String,
    val body: String,
    /** UTC epoch milliseconds. */
    val createdAt: Long,
    /** UTC epoch milliseconds. */
    val updatedAt: Long,
    val sortOrder: Int = 0,
)

/**
 * Local-only backup destination (folder or linked cloud document via SAF).
 * Intentionally excluded from backup archives and restore operations.
 */
@Entity(
    tableName = "backup_destinations",
    indices = [
        Index(value = ["uri"], unique = true),
        Index(value = ["type", "enabled"]),
    ],
)
data class BackupDestinationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    /** "local_folder" or "cloud_file". */
    val type: String,
    val label: String,
    val uri: String,
    /** UTC epoch milliseconds of the last backup attempt, or null if never run. */
    val lastAttemptAt: Long? = null,
    /** UTC epoch milliseconds of the last successful backup, or null if never succeeded. */
    val lastSuccessAt: Long? = null,
    /** "never_run", "verified", "saved_unverified", "failed", or "needs_attention". */
    val lastStatus: String,
    /** Ciphertext size in bytes of the last successful backup, or null. */
    val lastSizeBytes: Long? = null,
    /** Number of dated backups to retain for folder destinations (1..20). */
    val keepCount: Int,
    val enabled: Boolean,
)
