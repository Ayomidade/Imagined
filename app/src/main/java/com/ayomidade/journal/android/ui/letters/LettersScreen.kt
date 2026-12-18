package com.ayomidade.journal.android.ui.letters

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Drafts
import androidx.compose.material.icons.rounded.MailLock
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.letters.LetterItem
import com.ayomidade.journal.android.letters.LetterState
import com.ayomidade.journal.android.model.formatMedium
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LettersScreen(
    viewModel: LettersViewModel,
    onBack: () -> Unit,
    onWriteLetter: () -> Unit,
    onOpenReadyLetter: (entryId: Long, openedEarly: Boolean) -> Unit,
    onOpenOpenedLetter: (entryId: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var selectedSealedLetter by remember { mutableStateOf<LetterItem?>(null) }
    var postponeTarget by remember { mutableStateOf<LetterItem?>(null) }
    var earlyOpenTarget by remember { mutableStateOf<LetterItem?>(null) }
    var deleteTarget by remember { mutableStateOf<LetterItem?>(null) }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.letters_screen_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("letters_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            if (!state.isEmpty) {
                FloatingActionButton(
                    onClick = onWriteLetter,
                    modifier = Modifier.testTag("letters_fab"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.letters_action_write),
                    )
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (state.isEmpty) {
                LettersEmptyState(
                    onWriteLetter = onWriteLetter,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .padding(24.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "honest_note") {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Text(
                                text = stringResource(R.string.letters_screen_honest_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            )
                        }
                    }

                    if (state.readyLetters.isNotEmpty()) {
                        item(key = "section_ready") {
                            Text(
                                text = stringResource(R.string.letters_section_ready),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 8.dp, start = 4.dp),
                            )
                        }
                        items(state.readyLetters, key = { "ready_${it.id}" }) { letter ->
                            LetterSummaryCard(
                                letter = letter,
                                onClick = { onOpenReadyLetter(letter.id, false) },
                            )
                        }
                    }

                    if (state.sealedLetters.isNotEmpty()) {
                        item(key = "section_sealed") {
                            Text(
                                text = stringResource(R.string.letters_section_sealed),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp, start = 4.dp),
                            )
                        }
                        items(state.sealedLetters, key = { "sealed_${it.id}" }) { letter ->
                            LetterSummaryCard(
                                letter = letter,
                                onClick = { selectedSealedLetter = letter },
                            )
                        }
                    }

                    if (state.openedLetters.isNotEmpty()) {
                        item(key = "section_opened") {
                            Text(
                                text = stringResource(R.string.letters_section_opened),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp, start = 4.dp),
                            )
                        }
                        items(state.openedLetters, key = { "opened_${it.id}" }) { letter ->
                            LetterSummaryCard(
                                letter = letter,
                                onClick = { onOpenOpenedLetter(letter.id) },
                            )
                        }
                    }
                }
            }
        }
    }

    selectedSealedLetter?.let { letter ->
        SealedLetterSheet(
            letter = letter,
            onDismiss = { selectedSealedLetter = null },
            onPostponeClick = {
                selectedSealedLetter = null
                postponeTarget = letter
            },
            onOpenEarlyClick = {
                selectedSealedLetter = null
                earlyOpenTarget = letter
            },
            onDeleteClick = {
                selectedSealedLetter = null
                deleteTarget = letter
            },
        )
    }

    postponeTarget?.let { letter ->
        PostponeLetterDateDialog(
            letter = letter,
            effectiveToday = state.effectiveToday,
            onDismiss = { postponeTarget = null },
            onDateSelected = { pickedDate ->
                postponeTarget = null
                viewModel.postponeLetter(letter.id, pickedDate) { success ->
                    scope.launch {
                        val msg = if (success) {
                            context.getString(R.string.letter_postponed_snackbar, pickedDate.formatMedium())
                        } else {
                            context.getString(R.string.letter_postpone_invalid)
                        }
                        snackbarHostState.showSnackbar(msg)
                    }
                }
            },
        )
    }

    earlyOpenTarget?.let { letter ->
        EarlyOpenLetterDialog(
            onDismiss = { earlyOpenTarget = null },
            onConfirm = {
                earlyOpenTarget = null
                onOpenReadyLetter(letter.id, true)
            },
        )
    }

    deleteTarget?.let { letter ->
        DeleteLetterDialog(
            onDismiss = { deleteTarget = null },
            onConfirm = {
                deleteTarget = null
                viewModel.deleteLetter(letter.id) { deleted ->
                    if (deleted) {
                        scope.launch {
                            snackbarHostState.showSnackbar(context.getString(R.string.letter_deleted_snackbar))
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun LettersEmptyState(
    onWriteLetter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(modifier = Modifier.height(24.dp))
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(64.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.MailLock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
        Text(
            text = stringResource(R.string.letters_empty_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.letters_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.letters_screen_honest_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Button(
            onClick = onWriteLetter,
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .testTag("letters_empty_write_button"),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.letters_action_write))
        }
    }
}

/**
 * Strictly renders only seal icon, written date, open date, days left, and optional visible label
 * for sealed/ready letters. Never accesses title, body, mood, tags, or attachment counts.
 */
@Composable
private fun LetterSummaryCard(
    letter: LetterItem,
    onClick: () -> Unit,
) {
    val writtenLabel = letter.entryDate.formatMedium()
    val opensLabel = letter.sealedUntil.formatMedium()
    val cd = when (letter.state) {
        LetterState.SEALED -> stringResource(R.string.letters_row_sealed_cd, writtenLabel, opensLabel)
        LetterState.READY -> stringResource(R.string.letters_row_ready_cd, writtenLabel)
        LetterState.OPENED -> stringResource(R.string.letters_row_opened_cd, writtenLabel)
    }
    val icon = when (letter.state) {
        LetterState.SEALED -> Icons.Rounded.MailLock
        LetterState.READY -> Icons.Rounded.MarkEmailUnread
        LetterState.OPENED -> Icons.Rounded.Drafts
    }
    val container = when (letter.state) {
        LetterState.READY -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
        LetterState.SEALED -> MaterialTheme.colorScheme.surfaceContainerLow
        LetterState.OPENED -> MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val border = when (letter.state) {
        LetterState.READY -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = container,
        border = border,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 72.dp)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = cd }
            .testTag("letter_row_${letter.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = if (letter.state == LetterState.READY) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (letter.state == LetterState.READY) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                val heading = letter.label ?: stringResource(R.string.letter_sealed_sheet_title)
                Text(
                    text = heading,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.letters_row_written_on, writtenLabel),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                when (letter.state) {
                    LetterState.SEALED -> {
                        val daysText = if (letter.daysRemaining == 1L) {
                            stringResource(R.string.letters_row_days_left_one)
                        } else {
                            stringResource(R.string.letters_row_days_left_plural, letter.daysRemaining)
                        }
                        Text(
                            text = "${stringResource(R.string.letters_row_opens_on, opensLabel)} · $daysText",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LetterState.READY -> {
                        Text(
                            text = stringResource(R.string.letter_notification_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    LetterState.OPENED -> {
                        Text(
                            text = if (letter.openedEarly) {
                                stringResource(R.string.letters_badge_opened_early)
                            } else {
                                stringResource(R.string.letters_badge_opened)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            val badgeText = when (letter.state) {
                LetterState.SEALED -> stringResource(R.string.letters_badge_sealed)
                LetterState.READY -> stringResource(R.string.letters_action_open_now)
                LetterState.OPENED -> stringResource(R.string.letters_action_read)
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (letter.state == LetterState.READY) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (letter.state == LetterState.READY) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}
