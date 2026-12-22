package com.ayomidade.journal.android.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data object CalendarRoute

@Serializable
data object SearchRoute

@Serializable
data object TagsRoute

@Serializable
data class DetailRoute(
    val entryId: Long,
    val fromVault: Boolean = false,
)

@Serializable
data class EditorRoute(
    val entryId: Long? = null,
    val initialDateIso: String? = null,
    val initialPrompt: String? = null,
    val isVaultEntry: Boolean = false,
)

@Serializable
data class InsightsRoute(
    val openPatterns: Boolean = false,
    val openYear: Boolean = false,
)

@Serializable
data object WeeklyReviewRoute

@Serializable
data class YearReviewRoute(val year: Int)

@Serializable
data class YearRecapShareRoute(val year: Int)

@Serializable
data object TemplatesRoute

@Serializable
data object RemindersRoute

@Serializable
data object SettingsRoute

@Serializable
data object ChangePinRoute

@Serializable
data object VaultRoute

@Serializable
data class ExportRoute(val singleEntryId: Long? = null)

@Serializable
data object AboutRoute

@Serializable
data object LicensesRoute

@Serializable
data object BackupHealthRoute

@Serializable
data object AutoBackupRoute

@Serializable
data object PrivacyProofRoute

@Serializable
data object LettersRoute

@Serializable
data object LetterComposerRoute

@Serializable
data class LetterOpeningRoute(
    val entryId: Long,
    val openedEarly: Boolean = false,
)

@Serializable
data object OnboardingTourRoute

