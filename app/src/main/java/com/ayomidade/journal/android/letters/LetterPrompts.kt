package com.ayomidade.journal.android.letters

import androidx.annotation.StringRes
import com.ayomidade.journal.android.R

/**
 * Built-in writing prompts tailored for letters to a future self.
 */
object LetterPrompts {
    val allPromptResIds: List<Int> = listOf(
        R.string.letter_prompt_1,
        R.string.letter_prompt_2,
        R.string.letter_prompt_3,
        R.string.letter_prompt_4,
        R.string.letter_prompt_5,
        R.string.letter_prompt_6,
        R.string.letter_prompt_7,
        R.string.letter_prompt_8,
        R.string.letter_prompt_9,
        R.string.letter_prompt_10,
    )

    @StringRes
    fun promptAt(index: Int): Int = allPromptResIds[Math.floorMod(index, allPromptResIds.size)]
}
