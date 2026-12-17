package com.ayomidade.journal.android.model

import androidx.annotation.StringRes
import com.ayomidade.journal.android.R

enum class Mood(val value: Int, @StringRes val labelRes: Int) {
    ROUGH(1, R.string.mood_rough),
    LOW(2, R.string.mood_low),
    STEADY(3, R.string.mood_steady),
    GOOD(4, R.string.mood_good),
    BRIGHT(5, R.string.mood_bright);

    companion object {
        fun fromValue(value: Int): Mood =
            entries.firstOrNull { it.value == value } ?: STEADY
    }
}
