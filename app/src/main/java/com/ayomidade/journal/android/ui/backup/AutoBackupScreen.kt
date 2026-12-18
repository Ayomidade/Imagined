package com.ayomidade.journal.android.ui.backup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.backup.AutoBackupFrequency
import com.ayomidade.journal.android.backup.MIN_PASSPHRASE_LENGTH
import com.ayomidade.journal.android.backup.PassphraseStrength
import com.ayomidade.journal.android.backup.evaluatePassphraseStrength
import com.ayomidade.journal.android.model.UserSettings
import com.ayomidade.journal.android.ui.security.secureDialogProperties
import com.ayomidade.journal.android.ui.settings.SettingsActionRow
import com.ayomidade.journal.android.ui.settings.SettingsDivider
import com.ayomidade.journal.android.ui.settings.SettingsSection
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoBackupScreen(
    settings: UserSettings,
    hasDestinations: Boolean,
    hasRememberedPassphrase: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectFrequency: (AutoBackupFrequency) -> Unit,
    onChangeEntryInterval: (Int) -> Unit,
    onToggleRequiresCharging: (Boolean) -> Unit,
    onSaveRememberedPassphrase: (CharArray) -> Unit,
    onClearRememberedPassphrase: () -> Unit,
    onOpenBackupHealth: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showSavePassphraseDialog by remember { mutableStateOf(false) }
    var showForgetPassphraseDialog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.auto_backup_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("auto_backup_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .testTag("auto_backup_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                item(key = "auto_backup_toggle") {
                    SettingsSection(title = stringResource(R.string.auto_backup_schedule_heading)) {
                        AutoBackupSwitchRow(
                            icon = Icons.Outlined.Autorenew,
                            title = stringResource(R.string.auto_backup_enable_title),
                            subtitle = stringResource(R.string.auto_backup_enable_subtitle),
                            checked = settings.autoBackupEnabled,
                            enabled = true,
                            onCheckedChange = onToggleEnabled,
                            testTag = "auto_backup_enable_switch",
                        )
                        SettingsDivider()
                        FrequencyRadioRow(
                            label = stringResource(R.string.auto_backup_freq_daily),
                            selected = settings.autoBackupFrequency == AutoBackupFrequency.DAILY,
                            enabled = settings.autoBackupEnabled,
                            onClick = { onSelectFrequency(AutoBackupFrequency.DAILY) },
                            testTag = "auto_backup_freq_daily",
                        )
                        FrequencyRadioRow(
                            label = stringResource(R.string.auto_backup_freq_weekly),
                            selected = settings.autoBackupFrequency == AutoBackupFrequency.WEEKLY,
                            enabled = settings.autoBackupEnabled,
                            onClick = { onSelectFrequency(AutoBackupFrequency.WEEKLY) },
                            testTag = "auto_backup_freq_weekly",
                        )
                        FrequencyRadioRow(
                            label = stringResource(R.string.auto_backup_freq_entries),
                            selected = settings.autoBackupFrequency == AutoBackupFrequency.AFTER_ENTRIES,
                            enabled = settings.autoBackupEnabled,
                            onClick = { onSelectFrequency(AutoBackupFrequency.AFTER_ENTRIES) },
                            testTag = "auto_backup_freq_entries",
                        )
                        if (settings.autoBackupFrequency == AutoBackupFrequency.AFTER_ENTRIES) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (settings.autoBackupEnabled) 1f else 0.5f)
                                    .padding(start = 56.dp, end = 12.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.auto_backup_entries_count_label,
                                        settings.autoBackupEntryInterval,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { onChangeEntryInterval(settings.autoBackupEntryInterval - 1) },
                                    enabled = settings.autoBackupEnabled &&
                                        settings.autoBackupEntryInterval > AutoBackupFrequency.MIN_ENTRY_INTERVAL,
                                    modifier = Modifier.testTag("auto_backup_entries_minus"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Remove,
                                        contentDescription = stringResource(R.string.auto_backup_entries_decrease_cd),
                                    )
                                }
                                IconButton(
                                    onClick = { onChangeEntryInterval(settings.autoBackupEntryInterval + 1) },
                                    enabled = settings.autoBackupEnabled &&
                                        settings.autoBackupEntryInterval < AutoBackupFrequency.MAX_ENTRY_INTERVAL,
                                    modifier = Modifier.testTag("auto_backup_entries_plus"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = stringResource(R.string.auto_backup_entries_increase_cd),
                                    )
                                }
                            }
                        }
                        SettingsDivider()
                        AutoBackupSwitchRow(
                            icon = Icons.Outlined.BatteryChargingFull,
                            title = stringResource(R.string.auto_backup_charging_title),
                            subtitle = stringResource(R.string.auto_backup_charging_subtitle),
                            checked = settings.autoBackupRequiresCharging,
                            enabled = settings.autoBackupEnabled,
                            onCheckedChange = onToggleRequiresCharging,
                            testTag = "auto_backup_charging_switch",
                        )
                    }
                }

                item(key = "auto_backup_passphrase") {
                    SettingsSection(title = stringResource(R.string.auto_backup_passphrase_heading)) {
                        AutoBackupSwitchRow(
                            icon = Icons.Outlined.Key,
                            title = stringResource(R.string.auto_backup_remember_title),
                            subtitle = stringResource(R.string.auto_backup_remember_subtitle),
                            checked = hasRememberedPassphrase,
                            enabled = true,
                            onCheckedChange = { enable ->
                                if (enable) {
                                    showSavePassphraseDialog = true
                                } else {
                                    showForgetPassphraseDialog = true
                                }
                            },
                            testTag = "auto_backup_remember_switch",
                        )
                        SettingsDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (hasRememberedPassphrase) Icons.Outlined.VerifiedUser else Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = if (hasRememberedPassphrase) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(
                                    if (hasRememberedPassphrase) {
                                        R.string.auto_backup_remember_saved_badge
                                    } else {
                                        R.string.auto_backup_remember_off_note
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                if (!hasDestinations) {
                    item(key = "auto_backup_no_dest") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = LocalBrandAccents.current.pageSurface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.auto_backup_no_dest_notice),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
                                )
                                SettingsActionRow(
                                    icon = Icons.Outlined.Shield,
                                    title = stringResource(R.string.settings_backup_health_title),
                                    subtitle = stringResource(R.string.backup_reminder_open_health),
                                    onClick = onOpenBackupHealth,
                                    testTag = "auto_backup_open_health_row",
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSavePassphraseDialog) {
        SaveRememberedPassphraseDialog(
            onSave = { passphrase ->
                showSavePassphraseDialog = false
                onSaveRememberedPassphrase(passphrase.toCharArray())
                scope.launch {
                    snackbarHostState.showSnackbar(
                        context.getString(R.string.auto_backup_remember_saved_snackbar),
                        duration = SnackbarDuration.Short,
                    )
                }
            },
            onDismiss = { showSavePassphraseDialog = false },
        )
    }

    if (showForgetPassphraseDialog) {
        AlertDialog(
            onDismissRequest = { showForgetPassphraseDialog = false },
            properties = secureDialogProperties(),
            title = { Text(stringResource(R.string.auto_backup_forget_title)) },
            text = {
                Text(
                    text = stringResource(R.string.auto_backup_forget_message),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showForgetPassphraseDialog = false
                        onClearRememberedPassphrase()
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                context.getString(R.string.auto_backup_forget_snackbar),
                                duration = SnackbarDuration.Short,
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("auto_backup_forget_confirm"),
                ) {
                    Text(stringResource(R.string.auto_backup_forget_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showForgetPassphraseDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun SaveRememberedPassphraseDialog(
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var passphrase by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    val strength = remember(passphrase) { evaluatePassphraseStrength(passphrase) }
    val matches = passphrase == confirm
    val showMismatch = confirm.isNotEmpty() && !matches
    val canSave = passphrase.length >= MIN_PASSPHRASE_LENGTH && matches

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = secureDialogProperties(),
        title = { Text(stringResource(R.string.auto_backup_remember_dialog_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.auto_backup_remember_dialog_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PassphraseField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = stringResource(R.string.backup_passphrase_label),
                    visible = visible,
                    onToggleVisible = { visible = !visible },
                    isError = passphrase.isNotEmpty() && passphrase.length < MIN_PASSPHRASE_LENGTH,
                    testTag = "auto_backup_remember_input",
                )
                if (strength != PassphraseStrength.EMPTY) {
                    StrengthIndicator(strength = strength)
                }
                PassphraseField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = stringResource(R.string.backup_passphrase_confirm_label),
                    visible = visible,
                    onToggleVisible = { visible = !visible },
                    isError = showMismatch,
                    testTag = "auto_backup_remember_confirm",
                )
                if (showMismatch) {
                    Text(
                        text = stringResource(R.string.backup_passphrase_mismatch),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(passphrase) },
                enabled = canSave,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("auto_backup_remember_save_button"),
            ) {
                Text(stringResource(R.string.auto_backup_remember_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun AutoBackupSwitchRow(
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
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun FrequencyRadioRow(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .alpha(if (enabled) 1f else 0.55f)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
