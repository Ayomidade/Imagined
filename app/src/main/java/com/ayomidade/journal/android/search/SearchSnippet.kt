package com.ayomidade.journal.android.search

import com.ayomidade.journal.android.i18n.TextNormalizer

data class HighlightedSnippet(
    val text: String,
    val ranges: List<IntRange>,
)

/**
 * Pure-Kotlin helper that builds a short snippet centered near the first matched word prefix
 * and computes non-overlapping character ranges to highlight in search results.
 */
object SearchSnippet {

    private const val DEFAULT_MAX_LENGTH = 160
    private const val LEADING_CONTEXT_CHARS = 48

    private fun isCombiningMark(ch: Char): Boolean {
        val type = Character.getType(ch)
        return type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt()
    }

    fun isWordChar(ch: Char): Boolean = ch.isLetterOrDigit() || ch == '_' || isCombiningMark(ch)

    /**
     * Finds all case-insensitive and diacritic-insensitive word-prefix matches for [tokens]
     * inside [text]. Returned ranges are inclusive and sorted with overlaps merged.
     */
    fun findMatchRanges(text: String, tokens: List<String>): List<IntRange> {
        if (text.isEmpty() || tokens.isEmpty()) return emptyList()
        val normalizedTokens = tokens
            .map { TextNormalizer.stripDiacriticsAndFold(it) }
            .filter { it.isNotEmpty() }
            .distinct()
        if (normalizedTokens.isEmpty()) return emptyList()

        val rawRanges = mutableListOf<IntRange>()
        var i = 0
        val length = text.length
        while (i < length) {
            if (!isWordChar(text[i]) || isCombiningMark(text[i])) {
                i++
                continue
            }
            val wordStart = i
            val foldedBuilder = StringBuilder()
            val origEndByFoldedIndex = ArrayList<Int>()
            while (i < length && isWordChar(text[i])) {
                val clusterStart = i
                i++
                while (i < length && isCombiningMark(text[i])) {
                    i++
                }
                val folded = TextNormalizer.stripDiacriticsAndFold(text.substring(clusterStart, i))
                for (ch in folded) {
                    foldedBuilder.append(ch)
                    origEndByFoldedIndex.add(i)
                }
            }
            val word = foldedBuilder.toString()
            for (token in normalizedTokens) {
                if (word.startsWith(token) && token.length <= origEndByFoldedIndex.size) {
                    val matchEnd = origEndByFoldedIndex[token.length - 1]
                    rawRanges.add(wordStart until matchEnd)
                }
            }
        }
        return mergeRanges(rawRanges)
    }

    /**
     * Collapses line breaks to single spaces and extracts a readable window around the earliest
     * matching token (or the start of the body when no text query token appears in the body).
     */
    fun buildBodySnippet(
        body: String,
        tokens: List<String>,
        maxLength: Int = DEFAULT_MAX_LENGTH,
    ): HighlightedSnippet {
        val flattened = body.trim().replace(Regex("\\s+"), " ")
        if (flattened.isEmpty()) return HighlightedSnippet(text = "", ranges = emptyList())

        val allMatches = findMatchRanges(flattened, tokens)
        if (flattened.length <= maxLength) {
            return HighlightedSnippet(text = flattened, ranges = allMatches)
        }

        val firstMatchStart = allMatches.firstOrNull()?.first ?: 0
        val desiredStart = if (firstMatchStart > LEADING_CONTEXT_CHARS) {
            firstMatchStart - LEADING_CONTEXT_CHARS
        } else {
            0
        }
        val windowStart = snapStartToWordBoundary(flattened, desiredStart)
        val rawEnd = (windowStart + maxLength).coerceAtMost(flattened.length)
        val windowEnd = snapEndToWordBoundary(flattened, windowStart, rawEnd)

        val prefix = if (windowStart > 0) "..." else ""
        val suffix = if (windowEnd < flattened.length) "..." else ""
        val snippetText = prefix + flattened.substring(windowStart, windowEnd).trim() + suffix
        val adjustedRanges = findMatchRanges(snippetText, tokens)
        return HighlightedSnippet(text = snippetText, ranges = adjustedRanges)
    }

    private fun snapStartToWordBoundary(text: String, desired: Int): Int {
        if (desired <= 0) return 0
        var pos = desired
        while (pos < text.length && isWordChar(text[pos]) && pos - desired < 18) {
            pos++
        }
        while (pos < text.length && text[pos].isWhitespace()) {
            pos++
        }
        return if (pos >= text.length) desired else pos
    }

    private fun snapEndToWordBoundary(text: String, start: Int, rawEnd: Int): Int {
        if (rawEnd >= text.length) return text.length
        var pos = rawEnd
        while (pos > start + 24 && isWordChar(text[pos - 1]) && isWordChar(text[pos])) {
            pos--
        }
        return pos.coerceAtLeast(start + 1)
    }

    private fun mergeRanges(ranges: List<IntRange>): List<IntRange> {
        if (ranges.size <= 1) return ranges
        val sorted = ranges.sortedWith(compareBy<IntRange> { it.first }.thenBy { it.last })
        val merged = mutableListOf<IntRange>()
        var current = sorted.first()
        for (idx in 1 until sorted.size) {
            val next = sorted[idx]
            if (next.first <= current.last + 1) {
                current = current.first..maxOf(current.last, next.last)
            } else {
                merged.add(current)
                current = next
            }
        }
        merged.add(current)
        return merged
    }
}
