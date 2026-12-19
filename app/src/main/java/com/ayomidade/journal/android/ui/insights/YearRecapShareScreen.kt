package com.ayomidade.journal.android.ui.insights

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.i18n.LanguageManager
import com.ayomidade.journal.android.ui.security.secureDialogProperties
import com.ayomidade.journal.android.ui.theme.LocalAppLanguage
import com.ayomidade.journal.android.year.RecapCardData
import com.ayomidade.journal.android.year.RecapCardFormat
import com.ayomidade.journal.android.year.RecapCardLabels
import com.ayomidade.journal.android.year.RecapCardOptions
import com.ayomidade.journal.android.year.YearRecapCardRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun YearRecapShareScreen(
    viewModel: YearReviewViewModel,
    isWideLayout: Boolean,
    isLiteMode: Boolean,
    hasSeenShareNotice: Boolean,
    onMarkShareNoticeSeen: () -> Unit,
    onSetExternalPickerActive: (Boolean) -> Unit,
    onShowMessage: (Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activeLang = LocalAppLanguage.current
    val locale = remember(activeLang, context) {
        LanguageManager.resolveFormattingLocale(activeLang, context)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var formatName by rememberSaveable { mutableStateOf(RecapCardFormat.STORY_1080X1920.name) }
    var showPixelGrid by rememberSaveable { mutableStateOf(true) }
    var showDaysWritten by rememberSaveable { mutableStateOf(true) }
    var showLongestStreak by rememberSaveable { mutableStateOf(true) }
    var showAverageMood by rememberSaveable { mutableStateOf(false) }
    var showEntryCounts by rememberSaveable { mutableStateOf(false) }
    var showFooter by rememberSaveable { mutableStateOf(true) }

    var showShareNoticeDialog by rememberSaveable { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var activeShareFile by remember { mutableStateOf<File?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val options = remember(
        formatName,
        showPixelGrid,
        showDaysWritten,
        showLongestStreak,
        showAverageMood,
        showEntryCounts,
        showFooter,
    ) {
        RecapCardOptions(
            format = RecapCardFormat.entries.firstOrNull { it.name == formatName }
                ?: RecapCardFormat.STORY_1080X1920,
            showPixelGrid = showPixelGrid,
            showDaysWritten = showDaysWritten,
            showLongestStreak = showLongestStreak,
            showAverageMood = showAverageMood,
            showEntryCounts = showEntryCounts,
            showFooter = showFooter,
        )
    }

    val labels = remember(context, locale) {
        RecapCardLabels(
            title = context.getString(R.string.recap_card_title),
            subtitle = context.getString(R.string.recap_card_subtitle),
            daysWrittenLabel = context.getString(R.string.year_summary_days_written),
            longestStreakLabel = context.getString(R.string.year_summary_longest_streak),
            averageMoodLabel = context.getString(R.string.recap_card_avg_mood_label),
            entriesLabel = context.getString(R.string.recap_card_entries_label),
            footerText = context.getString(R.string.recap_card_footer),
            formatDaysValue = { count -> count.toString() },
            formatStreakValue = { count ->
                context.resources.getQuantityString(R.plurals.year_streak_days, count, count)
            },
            formatAverageMoodValue = { avg -> YearRecapCardRenderer.formatAverageMood(avg, locale) },
            formatEntriesValue = { count -> count.toString() },
        )
    }

    val cardData = remember(state) {
        (state as? YearReviewUiState.Content)?.data?.let { RecapCardData.fromReview(it) }
    }

    LaunchedEffect(cardData, options, labels) {
        val data = cardData ?: return@LaunchedEffect
        val previewDims = if (options.format == RecapCardFormat.STORY_1080X1920) 540 to 960 else 540 to 540
        val rendered = withContext(Dispatchers.Default) {
            YearRecapCardRenderer.renderBitmap(
                data = data,
                options = options,
                labels = labels,
                isLiteMode = true,
                overrideDimensions = previewDims,
            )
        }
        val old = previewBitmap
        previewBitmap = rendered
        if (old != null && old != rendered && !old.isRecycled) {
            old.recycle()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            YearRecapCardRenderer.deleteTempFile(activeShareFile)
            activeShareFile = null
            val bmp = previewBitmap
            previewBitmap = null
            if (bmp != null && !bmp.isRecycled) bmp.recycle()
        }
    }

    val shareLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        onSetExternalPickerActive(false)
        YearRecapCardRenderer.deleteTempFile(activeShareFile)
        activeShareFile = null
    }

    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png"),
    ) { uri ->
        onSetExternalPickerActive(false)
        if (uri == null) return@rememberLauncherForActivityResult
        val data = cardData ?: return@rememberLauncherForActivityResult
        isExporting = true
        scope.launch {
            val saved = runCatching {
                val bmp = withContext(Dispatchers.Default) {
                    YearRecapCardRenderer.renderBitmap(
                        data = data,
                        options = options,
                        labels = labels,
                        isLiteMode = isLiteMode,
                    )
                }
                try {
                    withContext(Dispatchers.IO) {
                        val out = context.contentResolver.openOutputStream(uri)
                            ?: error("Could not open output stream")
                        out.use { stream ->
                            bmp.compress(Bitmap.CompressFormat.PNG, 100, stream)
                            stream.flush()
                        }
                    }
                } finally {
                    bmp.recycle()
                }
            }.isSuccess
            isExporting = false
            onShowMessage(if (saved) R.string.recap_card_saved_snackbar else R.string.recap_card_error_snackbar)
        }
    }

    fun launchShare() {
        val data = cardData ?: return
        if (!options.hasAnyContentSelected) {
            onShowMessage(R.string.recap_card_nothing_selected)
            return
        }
        isExporting = true
        scope.launch {
            val shareFile = runCatching {
                YearRecapCardRenderer.renderToShareFile(
                    context = context,
                    data = data,
                    options = options,
                    labels = labels,
                    isLiteMode = isLiteMode,
                )
            }.getOrNull()
            isExporting = false
            if (shareFile == null) {
                onShowMessage(R.string.recap_card_error_snackbar)
                return@launch
            }
            activeShareFile = shareFile
            val authority = "${context.packageName}.fileprovider"
            val contentUri = runCatching {
                FileProvider.getUriForFile(context, authority, shareFile)
            }.getOrNull()
            if (contentUri == null) {
                YearRecapCardRenderer.deleteTempFile(shareFile)
                activeShareFile = null
                onShowMessage(R.string.recap_card_error_snackbar)
                return@launch
            }
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(
                sendIntent,
                context.getString(R.string.recap_card_chooser_title),
            )
            onSetExternalPickerActive(true)
            val launched = runCatching { shareLauncher.launch(chooser) }.isSuccess
            if (!launched) {
                onSetExternalPickerActive(false)
                YearRecapCardRenderer.deleteTempFile(shareFile)
                activeShareFile = null
                onShowMessage(R.string.recap_card_error_snackbar)
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.recap_card_screen_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("recap_share_back_button"),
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
        if (cardData == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.testTag("recap_share_loading"))
            }
        } else {
            val previewSection: @Composable (Modifier) -> Unit = { mod ->
                val aspect = if (options.format == RecapCardFormat.STORY_1080X1920) 9f / 16f else 1f
                val previewCd = stringResource(R.string.recap_card_preview_cd)
                Box(
                    modifier = mod,
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = previewBitmap
                    if (bmp != null && !bmp.isRecycled) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = previewCd,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = if (options.format == RecapCardFormat.STORY_1080X1920) 260.dp else 320.dp)
                                .aspectRatio(aspect)
                                .clip(MaterialTheme.shapes.large)
                                .testTag("recap_card_preview"),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 260.dp)
                                .aspectRatio(aspect),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
            }

            val controlsSection: @Composable (Modifier) -> Unit = { mod ->
                Column(
                    modifier = mod,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = options.format == RecapCardFormat.STORY_1080X1920,
                            onClick = { formatName = RecapCardFormat.STORY_1080X1920.name },
                            label = { Text(stringResource(R.string.recap_card_format_story)) },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("recap_format_story"),
                        )
                        FilterChip(
                            selected = options.format == RecapCardFormat.SQUARE_1080X1080,
                            onClick = { formatName = RecapCardFormat.SQUARE_1080X1080.name },
                            label = { Text(stringResource(R.string.recap_card_format_square)) },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("recap_format_square"),
                        )
                    }

                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(R.string.recap_card_include_heading),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            RecapChecklistRow(
                                label = stringResource(R.string.recap_card_toggle_grid),
                                checked = showPixelGrid,
                                onCheckedChange = { showPixelGrid = it },
                                testTag = "recap_toggle_grid",
                            )
                            RecapChecklistRow(
                                label = stringResource(R.string.recap_card_toggle_days),
                                checked = showDaysWritten,
                                onCheckedChange = { showDaysWritten = it },
                                testTag = "recap_toggle_days",
                            )
                            RecapChecklistRow(
                                label = stringResource(R.string.recap_card_toggle_streak),
                                checked = showLongestStreak,
                                onCheckedChange = { showLongestStreak = it },
                                testTag = "recap_toggle_streak",
                            )
                            RecapChecklistRow(
                                label = stringResource(R.string.recap_card_toggle_avg_mood),
                                checked = showAverageMood,
                                onCheckedChange = { showAverageMood = it },
                                testTag = "recap_toggle_avg_mood",
                            )
                            RecapChecklistRow(
                                label = stringResource(R.string.recap_card_toggle_entry_counts),
                                checked = showEntryCounts,
                                onCheckedChange = { showEntryCounts = it },
                                testTag = "recap_toggle_entry_counts",
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            RecapChecklistRow(
                                label = stringResource(R.string.recap_card_toggle_footer),
                                checked = showFooter,
                                onCheckedChange = { showFooter = it },
                                testTag = "recap_toggle_footer",
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.recap_card_privacy_notice_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                if (!options.hasAnyContentSelected) {
                                    onShowMessage(R.string.recap_card_nothing_selected)
                                } else if (!hasSeenShareNotice) {
                                    showShareNoticeDialog = true
                                } else {
                                    launchShare()
                                }
                            },
                            enabled = !isExporting,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("recap_share_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.recap_card_share_button))
                        }

                        OutlinedButton(
                            onClick = {
                                if (!options.hasAnyContentSelected) {
                                    onShowMessage(R.string.recap_card_nothing_selected)
                                } else {
                                    onSetExternalPickerActive(true)
                                    val launched = runCatching {
                                        saveLauncher.launch("velora-year-${cardData.year}.png")
                                    }.isSuccess
                                    if (!launched) {
                                        onSetExternalPickerActive(false)
                                        onShowMessage(R.string.recap_card_error_snackbar)
                                    }
                                }
                            },
                            enabled = !isExporting,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("recap_save_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.recap_card_save_button))
                        }
                    }
                }
            }

            if (isWideLayout) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    previewSection(Modifier.weight(0.45f))
                    controlsSection(Modifier.weight(0.55f).widthIn(max = 520.dp))
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    previewSection(Modifier.fillMaxWidth())
                    controlsSection(Modifier.fillMaxWidth().widthIn(max = 600.dp))
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }

    if (showShareNoticeDialog) {
        AlertDialog(
            onDismissRequest = { showShareNoticeDialog = false },
            properties = secureDialogProperties(),
            title = { Text(stringResource(R.string.recap_card_privacy_notice_title)) },
            text = { Text(stringResource(R.string.recap_card_privacy_notice_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showShareNoticeDialog = false
                        onMarkShareNoticeSeen()
                        launchShare()
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("recap_notice_continue_button"),
                ) {
                    Text(stringResource(R.string.recap_card_privacy_notice_continue))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showShareNoticeDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun RecapChecklistRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .semantics(mergeDescendants = true) { contentDescription = label }
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            modifier = Modifier.size(48.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
    }
}
