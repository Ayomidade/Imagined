package com.ayomidade.journal.android.i18n

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * Supported in-app languages for Velora.
 * [pcm] (Nigerian Pidgin), [yo] (Yoruba), [ig] (Igbo), and [ha] (Hausa) are marked Beta
 * until reviewed by native speakers.
 */
enum class AppLanguage(
    val storageValue: String,
    val bcp47Tag: String?,
    val isBeta: Boolean,
    val usesSystemDiacriticFonts: Boolean,
) {
    SYSTEM(
        storageValue = "system",
        bcp47Tag = null,
        isBeta = false,
        usesSystemDiacriticFonts = false,
    ),
    EN(
        storageValue = "en",
        bcp47Tag = "en",
        isBeta = false,
        usesSystemDiacriticFonts = false,
    ),
    PCM(
        storageValue = "pcm",
        bcp47Tag = "pcm",
        isBeta = true,
        usesSystemDiacriticFonts = false,
    ),
    YO(
        storageValue = "yo",
        bcp47Tag = "yo",
        isBeta = true,
        usesSystemDiacriticFonts = true,
    ),
    IG(
        storageValue = "ig",
        bcp47Tag = "ig",
        isBeta = true,
        usesSystemDiacriticFonts = true,
    ),
    HA(
        storageValue = "ha",
        bcp47Tag = "ha",
        isBeta = true,
        usesSystemDiacriticFonts = true,
    );

    companion object {
        fun fromStorage(value: String?): AppLanguage =
            entries.firstOrNull { it.storageValue == value } ?: SYSTEM

        fun fromLanguageTag(tag: String?): AppLanguage {
            if (tag.isNullOrBlank()) return SYSTEM
            val primary = tag.trim().lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')
            return when (primary) {
                "en" -> EN
                "pcm" -> PCM
                "yo" -> YO
                "ig" -> IG
                "ha" -> HA
                else -> EN
            }
        }
    }
}

object LanguageManager {

    /**
     * Applies the selected app language using Android 13+ [LocaleManager] when available
     * and [AppCompatDelegate.setApplicationLocales] on Android 8 to 12.
     */
    fun applyLanguage(context: Context, language: AppLanguage) {
        val tag = language.bcp47Tag
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = context.getSystemService(LocaleManager::class.java)
            if (localeManager != null) {
                localeManager.applicationLocales = if (tag == null) {
                    LocaleList.getEmptyLocaleList()
                } else {
                    LocaleList.forLanguageTags(tag)
                }
                return
            }
        }
        val list = if (tag == null) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(tag)
        }
        AppCompatDelegate.setApplicationLocales(list)
    }

    /** Resolves the effective [AppLanguage] currently active in [context] resources. */
    fun resolveEffectiveLanguage(selected: AppLanguage, context: Context? = null): AppLanguage {
        if (selected != AppLanguage.SYSTEM) return selected
        val activeTag = context?.resources?.configuration?.locales?.get(0)?.toLanguageTag()
            ?: Locale.getDefault().toLanguageTag()
        return AppLanguage.fromLanguageTag(activeTag)
    }

    /**
     * Resolves a [Locale] safe for JDK/Android date and number formatting.
     * Nigerian Pidgin (`pcm`) is missing from many ICU builds, so formatting falls back
     * gracefully to Nigerian English (`en-NG`) or English (`en`).
     */
    fun resolveFormattingLocale(selected: AppLanguage, context: Context? = null): Locale {
        val effective = resolveEffectiveLanguage(selected, context)
        return when (effective) {
            AppLanguage.PCM -> Locale.forLanguageTag("en-NG")
            AppLanguage.YO -> safeLocale("yo-NG", Locale.forLanguageTag("en-NG"))
            AppLanguage.IG -> safeLocale("ig-NG", Locale.forLanguageTag("en-NG"))
            AppLanguage.HA -> safeLocale("ha-NG", Locale.forLanguageTag("en-NG"))
            AppLanguage.EN, AppLanguage.SYSTEM -> {
                val active = context?.resources?.configuration?.locales?.get(0) ?: Locale.getDefault()
                if (active.language.equals("pcm", ignoreCase = true)) {
                    Locale.forLanguageTag("en-NG")
                } else {
                    active
                }
            }
        }
    }

    private fun safeLocale(tag: String, fallback: Locale): Locale {
        val candidate = Locale.forLanguageTag(tag)
        return if (candidate.language.isNotBlank()) candidate else fallback
    }

    /** Formats a number using the selected locale with safe fallback for `pcm`. */
    fun formatNumber(value: Number, selected: AppLanguage, context: Context? = null): String {
        val locale = resolveFormattingLocale(selected, context)
        return runCatching { NumberFormat.getNumberInstance(locale).format(value) }
            .getOrElse { NumberFormat.getNumberInstance(Locale.ENGLISH).format(value) }
    }

    /** Formats a [LocalDate] using the selected locale with safe fallback for `pcm`. */
    fun formatDate(
        date: LocalDate,
        style: FormatStyle = FormatStyle.MEDIUM,
        selected: AppLanguage = AppLanguage.SYSTEM,
        context: Context? = null,
    ): String {
        val locale = resolveFormattingLocale(selected, context)
        return runCatching {
            DateTimeFormatter.ofLocalizedDate(style).withLocale(locale).format(date)
        }.getOrElse {
            DateTimeFormatter.ofLocalizedDate(style).withLocale(Locale.ENGLISH).format(date)
        }
    }
}
