package com.ayomidade.journal.android.ui.reminders

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.insights.InsightsCalculator
import com.ayomidade.journal.android.model.UserSettings
import com.ayomidade.journal.android.reminders.ReminderNotifications
import com.ayomidade.journal.android.reminders.ReminderScheduleCalculator
import com.ayomidade.journal.android.ui.security.secureDialogProperties
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private enum class PendingReminderToggle {
    WRITING,
    BACKUP,
    WEEKLY_REVIEW,
    YEAR_RECAP,
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReminderSettingsScreen(
    settings: UserSettings,
    onBack: () -> Unit,
    onSetWritingReminderEnabled: (Boolean) -> Unit,
    onSetWritingReminderTime: (Int, Int) -> Unit,
    onSetWritingReminderDays: (Set<Int>) -> Unit,
    onSetBackupReminderEnabled: (Boolean) -> Unit,
    onOpeningExternalSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onSetLetterNotificationTime: (Int, Int) -> Unit = { _, _ -> },
    onSetWeeklyReviewNotificationEnabled: (Boolean) -> Unit = {},
    onSetWeeklyReviewNotificationTime: (Int, Int) -> Unit = { _, _ -> },
    onSetYearRecapNotificationEnabled: (Boolean) -> Unit = {},
    onSetYearRecapNotificationTime: (Int, Int) -> Unit = { _, _ -> },
    onSetShowNotificationPortrait: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPermission by remember { mutableStateOf(ReminderNotifications.hasNotificationPermission(context)) }
    var showRationaleDialog by rememberSaveable { mutableStateOf(false) }
    var pendingToggle by rememberSaveable { mutableStateOf<PendingReminderToggle?>(null) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }
    var showLetterTimePicker by rememberSaveable { mutableStateOf(false) }
    var showWeeklyReviewTimePicker by rememberSaveable { mutableStateOf(false) }
    var showYearRecapTimePicker by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermission = ReminderNotifications.hasNotificationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        hasPermission = ReminderNotifications.hasNotificationPermission(context)
        val target = pendingToggle
        pendingToggle = null
        // Still save the user's chosen schedule; if denied, the banner guides them to settings.
        when (target) {
            PendingReminderToggle.WRITING -> onSetWritingReminderEnabled(true)
            PendingReminderToggle.BACKUP -> onSetBackupReminderEnabled(true)
            PendingReminderToggle.WEEKLY_REVIEW -> onSetWeeklyReviewNotificationEnabled(true)
            PendingReminderToggle.YEAR_RECAP -> onSetYearRecapNotificationEnabled(true)
            null -> Unit
        }
    }

    fun requestEnable(target: PendingReminderToggle) {
        hasPermission = ReminderNotifications.hasNotificationPermission(context)
        if (hasPermission || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            when (target) {
                PendingReminderToggle.WRITING -> onSetWritingReminderEnabled(true)
                PendingReminderToggle.BACKUP -> onSetBackupReminderEnabled(true)
                PendingReminderToggle.WEEKLY_REVIEW -> onSetWeeklyReviewNotificationEnabled(true)
                PendingReminderToggle.YEAR_RECAP -> onSetYearRecapNotificationEnabled(true)
            }
        } else {
            pendingToggle = target
            showRationaleDialog = true
        }
    }

    val is24Hour = DateFormat.is24HourFormat(context)
    val formattedTime = remember(settings.writingReminderHour, settings.writingReminderMinute, is24Hour) {
        formatReminderTime(settings.writingReminderHour, settings.writingReminderMinute, is24Hour)
    }
    val formattedLetterTime = remember(settings.letterNotificationHour, settings.letterNotificationMinute, is24Hour) {
        formatReminderTime(settings.letterNotificationHour, settings.letterNotificationMinute, is24Hour)
    }
    val formattedWeeklyReviewTime = remember(
        settings.weeklyReviewNotificationHour,
        settings.weeklyReviewNotificationMinute,
        is24Hour,
    ) {
        formatReminderTime(
            settings.weeklyReviewNotificationHour,
            settings.weeklyReviewNotificationMinute,
            is24Hour,
        )
    }
    val formattedYearRecapTime = remember(
        settings.yearRecapNotificationHour,
        settings.yearRecapNotificationMinute,
        is24Hour,
    ) {
        formatReminderTime(
            settings.yearRecapNotificationHour,
            settings.yearRecapNotificationMinute,
            is24Hour,
        )
    }
    val nextFire = remember(
        settings.writingReminderEnabled,
        settings.writingReminderHour,
        settings.writingReminderMinute,
        settings.writingReminderDays,
    ) {
        if (!settings.writingReminderEnabled) {
            null
        } else {
            ReminderScheduleCalculator.nextWritingReminder(
                now = ZonedDateTime.now(),
                hour = settings.writingReminderHour,
                minute = settings.writingReminderMinute,
                daysOfWeek = settings.writingReminderDays,
            )
        }
    }
    val nextLabel = when {
        !settings.writingReminderEnabled -> stringResource(R.string.reminders_next_off)
        settings.writingReminderDays.isEmpty() -> stringResource(R.string.reminders_next_no_days)
        nextFire != null -> stringResource(
            R.string.reminders_next_label,
            formatNextFire(nextFire, is24Hour),
        )
        else -> stringResource(R.string.reminders_next_off)
    }
    val anyReminderEnabled = settings.writingReminderEnabled ||
        settings.backupReminderEnabled ||
        settings.weeklyReviewNotificationEnabled ||
        settings.yearRecapNotificationEnabled

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.reminders_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("reminders_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (anyReminderEnabled && !hasPermission) {
                item(key = "permission_banner") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 640.dp)
                            .testTag("reminders_permission_banner"),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.reminders_permission_banner_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                            Text(
                                text = stringResource(R.string.reminders_permission_banner_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            TextButton(
                                onClick = {
                                    onOpeningExternalSettings()
                                    openNotificationSettings(context)
                                },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("reminders_banner_open_settings"),
                            ) {
                                Text(stringResource(R.string.reminders_open_settings))
                            }
                        }
                    }
                }
            }

            item(key = "writing_section") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.reminders_writing_section),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 64.dp)
                                    .clickable {
                                        if (settings.writingReminderEnabled) {
                                            onSetWritingReminderEnabled(false)
                                        } else {
                                            requestEnable(PendingReminderToggle.WRITING)
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .testTag("reminders_writing_toggle_row"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.reminders_writing_toggle_title),
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = stringResource(R.string.reminders_writing_toggle_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = settings.writingReminderEnabled,
                                    onCheckedChange = { checked ->
                                        if (checked) {
                                            requestEnable(PendingReminderToggle.WRITING)
                                        } else {
                                            onSetWritingReminderEnabled(false)
                                        }
                                    },
                                    modifier = Modifier.testTag("reminders_writing_switch"),
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                            val timeCd = stringResource(R.string.reminders_time_cd, formattedTime)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .clickable { showTimePicker = true }
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .semantics(mergeDescendants = true) { contentDescription = timeCd }
                                    .testTag("reminders_time_row"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = stringResource(R.string.reminders_time_label),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = formattedTime,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.reminders_days_label),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                val locale = Locale.getDefault()
                                val orderedDays = remember(settings.weekStart) {
                                    InsightsCalculator.orderedWeekdays(settings.weekStart)
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    for (iso in orderedDays) {
                                        val selected = iso in settings.writingReminderDays
                                        val dow = DayOfWeek.of(iso)
                                        val shortName = dow.getDisplayName(TextStyle.SHORT, locale)
                                        val fullName = dow.getDisplayName(TextStyle.FULL, locale)
                                        FilterChip(
                                            selected = selected,
                                            onClick = {
                                                val updated = settings.writingReminderDays.toMutableSet()
                                                if (selected) updated.remove(iso) else updated.add(iso)
                                                onSetWritingReminderDays(updated)
                                            },
                                            label = { Text(shortName) },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                                .semantics { contentDescription = fullName }
                                                .testTag("reminders_day_$iso"),
                                        )
                                    }
                                }
                                Text(
                                    text = nextLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("reminders_next_readout"),
                                )
                            }
                        }
                    }
                }
            }

            item(key = "backup_section") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.reminders_backup_section),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 64.dp)
                                .clickable {
                                    if (settings.backupReminderEnabled) {
                                        onSetBackupReminderEnabled(false)
                                    } else {
                                        requestEnable(PendingReminderToggle.BACKUP)
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag("reminders_backup_toggle_row"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.reminders_backup_toggle_title),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.reminders_backup_toggle_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = settings.backupReminderEnabled,
                                onCheckedChange = { checked ->
                                    if (checked) {
                                        requestEnable(PendingReminderToggle.BACKUP)
                                    } else {
                                        onSetBackupReminderEnabled(false)
                                    }
                                },
                                modifier = Modifier.testTag("reminders_backup_switch"),
                            )
                        }
                    }
                }
            }

            item(key = "letters_section") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.reminders_letters_section),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        val letterTimeCd = stringResource(R.string.reminders_letter_time_cd, formattedLetterTime)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 64.dp)
                                .clickable { showLetterTimePicker = true }
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .semantics(mergeDescendants = true) { contentDescription = letterTimeCd }
                                .testTag("reminders_letter_time_row"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.reminders_letter_time_label),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.reminders_letter_time_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = formattedLetterTime,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            item(key = "weekly_review_section") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.reminders_weekly_review_section),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 64.dp)
                                    .clickable {
                                        if (settings.weeklyReviewNotificationEnabled) {
                                            onSetWeeklyReviewNotificationEnabled(false)
                                        } else {
                                            requestEnable(PendingReminderToggle.WEEKLY_REVIEW)
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .testTag("reminders_weekly_review_toggle_row"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.reminders_weekly_review_toggle_title),
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = stringResource(R.string.reminders_weekly_review_toggle_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = settings.weeklyReviewNotificationEnabled,
                                    onCheckedChange = { checked ->
                                        if (checked) {
                                            requestEnable(PendingReminderToggle.WEEKLY_REVIEW)
                                        } else {
                                            onSetWeeklyReviewNotificationEnabled(false)
                                        }
                                    },
                                    modifier = Modifier.testTag("reminders_weekly_review_switch"),
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            val weeklyTimeCd = stringResource(R.string.reminders_time_cd, formattedWeeklyReviewTime)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .clickable { showWeeklyReviewTimePicker = true }
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .semantics(mergeDescendants = true) { contentDescription = weeklyTimeCd }
                                    .testTag("reminders_weekly_review_time_row"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = stringResource(R.string.reminders_weekly_review_time_label),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = formattedWeeklyReviewTime,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "year_recap_section") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.reminders_year_recap_section),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 64.dp)
                                    .clickable {
                                        if (settings.yearRecapNotificationEnabled) {
                                            onSetYearRecapNotificationEnabled(false)
                                        } else {
                                            requestEnable(PendingReminderToggle.YEAR_RECAP)
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .testTag("reminders_year_recap_toggle_row"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.reminders_year_recap_toggle_title),
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = stringResource(R.string.reminders_year_recap_toggle_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = settings.yearRecapNotificationEnabled,
                                    onCheckedChange = { checked ->
                                        if (checked) {
                                            requestEnable(PendingReminderToggle.YEAR_RECAP)
                                        } else {
                                            onSetYearRecapNotificationEnabled(false)
                                        }
                                    },
                                    modifier = Modifier.testTag("reminders_year_recap_switch"),
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            val yearTimeCd = stringResource(R.string.reminders_time_cd, formattedYearRecapTime)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .clickable { showYearRecapTimePicker = true }
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .semantics(mergeDescendants = true) { contentDescription = yearTimeCd }
                                    .testTag("reminders_year_recap_time_row"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = stringResource(R.string.reminders_year_recap_time_label),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = formattedYearRecapTime,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "notification_portrait_section") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.reminders_portrait_section),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 64.dp)
                                .toggleable(
                                    value = settings.showNotificationPortrait,
                                    role = Role.Switch,
                                    onValueChange = onSetShowNotificationPortrait,
                                )
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag("reminders_portrait_toggle_row"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.reminders_portrait_toggle_title),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.reminders_portrait_toggle_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = settings.showNotificationPortrait,
                                onCheckedChange = null,
                                modifier = Modifier.testTag("reminders_portrait_switch"),
                            )
                        }
                    }
                }
            }

            item(key = "system_settings") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .clickable {
                                onOpeningExternalSettings()
                                openNotificationSettings(context)
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag("reminders_open_system_settings"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.reminders_channel_settings_title),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = stringResource(R.string.reminders_channel_settings_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item(key = "notes") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp)
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.reminders_inexact_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.reminders_privacy_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (showTimePicker) {
        val pickerState = rememberTimePickerState(
            initialHour = settings.writingReminderHour,
            initialMinute = settings.writingReminderMinute,
            is24Hour = is24Hour,
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            properties = secureDialogProperties(),
            title = { Text(stringResource(R.string.reminders_picker_title)) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TimePicker(state = pickerState)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSetWritingReminderTime(pickerState.hour, pickerState.minute)
                        showTimePicker = false
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("reminders_picker_confirm"),
                ) {
                    Text(stringResource(R.string.reminders_picker_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showTimePicker = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showLetterTimePicker) {
        val letterPickerState = rememberTimePickerState(
            initialHour = settings.letterNotificationHour,
            initialMinute = settings.letterNotificationMinute,
            is24Hour = is24Hour,
        )
        AlertDialog(
            onDismissRequest = { showLetterTimePicker = false },
            properties = secureDialogProperties(),
            title = { Text(stringResource(R.string.reminders_letter_picker_title)) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TimePicker(state = letterPickerState)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSetLetterNotificationTime(letterPickerState.hour, letterPickerState.minute)
                        showLetterTimePicker = false
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("reminders_letter_picker_confirm"),
                ) {
                    Text(stringResource(R.string.reminders_picker_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showLetterTimePicker = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showWeeklyReviewTimePicker) {
        val weeklyPickerState = rememberTimePickerState(
            initialHour = settings.weeklyReviewNotificationHour,
            initialMinute = settings.weeklyReviewNotificationMinute,
            is24Hour = is24Hour,
        )
        AlertDialog(
            onDismissRequest = { showWeeklyReviewTimePicker = false },
            properties = secureDialogProperties(),
            title = { Text(stringResource(R.string.reminders_weekly_review_time_label)) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TimePicker(state = weeklyPickerState)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSetWeeklyReviewNotificationTime(weeklyPickerState.hour, weeklyPickerState.minute)
                        showWeeklyReviewTimePicker = false
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("reminders_weekly_review_picker_confirm"),
                ) {
                    Text(stringResource(R.string.reminders_picker_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showWeeklyReviewTimePicker = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showYearRecapTimePicker) {
        val yearPickerState = rememberTimePickerState(
            initialHour = settings.yearRecapNotificationHour,
            initialMinute = settings.yearRecapNotificationMinute,
            is24Hour = is24Hour,
        )
        AlertDialog(
            onDismissRequest = { showYearRecapTimePicker = false },
            properties = secureDialogProperties(),
            title = { Text(stringResource(R.string.reminders_year_recap_time_label)) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TimePicker(state = yearPickerState)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSetYearRecapNotificationTime(yearPickerState.hour, yearPickerState.minute)
                        showYearRecapTimePicker = false
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("reminders_year_recap_picker_confirm"),
                ) {
                    Text(stringResource(R.string.reminders_picker_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showYearRecapTimePicker = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showRationaleDialog) {
        AlertDialog(
            onDismissRequest = {
                showRationaleDialog = false
                pendingToggle = null
            },
            properties = secureDialogProperties(),
            title = { Text(stringResource(R.string.reminders_permission_title)) },
            text = { Text(stringResource(R.string.reminders_permission_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRationaleDialog = false
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("reminders_permission_allow"),
                ) {
                    Text(stringResource(R.string.reminders_permission_allow))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showRationaleDialog = false
                        pendingToggle = null
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

fun formatReminderTime(hour: Int, minute: Int, is24Hour: Boolean, locale: Locale = Locale.getDefault()): String {
    val time = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
    val pattern = if (is24Hour) "HH:mm" else "h:mm a"
    return time.format(DateTimeFormatter.ofPattern(pattern, locale))
}

private fun formatNextFire(zdt: ZonedDateTime, is24Hour: Boolean, locale: Locale = Locale.getDefault()): String {
    val pattern = if (is24Hour) "EEE, MMM d 'at' HH:mm" else "EEE, MMM d 'at' h:mm a"
    return zdt.format(DateTimeFormatter.ofPattern(pattern, locale))
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}
