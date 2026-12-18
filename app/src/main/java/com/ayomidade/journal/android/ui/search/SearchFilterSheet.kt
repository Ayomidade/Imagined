package com.ayomidade.journal.android.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.DateRangePreset
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.model.SearchFilters
import com.ayomidade.journal.android.model.TagMatchMode
import com.ayomidade.journal.android.model.TagWithCount
import com.ayomidade.journal.android.ui.components.VeloraGradientButton
import com.ayomidade.journal.android.ui.components.calendarColor
import com.ayomidade.journal.android.ui.components.icon
import com.ayomidade.journal.android.ui.security.secureDialogProperties
import com.ayomidade.journal.android.ui.security.secureModalBottomSheetProperties
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchFilterSheet(
    filters: SearchFilters,
    availableTags: List<TagWithCount>,
    onToggleTag: (String) -> Unit,
    onSetTagMatchMode: (TagMatchMode) -> Unit,
    onSetMoodRange: (Int?, Int?) -> Unit,
    onSetDatePreset: (DateRangePreset?) -> Unit,
    onSetCustomDateRange: (CalendarDate?, CalendarDate?) -> Unit,
    onToggleHasPhotos: () -> Unit,
    onToggleHasVoiceNotes: () -> Unit,
    onClearAll: () -> Unit,
    onManageTags: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showDateRangePicker by remember { mutableStateOf(false) }

    if (showDateRangePicker) {
        SearchDateRangePickerDialog(
            initialStart = filters.startDate,
            initialEnd = filters.endDate,
            onDismiss = { showDateRangePicker = false },
            onConfirm = { start, end ->
                showDateRangePicker = false
                onSetCustomDateRange(start, end)
            },
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LocalBrandAccents.current.pageSurface,
        properties = secureModalBottomSheetProperties(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.search_filters_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (!filters.isEmpty) {
                    TextButton(
                        onClick = onClearAll,
                        modifier = Modifier.testTag("filter_sheet_clear_all"),
                    ) {
                        Text(stringResource(R.string.search_clear_all))
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Tags section
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                FilterSectionTitle(stringResource(R.string.search_filter_tags))
                TextButton(
                    onClick = {
                        onDismiss()
                        onManageTags()
                    },
                    modifier = Modifier.testTag("filter_sheet_manage_tags"),
                ) {
                    Text(stringResource(R.string.search_filter_manage_tags))
                }
            }

            if (availableTags.isEmpty()) {
                Text(
                    text = stringResource(R.string.search_filter_tags_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                if (filters.normalizedTags.size >= 2) {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    ) {
                        val modes = listOf(
                            TagMatchMode.ANY to stringResource(R.string.search_filter_tags_any),
                            TagMatchMode.ALL to stringResource(R.string.search_filter_tags_all),
                        )
                        modes.forEachIndexed { index, (mode, label) ->
                            SegmentedButton(
                                shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                                selected = filters.tagMatchMode == mode,
                                onClick = { onSetTagMatchMode(mode) },
                                modifier = Modifier.testTag("filter_tag_mode_${mode.name.lowercase()}"),
                            ) {
                                Text(label, maxLines = 1)
                            }
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (tag in availableTags) {
                        val isSelected = tag.normalizedName in filters.normalizedTags
                        FilterChip(
                            selected = isSelected,
                            onClick = { onToggleTag(tag.normalizedName) },
                            label = {
                                Text(
                                    text = "#${tag.name} (${tag.entryCount})",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            modifier = Modifier.testTag("filter_sheet_tag_${tag.normalizedName}"),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(16.dp))

            // Mood range section
            FilterSectionTitle(stringResource(R.string.search_filter_mood))
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.search_filter_mood_from),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (mood in Mood.entries) {
                    val isSelected = filters.minMood == mood.value
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            onSetMoodRange(
                                if (isSelected) null else mood.value,
                                filters.maxMood,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = mood.icon(),
                                contentDescription = null,
                                tint = mood.calendarColor(),
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = { Text(stringResource(mood.labelRes)) },
                        modifier = Modifier.testTag("filter_mood_min_${mood.value}"),
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.search_filter_mood_to),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (mood in Mood.entries) {
                    val isSelected = filters.maxMood == mood.value
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            onSetMoodRange(
                                filters.minMood,
                                if (isSelected) null else mood.value,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = mood.icon(),
                                contentDescription = null,
                                tint = mood.calendarColor(),
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = { Text(stringResource(mood.labelRes)) },
                        modifier = Modifier.testTag("filter_mood_max_${mood.value}"),
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(16.dp))

            // Date range section
            FilterSectionTitle(stringResource(R.string.search_filter_date))
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val presets = listOf(
                    DateRangePreset.LAST_7_DAYS to R.string.search_filter_date_7d,
                    DateRangePreset.LAST_30_DAYS to R.string.search_filter_date_30d,
                    DateRangePreset.THIS_YEAR to R.string.search_filter_date_year,
                )
                for ((preset, labelRes) in presets) {
                    val isSelected = filters.datePreset == preset
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSetDatePreset(if (isSelected) null else preset) },
                        label = { Text(stringResource(labelRes)) },
                        modifier = Modifier.testTag("filter_date_${preset.name.lowercase()}"),
                    )
                }
                val isCustom = filters.datePreset == DateRangePreset.CUSTOM
                FilterChip(
                    selected = isCustom,
                    onClick = { showDateRangePicker = true },
                    label = { Text(stringResource(R.string.search_filter_date_custom)) },
                    modifier = Modifier.testTag("filter_date_custom"),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(16.dp))

            // Media section
            FilterSectionTitle(stringResource(R.string.search_filter_media))
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilterChip(
                    selected = filters.hasPhotos,
                    onClick = onToggleHasPhotos,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = { Text(stringResource(R.string.search_filter_has_photos)) },
                    modifier = Modifier.testTag("filter_sheet_has_photos"),
                )
                FilterChip(
                    selected = filters.hasVoiceNotes,
                    onClick = onToggleHasVoiceNotes,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = { Text(stringResource(R.string.search_filter_has_voice)) },
                    modifier = Modifier.testTag("filter_sheet_has_voice"),
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
            VeloraGradientButton(
                text = stringResource(R.string.search_filters_done),
                onClick = onDismiss,
                minHeight = 50.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("filter_sheet_done"),
            )
        }
    }
}

@Composable
private fun FilterSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = LocalBrandAccents.current.accentText,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchDateRangePickerDialog(
    initialStart: CalendarDate?,
    initialEnd: CalendarDate?,
    onDismiss: () -> Unit,
    onConfirm: (CalendarDate?, CalendarDate?) -> Unit,
) {
    val pickerState = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initialStart?.toUtcStartOfDayMillis(),
        initialSelectedEndDateMillis = initialEnd?.toUtcStartOfDayMillis(),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        properties = secureDialogProperties(),
        confirmButton = {
            TextButton(
                onClick = {
                    val start = pickerState.selectedStartDateMillis?.let(CalendarDate::fromUtcMillis)
                    val end = pickerState.selectedEndDateMillis?.let(CalendarDate::fromUtcMillis)
                    onConfirm(start, end)
                },
                enabled = pickerState.selectedStartDateMillis != null,
                modifier = Modifier.testTag("date_range_picker_confirm"),
            ) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            Row {
                if (initialStart != null || initialEnd != null) {
                    TextButton(
                        onClick = { onConfirm(null, null) },
                        modifier = Modifier.testTag("date_range_picker_clear"),
                    ) {
                        Text(stringResource(R.string.search_clear_all))
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("date_range_picker_cancel"),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        },
    ) {
        DateRangePicker(
            state = pickerState,
            title = {
                Text(
                    text = stringResource(R.string.search_filter_date_picker_title),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 24.dp, top = 16.dp, end = 12.dp),
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .padding(top = 8.dp),
        )
    }
}
