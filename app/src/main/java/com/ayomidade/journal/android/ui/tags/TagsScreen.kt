package com.ayomidade.journal.android.ui.tags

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MergeType
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.model.TagSort
import com.ayomidade.journal.android.model.TagWithCount
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagsScreen(
    viewModel: TagsViewModel,
    onBack: () -> Unit,
    onTagClick: (String) -> Unit,
    onShowMessage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var renamingTag by remember { mutableStateOf<TagWithCount?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var renameInvalid by remember { mutableStateOf(false) }

    var mergingSource by remember { mutableStateOf<TagWithCount?>(null) }
    var mergeConfirmPair by remember { mutableStateOf<Pair<TagWithCount, TagWithCount>?>(null) }
    var conflictPair by remember { mutableStateOf<Pair<TagWithCount, TagWithCount>?>(null) }
    var deletingTag by remember { mutableStateOf<TagWithCount?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is TagActionEvent.Message -> onShowMessage(event.messageRes)
                TagActionEvent.RenameSucceeded -> {
                    renamingTag = null
                    renameInvalid = false
                }
                TagActionEvent.RenameInvalid -> {
                    renameInvalid = true
                }
                is TagActionEvent.RenameConflict -> {
                    renamingTag = null
                    renameInvalid = false
                    conflictPair = event.source to event.target
                }
            }
        }
    }

    val activeRename = renamingTag
    if (activeRename != null) {
        AlertDialog(
            onDismissRequest = {
                renamingTag = null
                renameInvalid = false
            },
            title = { Text(stringResource(R.string.tags_rename_title)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = renameInput,
                        onValueChange = {
                            renameInput = it
                            renameInvalid = false
                        },
                        label = { Text(stringResource(R.string.tags_rename_label)) },
                        singleLine = true,
                        isError = renameInvalid,
                        supportingText = if (renameInvalid) {
                            { Text(stringResource(R.string.tags_rename_invalid)) }
                        } else {
                            null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tags_rename_input"),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.renameTag(activeRename, renameInput) },
                    modifier = Modifier.testTag("tags_rename_confirm"),
                ) {
                    Text(stringResource(R.string.tags_rename_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        renamingTag = null
                        renameInvalid = false
                    },
                    modifier = Modifier.testTag("tags_rename_cancel"),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    val activeConflict = conflictPair
    if (activeConflict != null) {
        val (source, target) = activeConflict
        AlertDialog(
            onDismissRequest = { conflictPair = null },
            title = { Text(stringResource(R.string.tags_conflict_title)) },
            text = {
                Text(stringResource(R.string.tags_conflict_message, target.name, source.name))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        conflictPair = null
                        viewModel.mergeTags(source.id, target.id)
                    },
                    modifier = Modifier.testTag("tags_conflict_merge_confirm"),
                ) {
                    Text(stringResource(R.string.tags_merge_confirm_button))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { conflictPair = null },
                    modifier = Modifier.testTag("tags_conflict_merge_cancel"),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    val activeMergeSource = mergingSource
    if (activeMergeSource != null) {
        val candidates = remember(state.tags, activeMergeSource.id) {
            state.tags.filter { it.id != activeMergeSource.id }.sortedBy { it.normalizedName }
        }
        AlertDialog(
            onDismissRequest = { mergingSource = null },
            title = { Text(stringResource(R.string.tags_merge_title, activeMergeSource.name)) },
            text = {
                if (candidates.isEmpty()) {
                    Text(stringResource(R.string.tags_merge_no_targets))
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        for (candidate in candidates) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable(role = Role.Button) {
                                        mergingSource = null
                                        mergeConfirmPair = activeMergeSource to candidate
                                    }
                                    .padding(horizontal = 4.dp, vertical = 10.dp)
                                    .testTag("tags_merge_target_${candidate.normalizedName}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "#${candidate.name}",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                )
                                Text(
                                    text = pluralStringResource(
                                        R.plurals.calendar_day_entry_count,
                                        candidate.entryCount,
                                        candidate.entryCount,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { mergingSource = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    val activeMergeConfirm = mergeConfirmPair
    if (activeMergeConfirm != null) {
        val (source, target) = activeMergeConfirm
        AlertDialog(
            onDismissRequest = { mergeConfirmPair = null },
            title = { Text(stringResource(R.string.tags_merge_confirm_title)) },
            text = {
                Text(stringResource(R.string.tags_merge_confirm_message, source.name, target.name))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        mergeConfirmPair = null
                        viewModel.mergeTags(source.id, target.id)
                    },
                    modifier = Modifier.testTag("tags_merge_confirm_button"),
                ) {
                    Text(stringResource(R.string.tags_merge_confirm_button))
                }
            },
            dismissButton = {
                TextButton(onClick = { mergeConfirmPair = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    val activeDelete = deletingTag
    if (activeDelete != null) {
        AlertDialog(
            onDismissRequest = { deletingTag = null },
            title = { Text(stringResource(R.string.tags_delete_title, activeDelete.name)) },
            text = {
                Text(
                    pluralStringResource(
                        R.plurals.tags_delete_message,
                        activeDelete.entryCount,
                        activeDelete.entryCount,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deletingTag = null
                        viewModel.deleteTag(activeDelete.id)
                    },
                    modifier = Modifier.testTag("tags_delete_confirm_button"),
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingTag = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tags_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("tags_back_button"),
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
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            when {
                state.isLoading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                state.tags.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .widthIn(max = 320.dp)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tag,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(40.dp),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.tags_empty_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.tags_empty_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 680.dp)
                            .padding(horizontal = 16.dp),
                    ) {
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp),
                        ) {
                            val options = listOf(
                                TagSort.NAME to stringResource(R.string.tags_sort_name),
                                TagSort.COUNT to stringResource(R.string.tags_sort_count),
                            )
                            options.forEachIndexed { index, (sort, label) ->
                                SegmentedButton(
                                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                                    selected = state.sort == sort,
                                    onClick = { viewModel.setSort(sort) },
                                    modifier = Modifier.testTag("tags_sort_${sort.name.lowercase()}"),
                                ) {
                                    Text(label, maxLines = 1)
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = LocalBrandAccents.current.pageSurface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                        ) {
                            LazyColumn(
                                contentPadding = PaddingValues(vertical = 4.dp),
                                modifier = Modifier.testTag("tags_list"),
                            ) {
                                itemsIndexed(
                                    items = state.tags,
                                    key = { _, tag -> tag.id },
                                ) { index, tag ->
                                    TagManagementRow(
                                        tag = tag,
                                        canMerge = state.tags.size > 1,
                                        onClick = { onTagClick(tag.name) },
                                        onRename = {
                                            renamingTag = tag
                                            renameInput = tag.name
                                            renameInvalid = false
                                        },
                                        onMerge = { mergingSource = tag },
                                        onDelete = { deletingTag = tag },
                                    )
                                    if (index < state.tags.lastIndex) {
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant,
                                            modifier = Modifier.padding(start = 52.dp),
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun TagManagementRow(
    tag: TagWithCount,
    canMerge: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onMerge: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
            .testTag("tag_row_${tag.normalizedName}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Tag,
            contentDescription = null,
            tint = LocalBrandAccents.current.accentText,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = tag.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pluralStringResource(
                    R.plurals.calendar_day_entry_count,
                    tag.entryCount,
                    tag.entryCount,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier.testTag("tag_actions_${tag.normalizedName}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.tags_more_actions_cd, tag.name),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.tags_action_rename)) },
                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onRename()
                    },
                    modifier = Modifier.testTag("tag_menu_rename_${tag.normalizedName}"),
                )
                if (canMerge) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.tags_action_merge)) },
                        leadingIcon = { Icon(Icons.Outlined.MergeType, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onMerge()
                        },
                        modifier = Modifier.testTag("tag_menu_merge_${tag.normalizedName}"),
                    )
                }
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.tags_action_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onDelete()
                    },
                    modifier = Modifier.testTag("tag_menu_delete_${tag.normalizedName}"),
                )
            }
        }
    }
}
