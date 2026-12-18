package com.ayomidade.journal.android.ui.export

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.export.ExportFormat
import com.ayomidade.journal.android.export.ExportStage
import com.ayomidade.journal.android.model.formatMedium
import com.ayomidade.journal.android.security.PinCheckResult
import com.ayomidade.journal.android.ui.components.VeloraGradientButton
import com.ayomidade.journal.android.ui.search.SearchDateRangePickerDialog
import com.ayomidade.journal.android.ui.security.secureDialogProperties
import com.ayomidade.journal.android.ui.settings.SettingsDivider
import com.ayomidade.journal.android.ui.settings.SettingsSection
import com.ayomidade.journal.android.ui.vault.MainPinConfirmDialog

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExportScreen(
    viewModel: ExportViewModel,
    vaultUnlocked: Boolean,
    hasHiddenEntries: Boolean,
    biometricAvailable: Boolean,
    onVerifyMainPin: suspend (CharArray) -> PinCheckResult,
    onGetMainLockoutRemainingMs: suspend () -> Long,
    onRequestBiometricExport: (onVerified: () -> Unit) -> Unit,
    onSetExternalPickerActive: (Boolean) -> Unit,
    onBackupNow: () -> Unit,
    onBack: () -> Unit,
    onExportFinished: (entryCount: Int, skippedSealedLetters: Int) -> Unit,
    onExportCancelled: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showDateRangePicker by remember { mutableStateOf(false) }
    var showReauthDialog by remember { mutableStateOf(false) }

    LaunchedEffect(vaultUnlocked) {
        viewModel.onVaultLockChanged(vaultUnlocked)
    }

    LaunchedEffect(state.completedCount) {
        val count = state.completedCount
        if (count != null) {
            val skipped = state.completedSkippedLetters
            viewModel.consumeCompleted()
            onExportFinished(count, skipped)
        }
    }

    LaunchedEffect(state.wasCancelled) {
        if (state.wasCancelled) {
            viewModel.consumeCancelled()
            onExportCancelled()
        }
    }

    val zipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.MARKDOWN.mimeType),
    ) { uri ->
        onSetExternalPickerActive(false)
        if (uri != null) {
            viewModel.startExportToUri(uri)
        } else {
            viewModel.clearReauth()
        }
    }

    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.PDF.mimeType),
    ) { uri ->
        onSetExternalPickerActive(false)
        if (uri != null) {
            viewModel.startExportToUri(uri)
        } else {
            viewModel.clearReauth()
        }
    }

    fun launchDocumentPicker() {
        val fileName = viewModel.suggestedFileName() ?: return
        onSetExternalPickerActive(true)
        try {
            when (state.format) {
                ExportFormat.MARKDOWN -> zipLauncher.launch(fileName)
                ExportFormat.PDF -> pdfLauncher.launch(fileName)
            }
        } catch (_: ActivityNotFoundException) {
            onSetExternalPickerActive(false)
            viewModel.clearReauth()
            viewModel.showError(R.string.backup_error_no_app)
        }
    }

    if (showDateRangePicker) {
        SearchDateRangePickerDialog(
            initialStart = state.startDate,
            initialEnd = state.endDate,
            onDismiss = { showDateRangePicker = false },
            onConfirm = { start, end ->
                showDateRangePicker = false
                if (start != null) {
                    viewModel.setDateRange(start, end)
                }
            },
        )
    }

    if (showReauthDialog) {
        MainPinConfirmDialog(
            title = stringResource(R.string.export_reauth_title),
            subtitle = stringResource(R.string.export_reauth_subtitle),
            onVerifyMainPin = onVerifyMainPin,
            onGetLockoutRemainingMs = onGetMainLockoutRemainingMs,
            onDismiss = {
                showReauthDialog = false
                viewModel.clearReauth()
            },
            onVerified = {
                showReauthDialog = false
                viewModel.markReauthenticated()
                launchDocumentPicker()
            },
            showBiometric = biometricAvailable,
            onRequestBiometric = if (biometricAvailable) {
                {
                    onRequestBiometricExport {
                        showReauthDialog = false
                        viewModel.markReauthenticated()
                        launchDocumentPicker()
                    }
                }
            } else {
                null
            },
        )
    }

    val activeProgress = state.progress
    if (activeProgress != null) {
        val stageText = when (activeProgress.stage) {
            ExportStage.PREPARING -> stringResource(R.string.export_stage_preparing)
            ExportStage.WRITING_ENTRIES -> stringResource(
                R.string.export_stage_writing_entries,
                activeProgress.processed,
                activeProgress.total.coerceAtLeast(1),
            )
            ExportStage.WRITING_MEDIA -> stringResource(
                R.string.export_stage_writing_media,
                activeProgress.processed,
                activeProgress.total.coerceAtLeast(1),
            )
            ExportStage.FINALIZING -> stringResource(R.string.export_stage_finalizing)
        }
        AlertDialog(
            onDismissRequest = {},
            properties = secureDialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
            ),
            title = { Text(stringResource(R.string.export_progress_title)) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stageText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    if (activeProgress.total > 0) {
                        val fraction = (activeProgress.processed.toFloat() / activeProgress.total.toFloat())
                            .coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = viewModel::cancelExport,
                    modifier = Modifier.testTag("export_cancel_button"),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    val errorRes = state.errorRes
    if (errorRes != null) {
        val errorMessage = if (state.errorArg != null) {
            stringResource(errorRes, state.errorArg!!)
        } else {
            stringResource(errorRes)
        }
        AlertDialog(
            onDismissRequest = viewModel::dismissError,
            properties = secureDialogProperties(),
            title = { Text(stringResource(R.string.backup_error_title)) },
            text = { Text(errorMessage) },
            confirmButton = {
                TextButton(
                    onClick = viewModel::dismissError,
                    modifier = Modifier.testTag("export_error_ok_button"),
                ) {
                    Text(stringResource(R.string.action_ok))
                }
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.export_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        enabled = !state.isExporting,
                        modifier = Modifier.testTag("export_back_button"),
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
            if (state.isLoading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp)
                        .testTag("export_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    item(key = "export_warning") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth().testTag("export_warning_card"),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                            ) {
                                Row(verticalAlignment = Alignment.Top) {
                                    Icon(
                                        imageVector = Icons.Outlined.WarningAmber,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(top = 2.dp).size(22.dp),
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = stringResource(R.string.export_warning_message),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedButton(
                                    onClick = onBackupNow,
                                    modifier = Modifier
                                        .align(Alignment.End)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("export_backup_now_button"),
                                ) {
                                    Text(stringResource(R.string.backup_action_now))
                                }
                            }
                        }
                    }

                    item(key = "export_scope") {
                        SettingsSection(title = stringResource(R.string.export_scope_label)) {
                            if (state.isSingleEntryMode) {
                                val entry = state.singleEntry
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.export_scope_single),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    if (entry != null && (!entry.hidden || vaultUnlocked)) {
                                        val displayTitle = entry.title.ifBlank { stringResource(R.string.entry_untitled) }
                                        Text(
                                            text = stringResource(
                                                R.string.export_scope_single_summary,
                                                displayTitle,
                                                entry.entryDate.formatMedium(),
                                            ),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    } else if (entry != null) {
                                        Text(
                                            text = stringResource(R.string.export_vault_locked_notice),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    } else {
                                        Text(
                                            text = stringResource(R.string.detail_not_found),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            } else {
                                ExportRadioRow(
                                    title = stringResource(R.string.export_scope_all),
                                    subtitle = null,
                                    selected = state.scopeOption == ExportScopeOption.ALL,
                                    onClick = { viewModel.selectScopeOption(ExportScopeOption.ALL) },
                                    testTag = "export_scope_all",
                                )
                                SettingsDivider()
                                ExportRadioRow(
                                    title = stringResource(R.string.export_scope_date_range),
                                    subtitle = if (state.startDate != null && state.endDate != null) {
                                        stringResource(
                                            R.string.backup_preview_dates_range,
                                            state.startDate!!.formatMedium(),
                                            state.endDate!!.formatMedium(),
                                        )
                                    } else {
                                        null
                                    },
                                    selected = state.scopeOption == ExportScopeOption.DATE_RANGE,
                                    onClick = {
                                        viewModel.selectScopeOption(ExportScopeOption.DATE_RANGE)
                                        if (state.startDate == null) {
                                            showDateRangePicker = true
                                        }
                                    },
                                    testTag = "export_scope_date_range",
                                )
                                if (state.scopeOption == ExportScopeOption.DATE_RANGE) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 52.dp, end = 16.dp, bottom = 12.dp),
                                    ) {
                                        OutlinedButton(
                                            onClick = { showDateRangePicker = true },
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("export_pick_dates_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.CalendarToday,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(stringResource(R.string.export_scope_pick_dates))
                                        }
                                    }
                                }
                                SettingsDivider()
                                ExportRadioRow(
                                    title = stringResource(R.string.export_scope_tag),
                                    subtitle = state.selectedTag?.name,
                                    selected = state.scopeOption == ExportScopeOption.TAG,
                                    onClick = { viewModel.selectScopeOption(ExportScopeOption.TAG) },
                                    testTag = "export_scope_tag",
                                )
                                if (state.scopeOption == ExportScopeOption.TAG) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 52.dp, end = 16.dp, bottom = 14.dp),
                                    ) {
                                        if (state.availableTags.isEmpty()) {
                                            Text(
                                                text = stringResource(R.string.export_scope_no_tags),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        } else {
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                for (tag in state.availableTags) {
                                                    FilterChip(
                                                        selected = state.selectedTag?.id == tag.id,
                                                        onClick = { viewModel.selectTag(tag) },
                                                        label = { Text(tag.name) },
                                                        modifier = Modifier.testTag("export_tag_chip_${tag.id}"),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "export_format") {
                        SettingsSection(title = stringResource(R.string.export_format_label)) {
                            ExportRadioRow(
                                title = stringResource(R.string.export_format_markdown),
                                subtitle = stringResource(R.string.export_format_markdown_desc),
                                selected = state.format == ExportFormat.MARKDOWN,
                                onClick = { viewModel.selectFormat(ExportFormat.MARKDOWN) },
                                testTag = "export_format_markdown",
                            )
                            SettingsDivider()
                            ExportRadioRow(
                                title = stringResource(R.string.export_format_pdf),
                                subtitle = stringResource(R.string.export_format_pdf_desc),
                                selected = state.format == ExportFormat.PDF,
                                onClick = { viewModel.selectFormat(ExportFormat.PDF) },
                                testTag = "export_format_pdf",
                            )
                        }
                    }

                    if (vaultUnlocked || state.isSingleEntryHidden) {
                        item(key = "export_vault_option") {
                            SettingsSection(title = stringResource(R.string.vault_title)) {
                                if (vaultUnlocked) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 60.dp)
                                            .clickable(role = Role.Checkbox) {
                                                viewModel.setIncludeHidden(!state.includeHidden, vaultUnlocked = true)
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                            .testTag("export_include_hidden_row"),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Checkbox(
                                            checked = state.includeHidden,
                                            onCheckedChange = null,
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(R.string.export_include_hidden),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(
                                                    if (state.isSingleEntryHidden) {
                                                        R.string.export_include_hidden_single_hint
                                                    } else {
                                                        R.string.export_include_hidden_hint
                                                    },
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                } else {
                                    Text(
                                        text = stringResource(R.string.export_vault_locked_notice),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    )
                                }
                            }
                        }
                    } else if (hasHiddenEntries && !state.isSingleEntryMode) {
                        // Do not reveal hidden entry counts; omit vault checkbox entirely when vault is locked.
                    }

                    item(key = "export_cta") {
                        VeloraGradientButton(
                            text = stringResource(R.string.export_cta),
                            onClick = { showReauthDialog = true },
                            enabled = state.canStartExport(vaultUnlocked),
                            minHeight = 52.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 16.dp)
                                .testTag("export_start_button"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportRadioRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
