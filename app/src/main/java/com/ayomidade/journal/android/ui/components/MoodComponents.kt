package com.ayomidade.journal.android.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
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
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents
import com.ayomidade.journal.android.ui.theme.LocalReducedMotion
import com.ayomidade.journal.android.ui.theme.MoodBrightDark
import com.ayomidade.journal.android.ui.theme.MoodBrightLight
import com.ayomidade.journal.android.ui.theme.MoodGoodDark
import com.ayomidade.journal.android.ui.theme.MoodGoodLight
import com.ayomidade.journal.android.ui.theme.MoodLowDark
import com.ayomidade.journal.android.ui.theme.MoodLowLight
import com.ayomidade.journal.android.ui.theme.MoodRoughDark
import com.ayomidade.journal.android.ui.theme.MoodRoughLight
import com.ayomidade.journal.android.ui.theme.MoodSteadyDark
import com.ayomidade.journal.android.ui.theme.MoodSteadyLight

fun Mood.icon(): ImageVector = when (this) {
    Mood.ROUGH -> Icons.Rounded.SentimentVeryDissatisfied
    Mood.LOW -> Icons.Rounded.SentimentDissatisfied
    Mood.STEADY -> Icons.Rounded.SentimentNeutral
    Mood.GOOD -> Icons.Rounded.SentimentSatisfied
    Mood.BRIGHT -> Icons.Rounded.SentimentVerySatisfied
}

@Composable
fun Mood.calendarColor(): Color {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return when (this) {
        Mood.ROUGH -> if (isDark) MoodRoughDark else MoodRoughLight
        Mood.LOW -> if (isDark) MoodLowDark else MoodLowLight
        Mood.STEADY -> if (isDark) MoodSteadyDark else MoodSteadyLight
        Mood.GOOD -> if (isDark) MoodGoodDark else MoodGoodLight
        Mood.BRIGHT -> if (isDark) MoodBrightDark else MoodBrightLight
    }
}

/**
 * Compact mood marker for calendar day cells. Always pairs a distinct mood face shape with color,
 * and shows an amber ring when a day has entries without a recorded mood.
 */
@Composable
fun CalendarMoodIndicator(
    mood: Mood?,
    modifier: Modifier = Modifier,
) {
    if (mood != null) {
        Icon(
            imageVector = mood.icon(),
            contentDescription = null,
            tint = mood.calendarColor(),
            modifier = modifier.size(16.dp),
        )
    } else {
        Box(
            modifier = modifier
                .size(13.dp)
                .border(
                    width = 2.dp,
                    color = LocalBrandAccents.current.accentRibbon,
                    shape = CircleShape,
                ),
        )
    }
}

@Composable
fun MoodBadge(
    mood: Mood,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
) {
    val label = stringResource(mood.labelRes)
    val cd = stringResource(R.string.mood_option_cd, label)
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val tone = mood.calendarColor()
    val containerColor = tone.copy(alpha = if (isDark) 0.18f else 0.13f)
    val borderColor = tone.copy(alpha = if (isDark) 0.36f else 0.28f)
    val contentColor = if (isDark) tone else MaterialTheme.colorScheme.onSurface
    Surface(
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = cd },
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (showLabel) 10.dp else 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = mood.icon(),
                contentDescription = null,
                tint = tone,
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
    val reducedMotion = LocalReducedMotion.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (mood in Mood.entries) {
            val isSelected = mood == selectedMood
            val label = stringResource(mood.labelRes)
            val cd = stringResource(R.string.mood_option_cd, label)
            val tone = mood.calendarColor()
            val containerColor by animateColorAsState(
                targetValue = if (isSelected) {
                    tone.copy(alpha = if (isDark) 0.24f else 0.16f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                animationSpec = if (reducedMotion) snap() else spring(),
                label = "mood_bg_${mood.value}",
            )
            val borderColor by animateColorAsState(
                targetValue = if (isSelected) {
                    tone
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                animationSpec = if (reducedMotion) snap() else spring(),
                label = "mood_border_${mood.value}",
            )
            val iconScale by animateFloatAsState(
                targetValue = if (isSelected && !reducedMotion) 1.12f else 1f,
                animationSpec = if (reducedMotion) {
                    snap()
                } else {
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
                },
                label = "mood_scale_${mood.value}",
            )
            Surface(
                onClick = { onSelect(mood) },
                shape = RoundedCornerShape(16.dp),
                color = containerColor,
                contentColor = if (isSelected) {
                    if (isDark) tone else MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                border = BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = borderColor,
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
                        tint = if (isSelected) tone else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(26.dp)
                            .graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            },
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
