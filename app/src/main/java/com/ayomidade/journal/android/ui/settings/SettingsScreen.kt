package com.ayomidade.journal.android.ui.settings

import android.os.Build
import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AddToHomeScreen
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ayomidade.journal.android.BuildConfig
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.backup.BackupHealthSnapshot
import com.ayomidade.journal.android.i18n.AppLanguage
import com.ayomidade.journal.android.model.ThemeMode
import com.ayomidade.journal.android.model.UserSettings
import com.ayomidade.journal.android.model.WeekStart
import com.ayomidade.journal.android.security.BiometricAvailability
import com.ayomidade.journal.android.ui.components.VeloraEmblem
import com.ayomidade.journal.android.ui.components.VeloraWordmark
import com.ayomidade.journal.android.ui.reminders.formatReminderTime
import com.ayomidade.journal.android.ui.security.secureDialogProperties
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: UserSettings,
    currentEntryCount: Int,
    attachmentCount: Int,
    usedMediaBytes: Long,
    freeSpaceBytes: Long,
    audioCount: Int = 0,
    audioBytes: Long = 0L,
    hasSafetySnapshot: Boolean,
    biometricAvailability: BiometricAvailability,
    isWideLayout: Boolean,
    onBackupNow: () -> Unit,
    onRestoreFromBackup: () -> Unit,
    onUndoRestore: () -> Unit,
    onDeleteSafetySnapshot: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onChangePin: () -> Unit,
    onToggleAllowScreenshots: (Boolean) -> Unit,
    onLockNow: () -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onSelectWeekStart: (WeekStart) -> Unit,
    onOpenTags: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenInsights: () -> Unit = {},
    onOpenReminders: () -> Unit = {},
    onOpenTemplates: () -> Unit = {},
    onToggleShowPromptOfTheDay: (Boolean) -> Unit = {},
    onToggleShowOnThisDay: (Boolean) -> Unit = {},
    onToggleShowStreaks: (Boolean) -> Unit = {},
    isVaultConfigured: Boolean = false,
    hasPendingHiddenEntries: Boolean = false,
    onOpenVault: () -> Unit = {},
    onOpenExport: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onOpenLicenses: () -> Unit = {},
    backupHealth: BackupHealthSnapshot = BackupHealthSnapshot(),
    onOpenBackupHealth: () -> Unit = {},
    onOpenAutoBackup: () -> Unit = {},
    onOpenPrivacyProof: () -> Unit = {},
    onTogglePatternsEnabled: (Boolean) -> Unit = {},
    onToggleWeeklyReviewEnabled: (Boolean) -> Unit = {},
    onOpenWeeklyReview: () -> Unit = {},
    onSelectAppLanguage: (com.ayomidade.journal.android.i18n.AppLanguage) -> Unit = {},
    effectiveLiteMode: Boolean = false,
    isLowRamDevice: Boolean = false,
    onToggleLiteMode: (Boolean) -> Unit = {},
    hasCustomProfilePicture: Boolean = false,
    onUseDefaultProfilePicture: () -> Unit = {},
    onChooseProfilePicture: () -> Unit = {},
    onRemoveProfilePicture: () -> Unit = {},
    onAddPictureShortcut: () -> Unit = {},
    onTakeTour: () -> Unit = {},
) {
    val dynamicSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val biometricEnabledControl = biometricAvailability == BiometricAvailability.AVAILABLE
    val biometricSubtitle = when (biometricAvailability) {
        BiometricAvailability.AVAILABLE -> stringResource(R.string.settings_biometric_subtitle)
        BiometricAvailability.NONE_ENROLLED -> stringResource(R.string.settings_biometric_none_enrolled)
        BiometricAvailability.UNAVAILABLE -> stringResource(R.string.settings_biometric_unavailable)
    }
    var showLanguageDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .statusBarsPadding()
                .testTag("settings_list"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 18.dp,
                bottom = if (isWideLayout) 36.dp else 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item(key = "settings_header") {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }

            item(key = "settings_privacy") {
                SettingsSection(title = stringResource(R.string.settings_section_privacy)) {
                    SettingsSwitchRow(
                        icon = Icons.Outlined.Fingerprint,
                        title = stringResource(R.string.settings_biometric_title),
                        subtitle = biometricSubtitle,
                        checked = settings.biometricEnabled && biometricEnabledControl,
                        enabled = biometricEnabledControl,
                        onCheckedChange = onToggleBiometric,
                        testTag = "settings_biometric_switch",
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Outlined.Password,
                        title = stringResource(R.string.settings_change_pin_title),
                        subtitle = stringResource(R.string.settings_change_pin_subtitle),
                        onClick = onChangePin,
                        testTag = "settings_change_pin_row",
                    )
                    SettingsDivider()
                    val vaultSubtitle = when {
                        isVaultConfigured -> stringResource(R.string.settings_vault_subtitle_set)
                        hasPendingHiddenEntries -> stringResource(R.string.settings_vault_subtitle_pending)
                        else -> stringResource(R.string.settings_vault_subtitle_not_set)
                    }
                    SettingsActionRow(
                        icon = Icons.Outlined.Shield,
                        title = stringResource(R.string.settings_vault_title),
                        subtitle = vaultSubtitle,
                        onClick = onOpenVault,
                        testTag = "settings_vault_row",
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Outlined.Screenshot,
                        title = stringResource(R.string.settings_screenshots_title),
                        subtitle = stringResource(
                            if (settings.allowScreenshots) {
                                R.string.settings_screenshots_subtitle_on
                            } else {
                                R.string.settings_screenshots_subtitle_off
                            },
                        ),
                        checked = settings.allowScreenshots,
                        enabled = true,
                        onCheckedChange = onToggleAllowScreenshots,
                        testTag = "settings_screenshots_switch",
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Outlined.VerifiedUser,
                        title = stringResource(R.string.settings_privacy_proof_title),
                        subtitle = stringResource(R.string.settings_privacy_proof_subtitle),
                        onClick = onOpenPrivacyProof,
                        testTag = "settings_privacy_proof_row",
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Outlined.Lock,
                        title = stringResource(R.string.settings_lock_now_title),
                        subtitle = stringResource(R.string.settings_lock_now_subtitle),
                        onClick = onLockNow,
                        testTag = "settings_lock_now_row",
                    )
                }
            }

            item(key = "settings_appearance") {
                SettingsSection(title = stringResource(R.string.settings_section_appearance)) {
                    ThemePickerRow(
                        selected = settings.themeMode,
                        onSelect = onSelectThemeMode,
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Outlined.Palette,
                        title = stringResource(R.string.settings_dynamic_color_title),
                        subtitle = stringResource(
                            if (dynamicSupported) {
                                R.string.settings_dynamic_color_subtitle
                            } else {
                                R.string.settings_dynamic_color_unavailable
                            },
                        ),
                        checked = settings.dynamicColor && dynamicSupported,
                        enabled = dynamicSupported,
                        onCheckedChange = onToggleDynamicColor,
                        testTag = "settings_dynamic_color_switch",
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Outlined.Language,
                        title = stringResource(R.string.settings_language_title),
                        subtitle = languageDisplayLabel(settings.appLanguage),
                        onClick = { showLanguageDialog = true },
                        testTag = "settings_language_row",
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Outlined.Speed,
                        title = stringResource(R.string.settings_lite_mode_title),
                        subtitle = stringResource(
                            when {
                                settings.liteModeOverride == null && isLowRamDevice ->
                                    R.string.settings_lite_mode_subtitle_auto_on
                                else -> R.string.settings_lite_mode_subtitle
                            },
                        ),
                        checked = effectiveLiteMode,
                        enabled = true,
                        onCheckedChange = onToggleLiteMode,
                        testTag = "settings_lite_mode_switch",
                    )
                    SettingsDivider()
                    YourPictureSettingsRow(
                        hasCustomPicture = hasCustomProfilePicture,
                        onUseDefault = onUseDefaultProfilePicture,
                        onChoosePhoto = onChooseProfilePicture,
                        onRemovePhoto = onRemoveProfilePicture,
                        onAddShortcut = onAddPictureShortcut,
                    )
                }
            }

            item(key = "settings_journal") {
                val context = LocalContext.current
                val is24Hour = DateFormat.is24HourFormat(context)
                val remindersSubtitle = when {
                    settings.writingReminderEnabled && settings.backupReminderEnabled -> stringResource(
                        R.string.settings_reminders_subtitle_time_and_backup,
                        formatReminderTime(settings.writingReminderHour, settings.writingReminderMinute, is24Hour),
                    )
                    settings.writingReminderEnabled -> stringResource(
                        R.string.settings_reminders_subtitle_time,
                        formatReminderTime(settings.writingReminderHour, settings.writingReminderMinute, is24Hour),
                    )
                    settings.backupReminderEnabled -> stringResource(R.string.settings_reminders_subtitle_backup_only)
                    else -> stringResource(R.string.settings_reminders_subtitle_off)
                }
                SettingsSection(title = stringResource(R.string.settings_section_journal)) {
                    SettingsActionRow(
                        icon = Icons.Outlined.Insights,
                        title = stringResource(R.string.settings_insights_title),
                        subtitle = stringResource(R.string.settings_insights_subtitle),
                        onClick = onOpenInsights,
                        testTag = "settings_insights_row",
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Outlined.Notifications,
                        title = stringResource(R.string.settings_reminders_title),
                        subtitle = remindersSubtitle,
                        onClick = onOpenReminders,
                        testTag = "settings_reminders_row",
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Outlined.Description,
                        title = stringResource(R.string.settings_templates_title),
                        subtitle = stringResource(R.string.settings_templates_subtitle),
                        onClick = onOpenTemplates,
                        testTag = "settings_templates_row",
                    )
                    SettingsDivider()
                    WeekStartPickerRow(
                        selected = settings.weekStart,
                        onSelect = onSelectWeekStart,
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Outlined.Tag,
                        title = stringResource(R.string.settings_tags_title),
                        subtitle = stringResource(R.string.settings_tags_subtitle),
                        onClick = onOpenTags,
                        testTag = "settings_tags_row",
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Outlined.AutoAwesome,
                        title = stringResource(R.string.settings_show_prompt_title),
                        subtitle = stringResource(R.string.settings_show_prompt_subtitle),
                        checked = settings.showPromptOfTheDay,
                        enabled = true,
                        onCheckedChange = onToggleShowPromptOfTheDay,
                        testTag = "settings_show_prompt_switch",
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Outlined.History,
                        title = stringResource(R.string.settings_show_on_this_day_title),
                        subtitle = stringResource(R.string.settings_show_on_this_day_subtitle),
                        checked = settings.showOnThisDay,
                        enabled = true,
                        onCheckedChange = onToggleShowOnThisDay,
                        testTag = "settings_show_on_this_day_switch",
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Outlined.LocalFireDepartment,
                        title = stringResource(R.string.settings_show_streaks_title),
                        subtitle = stringResource(R.string.settings_show_streaks_subtitle),
                        checked = settings.showStreaks,
                        enabled = true,
                        onCheckedChange = onToggleShowStreaks,
                        testTag = "settings_show_streaks_switch",
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Outlined.Insights,
                        title = stringResource(R.string.settings_patterns_title),
                        subtitle = stringResource(R.string.settings_patterns_subtitle),
                        checked = settings.patternsEnabled,
                        enabled = true,
                        onCheckedChange = onTogglePatternsEnabled,
                        testTag = "settings_patterns_switch",
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Outlined.History,
                        title = stringResource(R.string.settings_weekly_review_title),
                        subtitle = stringResource(R.string.settings_weekly_review_subtitle),
                        checked = settings.weeklyReviewEnabled,
                        enabled = true,
                        onCheckedChange = onToggleWeeklyReviewEnabled,
                        testTag = "settings_weekly_review_switch",
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Outlined.CalendarMonth,
                        title = stringResource(R.string.settings_open_weekly_review_title),
                        subtitle = stringResource(R.string.settings_open_weekly_review_subtitle),
                        onClick = onOpenWeeklyReview,
                        testTag = "settings_open_weekly_review_row",
                    )
                }
            }

            item(key = "settings_backup") {
                SettingsBackupSection(
                    settings = settings,
                    currentEntryCount = currentEntryCount,
                    hasSafetySnapshot = hasSafetySnapshot,
                    onBackupNow = onBackupNow,
                    onRestoreFromBackup = onRestoreFromBackup,
                    onUndoRestore = onUndoRestore,
                    onDeleteSafetySnapshot = onDeleteSafetySnapshot,
                    onOpenExport = onOpenExport,
                    backupHealth = backupHealth,
                    onOpenBackupHealth = onOpenBackupHealth,
                    onOpenAutoBackup = onOpenAutoBackup,
                )
            }

            item(key = "settings_storage") {
                SettingsStorageSection(
                    attachmentCount = attachmentCount,
                    usedBytes = usedMediaBytes,
                    freeBytes = freeSpaceBytes,
                    audioCount = audioCount,
                    audioBytes = audioBytes,
                )
            }

            item(key = "settings_help") {
                SettingsSection(title = stringResource(R.string.settings_section_help)) {
                    SettingsActionRow(
                        icon = Icons.Outlined.Explore,
                        title = stringResource(R.string.settings_take_tour_title),
                        subtitle = stringResource(R.string.settings_take_tour_subtitle),
                        onClick = onTakeTour,
                        testTag = "settings_take_tour_row",
                    )
                }
            }

            item(key = "settings_about") {
                SettingsSection(title = stringResource(R.string.settings_section_about)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        VeloraEmblem(
                            size = 54.dp,
                            framed = false,
                            decorative = true,
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            VeloraWordmark(
                                fontSize = 17.sp,
                                letterSpacing = 3.4.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = stringResource(R.string.brand_tagline),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.brand_privacy_line),
                                style = MaterialTheme.typography.labelSmall,
                                color = LocalBrandAccents.current.accentText,
                            )
                        }
                    }
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Outlined.Info,
                        title = stringResource(R.string.settings_about_row_title),
                        subtitle = stringResource(
                            R.string.settings_about_row_subtitle,
                            BuildConfig.VERSION_NAME,
                        ),
                        onClick = onOpenAbout,
                        testTag = "settings_about_row",
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Outlined.Gavel,
                        title = stringResource(R.string.settings_licenses_row_title),
                        subtitle = stringResource(R.string.settings_licenses_row_subtitle),
                        onClick = onOpenLicenses,
                        testTag = "settings_licenses_row",
                    )
                }
            }
        }
    }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            selected = settings.appLanguage,
            onDismiss = { showLanguageDialog = false },
            onSelect = { language ->
                showLanguageDialog = false
                onSelectAppLanguage(language)
            },
        )
    }
}

@Composable
private fun languageBaseLabel(language: AppLanguage): String = when (language) {
    AppLanguage.SYSTEM -> stringResource(R.string.language_follow_phone)
    AppLanguage.EN -> stringResource(R.string.language_english)
    AppLanguage.PCM -> stringResource(R.string.language_pidgin)
    AppLanguage.YO -> stringResource(R.string.language_yoruba)
    AppLanguage.IG -> stringResource(R.string.language_igbo)
    AppLanguage.HA -> stringResource(R.string.language_hausa)
}

@Composable
private fun languageDisplayLabel(language: AppLanguage): String {
    val base = languageBaseLabel(language)
    return if (language.isBeta) {
        stringResource(R.string.language_with_beta, base)
    } else {
        base
    }
}

@Composable
private fun LanguagePickerDialog(
    selected: AppLanguage,
    onDismiss: () -> Unit,
    onSelect: (AppLanguage) -> Unit,
) {
    val languages = AppLanguage.entries
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = secureDialogProperties(),
        title = { Text(stringResource(R.string.settings_language_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                languages.forEach { lang ->
                    val label = languageBaseLabel(lang)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable(role = Role.RadioButton) { onSelect(lang) }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                            .testTag("language_option_${lang.storageValue}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = lang == selected,
                            onClick = null,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (lang.isBeta) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Text(
                                    text = stringResource(R.string.language_beta_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
internal fun SettingsSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = LocalBrandAccents.current.accentText,
            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = LocalBrandAccents.current.pageSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
internal fun SettingsDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(start = 52.dp),
    )
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .alpha(if (enabled) 1f else 0.55f)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
        )
    }
}

@Composable
internal fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThemePickerRow(
    selected: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
) {
    val options = listOf(
        ThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
        ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
        ThemeMode.DARK to stringResource(R.string.settings_theme_dark),
    )
    val highFontScale = LocalDensity.current.fontScale >= 1.45f

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        val useWrappedChips = highFontScale || maxWidth < 312.dp
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.DarkMode,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = stringResource(R.string.settings_theme_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            if (useWrappedChips) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for ((mode, label) in options) {
                        FilterChip(
                            selected = mode == selected,
                            onClick = { onSelect(mode) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("settings_theme_${mode.storageValue}"),
                        )
                    }
                }
            } else {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    options.forEachIndexed { index, (mode, label) ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                            onClick = { onSelect(mode) },
                            selected = mode == selected,
                            modifier = Modifier.testTag("settings_theme_${mode.storageValue}"),
                        ) {
                            Text(label, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeekStartPickerRow(
    selected: WeekStart,
    onSelect: (WeekStart) -> Unit,
) {
    val options = listOf(
        WeekStart.MONDAY to stringResource(R.string.settings_week_start_monday),
        WeekStart.SUNDAY to stringResource(R.string.settings_week_start_sunday),
    )
    val highFontScale = LocalDensity.current.fontScale >= 1.45f

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        val useWrappedChips = highFontScale || maxWidth < 292.dp
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = stringResource(R.string.settings_week_start_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            if (useWrappedChips) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for ((weekStart, label) in options) {
                        FilterChip(
                            selected = weekStart == selected,
                            onClick = { onSelect(weekStart) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("settings_week_start_${weekStart.storageValue}"),
                        )
                    }
                }
            } else {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    options.forEachIndexed { index, (weekStart, label) ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                            onClick = { onSelect(weekStart) },
                            selected = weekStart == selected,
                            modifier = Modifier.testTag("settings_week_start_${weekStart.storageValue}"),
                        ) {
                            Text(label, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun YourPictureSettingsRow(
    hasCustomPicture: Boolean,
    onUseDefault: () -> Unit,
    onChoosePhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
    onAddShortcut: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("settings_your_picture_section"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val avatarCd = stringResource(R.string.settings_your_picture_avatar_cd)
            VeloraEmblem(
                modifier = Modifier.semantics { contentDescription = avatarCd },
                size = 52.dp,
                framed = false,
                decorative = true,
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_your_picture_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(
                        if (hasCustomPicture) {
                            R.string.settings_your_picture_subtitle_custom
                        } else {
                            R.string.settings_your_picture_subtitle_default
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = !hasCustomPicture,
                onClick = onUseDefault,
                label = { Text(stringResource(R.string.settings_your_picture_default_option)) },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("settings_picture_default_chip"),
            )
            FilterChip(
                selected = hasCustomPicture,
                onClick = onChoosePhoto,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.PhotoCamera,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                label = { Text(stringResource(R.string.settings_your_picture_choose_option)) },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("settings_picture_choose_chip"),
            )
            if (hasCustomPicture) {
                FilterChip(
                    selected = false,
                    onClick = onRemovePhoto,
                    label = { Text(stringResource(R.string.settings_your_picture_remove_option)) },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("settings_picture_remove_chip"),
                )
            }
        }

        Text(
            text = stringResource(R.string.profile_picture_privacy_line),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedButton(
            onClick = onAddShortcut,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("settings_picture_shortcut_button"),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.AddToHomeScreen,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.settings_your_picture_shortcut_button))
        }

        Text(
            text = stringResource(R.string.settings_your_picture_shortcut_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

