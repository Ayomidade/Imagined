package com.ayomidade.journal.android.data.local

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.ayomidade.journal.android.model.AttachmentState
import com.ayomidade.journal.android.model.AttachmentType
import com.ayomidade.journal.android.model.EntryVisibilityFilter
import com.ayomidade.journal.android.model.SearchCursor
import com.ayomidade.journal.android.model.SearchFilters
import com.ayomidade.journal.android.model.SearchSort
import com.ayomidade.journal.android.i18n.TextNormalizer
import com.ayomidade.journal.android.model.TagMatchMode

internal data class BuiltSearchQueries(
    val pageQuery: SupportSQLiteQuery,
    val countQuery: SupportSQLiteQuery,
)

/**
 * Builds strictly parameterized SQLite queries for filtered, keyset-paginated entry search.
 * User-supplied text, tags, and dates are always passed as bind arguments, never concatenated.
 */
internal object SearchQueryBuilder {

    fun build(
        ftsQuery: String?,
        filters: SearchFilters,
        sort: SearchSort,
        cursor: SearchCursor?,
        limitPlusOne: Int,
        visibility: EntryVisibilityFilter = EntryVisibilityFilter.VISIBLE_ONLY,
        includeUnopenedLetters: Boolean = false,
    ): BuiltSearchQueries {
        val fromClause = StringBuilder("FROM entries e")
        val whereParts = mutableListOf<String>()
        val baseArgs = mutableListOf<Any>()

        when (visibility) {
            EntryVisibilityFilter.VISIBLE_ONLY -> whereParts.add("e.hidden = 0")
            EntryVisibilityFilter.HIDDEN_ONLY -> whereParts.add("e.hidden = 1")
            EntryVisibilityFilter.ALL -> Unit
        }
        if (!includeUnopenedLetters) {
            whereParts.add("(e.kind != 'LETTER' OR e.openedAt IS NOT NULL)")
        }

        if (ftsQuery != null) {
            fromClause.append(" INNER JOIN entries_fts ON e.id = entries_fts.rowid")
            whereParts.add("entries_fts MATCH ?")
            baseArgs.add(ftsQuery)
        }

        val normalizedTags = filters.normalizedTags
            .map { TextNormalizer.normalizeTagKey(it) }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()

        if (normalizedTags.isNotEmpty()) {
            val placeholders = normalizedTags.joinToString(separator = ", ") { "?" }
            when (filters.tagMatchMode) {
                TagMatchMode.ANY -> {
                    whereParts.add(
                        "EXISTS (SELECT 1 FROM entry_tags et " +
                            "INNER JOIN tags t ON t.id = et.tagId " +
                            "WHERE et.entryId = e.id AND t.normalizedName IN ($placeholders))",
                    )
                    baseArgs.addAll(normalizedTags)
                }
                TagMatchMode.ALL -> {
                    whereParts.add(
                        "(SELECT COUNT(DISTINCT t.id) FROM entry_tags et " +
                            "INNER JOIN tags t ON t.id = et.tagId " +
                            "WHERE et.entryId = e.id AND t.normalizedName IN ($placeholders)) = ?",
                    )
                    baseArgs.addAll(normalizedTags)
                    baseArgs.add(normalizedTags.size)
                }
            }
        }

        val rawMin = filters.minMood
        val rawMax = filters.maxMood
        if (rawMin != null && rawMax != null) {
            val lo = minOf(rawMin, rawMax).coerceIn(1, 5)
            val hi = maxOf(rawMin, rawMax).coerceIn(1, 5)
            whereParts.add("e.mood >= ? AND e.mood <= ?")
            baseArgs.add(lo)
            baseArgs.add(hi)
        } else if (rawMin != null) {
            whereParts.add("e.mood >= ?")
            baseArgs.add(rawMin.coerceIn(1, 5))
        } else if (rawMax != null) {
            whereParts.add("e.mood <= ?")
            baseArgs.add(rawMax.coerceIn(1, 5))
        }

        if (filters.startDate != null) {
            whereParts.add("e.entryDate >= ?")
            baseArgs.add(filters.startDate.toIsoString())
        }
        if (filters.endDate != null) {
            whereParts.add("e.entryDate <= ?")
            baseArgs.add(filters.endDate.toIsoString())
        }

        if (filters.hasPhotos) {
            whereParts.add(
                "EXISTS (SELECT 1 FROM attachments a " +
                    "WHERE a.entryId = e.id AND a.state = ? AND a.type = ?)",
            )
            baseArgs.add(AttachmentState.ACTIVE.storageValue)
            baseArgs.add(AttachmentType.PHOTO.storageValue)
        }
        if (filters.hasVoiceNotes) {
            whereParts.add(
                "EXISTS (SELECT 1 FROM attachments a " +
                    "WHERE a.entryId = e.id AND a.state = ? AND a.type = ?)",
            )
            baseArgs.add(AttachmentState.ACTIVE.storageValue)
            baseArgs.add(AttachmentType.AUDIO.storageValue)
        }

        val baseWhere = if (whereParts.isEmpty()) "" else " WHERE " + whereParts.joinToString(" AND ")
        val countQuery = SimpleSQLiteQuery(
            "SELECT COUNT(*) $fromClause$baseWhere",
            baseArgs.toTypedArray(),
        )

        val pageWhereParts = ArrayList<String>(whereParts.size + 1).apply { addAll(whereParts) }
        val pageArgs = ArrayList<Any>(baseArgs.size + 6).apply { addAll(baseArgs) }

        if (cursor != null) {
            val op = when (sort) {
                SearchSort.NEWEST -> "<"
                SearchSort.OLDEST -> ">"
            }
            pageWhereParts.add(
                "(e.entryDate $op ? OR (e.entryDate = ? AND " +
                    "(e.createdAt $op ? OR (e.createdAt = ? AND e.id $op ?))))",
            )
            pageArgs.add(cursor.entryDate)
            pageArgs.add(cursor.entryDate)
            pageArgs.add(cursor.createdAt)
            pageArgs.add(cursor.createdAt)
            pageArgs.add(cursor.id)
        }

        val dir = when (sort) {
            SearchSort.NEWEST -> "DESC"
            SearchSort.OLDEST -> "ASC"
        }
        val pageWhere = if (pageWhereParts.isEmpty()) "" else " WHERE " + pageWhereParts.joinToString(" AND ")
        pageArgs.add(limitPlusOne.coerceAtLeast(1))
        val pageSql = "SELECT e.* $fromClause$pageWhere " +
            "ORDER BY e.entryDate $dir, e.createdAt $dir, e.id $dir LIMIT ?"

        return BuiltSearchQueries(
            pageQuery = SimpleSQLiteQuery(pageSql, pageArgs.toTypedArray()),
            countQuery = countQuery,
        )
    }
}
