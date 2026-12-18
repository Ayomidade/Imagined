package com.ayomidade.journal.android.i18n

import java.text.Normalizer
import java.util.Locale

/**
 * Unicode NFC normalization and diacritic-folding helpers used across Yoruba, Igbo, Hausa,
 * Nigerian Pidgin, and English text. Ensures search and tag matching ignore tone marks,
 * dot-below vowels/consonants, and hooked letters consistently on every Android version
 * and SQLCipher build.
 */
object TextNormalizer {

    private val COMBINING_MARKS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val WHITESPACE_REGEX = Regex("\\s+")

    /**
     * Explicit fallback mapping for African Latin letters whose base glyph is not always
     * exposed through NFD decomposition (for example Hausa hooked letters and strokes).
     */
    private val SPECIAL_LETTER_FOLDS: Map<Char, Char> = mapOf(
        '\u0181' to 'b', '\u0253' to 'b', // Ɓ, ɓ
        '\u018A' to 'd', '\u0257' to 'd', // Ɗ, ɗ
        '\u0198' to 'k', '\u0199' to 'k', // Ƙ, ƙ
        '\u01B3' to 'y', '\u01B4' to 'y', // Ƴ, ƴ
        '\u014A' to 'n', '\u014B' to 'n', // Ŋ, ŋ
        '\u0110' to 'd', '\u0111' to 'd', // Đ, đ
        '\u0141' to 'l', '\u0142' to 'l', // Ł, ł
        '\u00D8' to 'o', '\u00F8' to 'o', // Ø, ø
    )

    /** Returns text normalized to composed Unicode (NFC). */
    fun toNfc(text: String): String {
        if (text.isEmpty()) return text
        return Normalizer.normalize(text, Normalizer.Form.NFC)
    }

    /** Returns true when [text] is already in composed Unicode (NFC). */
    fun isNfc(text: String): Boolean =
        text.isEmpty() || Normalizer.isNormalized(text, Normalizer.Form.NFC)

    /**
     * Strips diacritics, folds African extended letters to plain ASCII equivalents,
     * and lowercases using [Locale.ROOT]. Preserves spacing and non-letter tokens.
     */
    fun stripDiacriticsAndFold(text: String): String {
        if (text.isEmpty()) return ""
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        val stripped = COMBINING_MARKS_REGEX.replace(decomposed, "")
        val sb = StringBuilder(stripped.length)
        for (ch in stripped) {
            val mapped = SPECIAL_LETTER_FOLDS[ch]
            if (mapped != null) {
                sb.append(mapped)
            } else {
                sb.append(ch.lowercaseChar())
            }
        }
        return sb.toString()
    }

    /**
     * Normalizes user text for FTS4 indexing so queries like "se" match "ṣe" and "odo" match "ọdọ".
     */
    fun normalizeForSearchIndex(text: String): String =
        stripDiacriticsAndFold(text).trim()

    /**
     * Normalizes a search query string for FTS4 matching using the same folding rules as the index.
     */
    fun normalizeForSearchQuery(query: String): String =
        WHITESPACE_REGEX.replace(stripDiacriticsAndFold(query).trim(), " ")

    /**
     * Normalizes a tag name for case-insensitive and diacritic-insensitive uniqueness and matching.
     */
    fun normalizeTagKey(rawName: String): String =
        WHITESPACE_REGEX.replace(stripDiacriticsAndFold(rawName).trim(), " ")
}
