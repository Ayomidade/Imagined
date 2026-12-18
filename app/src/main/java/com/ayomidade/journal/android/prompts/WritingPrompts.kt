package com.ayomidade.journal.android.prompts

import com.ayomidade.journal.android.model.CalendarDate
import java.time.LocalDate
import kotlin.random.Random

enum class PromptTheme(val label: String) {
    REFLECTION("Reflection"),
    GRATITUDE("Gratitude"),
    GROWTH("Growth"),
    CLARITY("Clarity"),
    CONNECTION("Connection"),
    CREATIVITY("Creativity"),
    REST("Rest"),
    EVERYDAY_LIFE("Everyday life"),
}

data class WritingPrompt(
    val id: String,
    val theme: PromptTheme,
    val text: String,
)

data class BuiltInTemplate(
    val id: String,
    val name: String,
    val body: String,
)

object WritingPrompts {
    val ALL: List<WritingPrompt> = listOf(
        // Reflection (6)
        WritingPrompt("ref_1", PromptTheme.REFLECTION, "What moment from today keeps returning to your mind?"),
        WritingPrompt("ref_2", PromptTheme.REFLECTION, "How is your energy feeling right now, and what shaped it?"),
        WritingPrompt("ref_3", PromptTheme.REFLECTION, "What small detail did you notice today that you usually rush past?"),
        WritingPrompt("ref_4", PromptTheme.REFLECTION, "What surprised you most about how this week unfolded?"),
        WritingPrompt("ref_5", PromptTheme.REFLECTION, "If today had a short chapter title, what would you call it?"),
        WritingPrompt("ref_6", PromptTheme.REFLECTION, "What is one feeling you kept quiet today that deserves a line here?"),

        // Gratitude (6)
        WritingPrompt("gra_1", PromptTheme.GRATITUDE, "What ordinary comfort made today a little easier?"),
        WritingPrompt("gra_2", PromptTheme.GRATITUDE, "Who did something thoughtful for you recently, big or small?"),
        WritingPrompt("gra_3", PromptTheme.GRATITUDE, "What is something about your home or surroundings you appreciate today?"),
        WritingPrompt("gra_4", PromptTheme.GRATITUDE, "Which part of your daily routine quietly brings you steadiness?"),
        WritingPrompt("gra_5", PromptTheme.GRATITUDE, "What recent skill or habit are you glad your past self built?"),
        WritingPrompt("gra_6", PromptTheme.GRATITUDE, "What went smoothly today that could easily have been stressful?"),

        // Growth (6)
        WritingPrompt("gro_1", PromptTheme.GROWTH, "What is something you handled better recently than you would have a year ago?"),
        WritingPrompt("gro_2", PromptTheme.GROWTH, "What mistake or detour taught you something useful lately?"),
        WritingPrompt("gro_3", PromptTheme.GROWTH, "Where in your life are you ready to take one small, honest step?"),
        WritingPrompt("gro_4", PromptTheme.GROWTH, "What is a topic or craft you feel genuinely curious to explore?"),
        WritingPrompt("gro_5", PromptTheme.GROWTH, "Which boundary has been protecting your time and calm best?"),
        WritingPrompt("gro_6", PromptTheme.GROWTH, "What challenge taught you patience without asking your permission?"),

        // Clarity (6)
        WritingPrompt("cla_1", PromptTheme.CLARITY, "What is taking up the most space in your head right now?"),
        WritingPrompt("cla_2", PromptTheme.CLARITY, "If you could finish only one thing tomorrow, what would matter most?"),
        WritingPrompt("cla_3", PromptTheme.CLARITY, "What decision have you been putting off, and what makes it feel heavy?"),
        WritingPrompt("cla_4", PromptTheme.CLARITY, "What is within your control today, and what can you set down?"),
        WritingPrompt("cla_5", PromptTheme.CLARITY, "What would a simpler version of next week look like?"),
        WritingPrompt("cla_6", PromptTheme.CLARITY, "What question do you wish you had a clearer answer to right now?"),

        // Connection (6)
        WritingPrompt("con_1", PromptTheme.CONNECTION, "Who have you been thinking about lately that you would like to message?"),
        WritingPrompt("con_2", PromptTheme.CONNECTION, "What conversation stayed with you long after it ended?"),
        WritingPrompt("con_3", PromptTheme.CONNECTION, "When did you feel most understood by someone recently?"),
        WritingPrompt("con_4", PromptTheme.CONNECTION, "What kind of friend or partner do you want to be this month?"),
        WritingPrompt("con_5", PromptTheme.CONNECTION, "Share a memory of someone whose laughter you never forget."),
        WritingPrompt("con_6", PromptTheme.CONNECTION, "How did you show care for another person this week?"),

        // Creativity (6)
        WritingPrompt("cre_1", PromptTheme.CREATIVITY, "What idea has been tugging at your sleeve even if it feels half-formed?"),
        WritingPrompt("cre_2", PromptTheme.CREATIVITY, "Describe a place you love using only sounds, textures, and light."),
        WritingPrompt("cre_3", PromptTheme.CREATIVITY, "If you had one completely free afternoon with no chores, what would you make?"),
        WritingPrompt("cre_4", PromptTheme.CREATIVITY, "What book, song, or image caught your imagination recently?"),
        WritingPrompt("cre_5", PromptTheme.CREATIVITY, "Write a short list of things you want to try simply because they sound fun."),
        WritingPrompt("cre_6", PromptTheme.CREATIVITY, "What problem could you look at from a slightly stranger angle today?"),

        // Rest (6)
        WritingPrompt("res_1", PromptTheme.REST, "What does real rest feel like for you when you are not checking the clock?"),
        WritingPrompt("res_2", PromptTheme.REST, "What expectation can you give yourself permission to soften tonight?"),
        WritingPrompt("res_3", PromptTheme.REST, "When did you last feel unhurried, and what were you doing?"),
        WritingPrompt("res_4", PromptTheme.REST, "What small ritual helps you leave the workday behind?"),
        WritingPrompt("res_5", PromptTheme.REST, "What does your body seem to be asking for today?"),
        WritingPrompt("res_6", PromptTheme.REST, "Name one unfinished task that can safely wait until tomorrow."),

        // Everyday life (8)
        WritingPrompt("evl_1", PromptTheme.EVERYDAY_LIFE, "How did your commute or daily errand go today, and what did you notice along the way?"),
        WritingPrompt("evl_2", PromptTheme.EVERYDAY_LIFE, "What meal or snack comforted you today, or what are you craving from home?"),
        WritingPrompt("evl_3", PromptTheme.EVERYDAY_LIFE, "Which family member or friend checked in on you recently, even with a short message?"),
        WritingPrompt("evl_4", PromptTheme.EVERYDAY_LIFE, "When everyday bills, power outages, or delays tested your patience today, what helped you reset?"),
        WritingPrompt("evl_5", PromptTheme.EVERYDAY_LIFE, "What small kindness did you see in your neighborhood, market, or workplace today?"),
        WritingPrompt("evl_6", PromptTheme.EVERYDAY_LIFE, "How did your work, study, or side project move forward today, even in a tiny way?"),
        WritingPrompt("evl_7", PromptTheme.EVERYDAY_LIFE, "What ordinary sound or sight from your street made you feel grounded today?"),
        WritingPrompt("evl_8", PromptTheme.EVERYDAY_LIFE, "What small joy made today feel lighter without costing a thing?"),
    )

    private const val CYCLE_STRIDE = 17L
    private const val CYCLE_SHIFT = 7L

    /**
     * Picks a deterministic prompt for [date] in [language], independent of time zone.
     * Falls back to English if the requested pack is empty.
     */
    fun promptOfTheDay(
        date: CalendarDate,
        language: com.ayomidade.journal.android.i18n.AppLanguage =
            com.ayomidade.journal.android.i18n.AppLanguage.EN,
    ): WritingPrompt {
        val pool = LocalPromptPacks.promptsFor(language).ifEmpty { ALL }
        val count = pool.size.toLong()
        val epochDay = LocalDate.of(date.year, date.month, date.day).toEpochDay()
        val cycle = Math.floorDiv(epochDay, count)
        val index = Math.floorMod(epochDay * CYCLE_STRIDE + cycle * CYCLE_SHIFT, count).toInt()
        return pool[index]
    }

    fun randomPrompt(
        excludeId: String? = null,
        random: Random = Random.Default,
        language: com.ayomidade.journal.android.i18n.AppLanguage =
            com.ayomidade.journal.android.i18n.AppLanguage.EN,
    ): WritingPrompt {
        val pool = LocalPromptPacks.promptsFor(language).ifEmpty { ALL }
        if (pool.size <= 1 || excludeId == null) {
            return pool[random.nextInt(pool.size)]
        }
        val candidates = pool.filter { it.id != excludeId }
        return if (candidates.isEmpty()) pool[0] else candidates[random.nextInt(candidates.size)]
    }

    /** Inserts [promptText] as the first line of the body while keeping any existing text intact. */
    fun insertPrompt(existingBody: String, promptText: String): String {
        val cleanPrompt = promptText.trim()
        if (cleanPrompt.isEmpty()) return existingBody
        val trimmedStart = existingBody.trimStart('\n', '\r')
        if (trimmedStart.isBlank()) return "$cleanPrompt\n\n"
        return "$cleanPrompt\n\n$trimmedStart"
    }

    /** Appends [templateBody] below [existingBody] while keeping any existing text intact. */
    fun insertTemplate(existingBody: String, templateBody: String): String {
        val cleanTemplate = templateBody.trimEnd()
        if (cleanTemplate.isEmpty()) return existingBody
        if (existingBody.isBlank()) return cleanTemplate
        val trimmedEnd = existingBody.trimEnd()
        return "$trimmedEnd\n\n$cleanTemplate"
    }
}

object BuiltInTemplates {
    val ALL: List<BuiltInTemplate> = listOf(
        BuiltInTemplate(
            id = "builtin_gratitude",
            name = "Gratitude",
            body = "Three things I am grateful for today:\n1. \n2. \n3. \n\nOne person who brightened my day:\n",
        ),
        BuiltInTemplate(
            id = "builtin_daily_review",
            name = "Daily review",
            body = "Highlight of today:\n\nWhat challenged me:\n\nWhat I learned:\n\nOne focus for tomorrow:\n",
        ),
        BuiltInTemplate(
            id = "builtin_weekly_review",
            name = "Weekly review",
            body = "Wins from this week:\n\nMoments worth remembering:\n\nWhat drained my energy:\n\nWhat I want more of next week:\n",
        ),
        BuiltInTemplate(
            id = "builtin_tough_day",
            name = "Tough day",
            body = "What happened:\n\nWhat I am feeling right now:\n\nWhat is inside my control:\n\nOne kind thing I can do for myself tonight:\n",
        ),
        BuiltInTemplate(
            id = "builtin_ideas",
            name = "Ideas",
            body = "Spark or thought:\n\nWhy it feels interesting:\n\nTiny first step to test it:\n",
        ),
    )
}
