package com.ayomidade.journal.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import java.util.Locale

@Composable
fun TagPill(
    name: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Text(
            text = "#$name",
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagPillRow(
    tags: List<String>,
    modifier: Modifier = Modifier,
) {
    if (tags.isEmpty()) return
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (tag in tags) {
            TagPill(name = tag)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagInputSection(
    tags: List<String>,
    input: String,
    allKnownTags: List<String>,
    onInputChange: (String) -> Unit,
    onAddTag: (String) -> Unit,
    onRemoveTag: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedKeys = remember(tags) {
        tags.map { it.lowercase(Locale.ROOT) }.toSet()
    }
    val suggestions = remember(input, allKnownTags, selectedKeys) {
        val needle = input.trim().lowercase(Locale.ROOT)
        allKnownTags
            .filter { it.lowercase(Locale.ROOT) !in selectedKeys }
            .filter { needle.isEmpty() || it.lowercase(Locale.ROOT).contains(needle) }
            .take(6)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (tag in tags) {
                    val removeCd = stringResource(R.string.editor_tag_remove_cd, tag)
                    InputChip(
                        selected = true,
                        onClick = { onRemoveTag(tag) },
                        label = { Text(text = "#$tag") },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = removeCd,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        modifier = Modifier.testTag("editor_tag_chip_$tag"),
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { next ->
                    if (next.endsWith(",")) {
                        val candidate = next.dropLast(1)
                        if (candidate.isNotBlank()) onAddTag(candidate)
                    } else {
                        onInputChange(next)
                    }
                },
                placeholder = { Text(stringResource(R.string.editor_tags_placeholder)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Tag,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (input.isNotBlank()) onAddTag(input)
                    },
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("editor_tag_input"),
            )
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(
                onClick = { if (input.isNotBlank()) onAddTag(input) },
                enabled = input.isNotBlank(),
                modifier = Modifier.testTag("editor_tag_add_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.editor_tag_add_cd),
                )
            }
        }

        if (suggestions.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                for (suggestion in suggestions) {
                    val cd = stringResource(R.string.editor_tag_suggestion_cd, suggestion)
                    AssistChip(
                        onClick = { onAddTag(suggestion) },
                        label = { Text(text = suggestion) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                        },
                        modifier = Modifier
                            .semantics { contentDescription = cd }
                            .testTag("editor_tag_suggestion_$suggestion"),
                    )
                }
            }
        }
    }
}
