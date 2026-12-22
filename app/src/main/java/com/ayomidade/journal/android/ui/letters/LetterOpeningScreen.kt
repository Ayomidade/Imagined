package com.ayomidade.journal.android.ui.letters

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Drafts
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.letters.ElapsedSpan
import com.ayomidade.journal.android.letters.ElapsedUnit
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.VoiceNotePlayer
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.model.formatMedium
import com.ayomidade.journal.android.ui.components.MoodBadge
import com.ayomidade.journal.android.ui.components.MoodPicker
import com.ayomidade.journal.android.ui.media.PhotoAttachmentGrid
import com.ayomidade.journal.android.ui.media.VoiceNotePlayerRow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LetterOpeningScreen(
    viewModel: LetterOpeningViewModel,
    bitmapCache: MediaBitmapCache,
    voiceNotePlayer: VoiceNotePlayer,
    photoColumns: Int,
    onOpenPhotoViewer: (photos: List<Attachment>, index: Int) -> Unit,
    onWriteReply: (initialPrompt: String) -> Unit,
    onWriteNewLetter: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playbackState by voiceNotePlayer.state.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        onDispose { voiceNotePlayer.stop() }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.letter_opening_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onDone,
                        modifier = Modifier.testTag("letter_opening_back"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            AnimatedContent(
                targetState = state.stage,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "letter_opening_stage",
            ) { stage ->
                when (stage) {
                    LetterOpeningStage.LOADING -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }

                    LetterOpeningStage.NOT_FOUND -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.letter_opening_not_found),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(
                                onClick = onDone,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            ) {
                                Text(stringResource(R.string.letter_opening_action_done))
                            }
                        }
                    }

                    LetterOpeningStage.MOOD_CHECK -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 560.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 24.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(68.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.MarkEmailRead,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(32.dp),
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.letter_opening_mood_prompt),
                                style = MaterialTheme.typography.headlineSmall,
                                textAlign = TextAlign.Center,
                            )
                            MoodPicker(
                                selectedMood = state.selectedMoodNow,
                                onSelect = viewModel::selectMoodNow,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = { viewModel.confirmOpen(includeMood = true) },
                                enabled = !state.isOpening,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 52.dp)
                                    .testTag("letter_opening_continue"),
                            ) {
                                Text(stringResource(R.string.letter_opening_mood_continue))
                            }
                            TextButton(
                                onClick = { viewModel.confirmOpen(includeMood = false) },
                                enabled = !state.isOpening,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("letter_opening_skip_mood"),
                            ) {
                                Text(stringResource(R.string.letter_opening_mood_skip))
                            }
                        }
                    }

                    LetterOpeningStage.REVEAL -> {
                        val entry = state.entry
                        if (entry != null) {
                            val writtenDate = entry.entryDate.formatMedium()
                            val headerText = formatOpeningHeader(writtenDate, state.elapsedSpan)
                            val replyPrompt = stringResource(R.string.letter_reply_heading, writtenDate)
                            val photos = remember(state.attachments) { state.attachments.filter { it.isPhoto } }
                            val voiceNotes = remember(state.attachments) { state.attachments.filter { it.isAudio } }

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = 680.dp)
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 20.dp, vertical = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Drafts,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(22.dp),
                                        )
                                        Text(
                                            text = headerText,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.testTag("letter_opening_header"),
                                        )
                                        if (entry.openedEarly) {
                                            Text(
                                                text = stringResource(R.string.letters_badge_opened_early),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }

                                if (entry.title.isNotBlank()) {
                                    Text(
                                        text = entry.title,
                                        style = MaterialTheme.typography.headlineMedium,
                                        modifier = Modifier.testTag("letter_opening_title"),
                                    )
                                }
                                MoodBadge(mood = entry.mood, showLabel = true)

                                if (entry.body.isNotBlank()) {
                                    Text(
                                        text = entry.body,
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.testTag("letter_opening_body"),
                                    )
                                }

                                if (photos.isNotEmpty()) {
                                    PhotoAttachmentGrid(
                                        photos = photos,
                                        columns = photoColumns,
                                        bitmapCache = bitmapCache,
                                        onPhotoClick = { idx -> onOpenPhotoViewer(photos, idx) },
                                    )
                                }

                                if (voiceNotes.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        voiceNotes.forEachIndexed { index, note ->
                                            VoiceNotePlayerRow(
                                                attachment = note,
                                                playbackState = playbackState,
                                                onTogglePlay = { voiceNotePlayer.togglePlay(note) },
                                                onSeek = { pos -> voiceNotePlayer.seekTo(note.uuid, pos) },
                                                onSkipBackward = { voiceNotePlayer.skipBy(note.uuid, -VoiceNotePlayer.SKIP_INTERVAL_MS) },
                                                onSkipForward = { voiceNotePlayer.skipBy(note.uuid, VoiceNotePlayer.SKIP_INTERVAL_MS) },
                                                onCycleSpeed = voiceNotePlayer::cyclePlaybackSpeed,
                                                index = index,
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = { onWriteReply(replyPrompt) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("letter_opening_reply"),
                                    ) {
                                        Text(stringResource(R.string.letter_opening_action_reply))
                                    }
                                    OutlinedButton(
                                        onClick = onWriteNewLetter,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("letter_opening_new_letter"),
                                    ) {
                                        Text(stringResource(R.string.letter_opening_action_new_letter))
                                    }
                                    TextButton(
                                        onClick = onDone,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("letter_opening_done"),
                                    ) {
                                        Text(stringResource(R.string.letter_opening_action_done))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun formatOpeningHeader(
    writtenDate: String,
    elapsedSpan: ElapsedSpan?,
): String {
    if (elapsedSpan == null || elapsedSpan.amount <= 0) {
        return stringResource(R.string.letter_opening_header_today, writtenDate)
    }
    val elapsedText = when (elapsedSpan.unit) {
        ElapsedUnit.DAYS -> if (elapsedSpan.amount == 1) {
            stringResource(R.string.letter_opening_elapsed_days_one)
        } else {
            stringResource(R.string.letter_opening_elapsed_days_plural, elapsedSpan.amount)
        }
        ElapsedUnit.MONTHS -> if (elapsedSpan.amount == 1) {
            stringResource(R.string.letter_opening_elapsed_months_one)
        } else {
            stringResource(R.string.letter_opening_elapsed_months_plural, elapsedSpan.amount)
        }
        ElapsedUnit.YEARS -> if (elapsedSpan.amount == 1) {
            stringResource(R.string.letter_opening_elapsed_years_one)
        } else {
            stringResource(R.string.letter_opening_elapsed_years_plural, elapsedSpan.amount)
        }
    }
    return stringResource(R.string.letter_opening_header, writtenDate, elapsedText)
}
