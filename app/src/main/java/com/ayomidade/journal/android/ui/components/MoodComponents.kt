package com.ayomidade.journal.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SentimentDissatisfied
import androidx.compose.material.icons.rounded.SentimentNeutral
import androidx.compose.material.icons.rounded.SentimentSatisfied
import androidx.compose.material.icons.rounded.SentimentVeryDissatisfied
import androidx.compose.material.icons.rounded.SentimentVerySatisfied
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.model.Mood

fun Mood.icon(): ImageVector = when (this) {
    Mood.ROUGH -> Icons.Rounded.SentimentVeryDissatisfied
    Mood.LOW -> Icons.Rounded.SentimentDissatisfied
    Mood.STEADY -> Icons.Rounded.SentimentNeutral
    Mood.GOOD -> Icons.Rounded.SentimentSatisfied
    Mood.BRIGHT -> Icons.Rounded.SentimentVerySatisfied
}

@Composable
fun MoodBadge(
    mood: Mood,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
) {
    val label = stringResource(mood.labelRes)
    val cd = stringResource(R.string.mood_option_cd, label)
    val containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
    val contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    Surface(
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = cd },
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (showLabel) 10.dp else 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = mood.icon(),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            if (showLabel) {
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoodPicker(
    selectedMood: Mood,
    onSelect: (Mood) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (mood in Mood.entries) {
            val isSelected = mood == selectedMood
            val label = stringResource(mood.labelRes)
            val cd = stringResource(R.string.mood_option_cd, label)
            Surface(
                onClick = { onSelect(mood) },
                shape = RoundedCornerShape(14.dp),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                contentColor = if (isSelected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                border = BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                ),
                modifier = Modifier
                    .testTag("mood_option_${mood.value}")
                    .semantics(mergeDescendants = true) {
                        contentDescription = cd
                        role = Role.RadioButton
                        selected = isSelected
                    },
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = mood.icon(),
                        contentDescription = null,
                        modifier = Modifier.size(26.dp),
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
