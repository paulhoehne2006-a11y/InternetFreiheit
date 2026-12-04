package com.example.internet_freiheit.ui.parent.apps

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.PublicOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.ui.common.LocalSnackbarHostState
import com.example.internet_freiheit.ui.common.UiMessageEffect
import com.example.internet_freiheit.ui.common.labelRes
import com.example.internet_freiheit.ui.common.usageText
import com.example.internet_freiheit.ui.components.AppIcon
import com.example.internet_freiheit.ui.common.reportsUserActivity

private val BULK_LIMIT_PRESETS: List<Int?> = listOf(null, 30, 45, 60, 90, 120)

@Composable
fun AppListTab(
    onOpenApp: (String) -> Unit,
    viewModel: AppListViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.messages.current.collectAsStateWithLifecycle()
    UiMessageEffect(message, LocalSnackbarHostState.current, viewModel.messages::shown)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh(forceRefresh = false) }
    AppListScreen(
        uiState = uiState,
        onQueryChange = viewModel::onQueryChange,
        onFilterChange = viewModel::onFilterChange,
        onSortChange = viewModel::onSortChange,
        onCategoryChange = viewModel::onCategoryChange,
        onToggleSelection = viewModel::toggleSelection,
        onClearSelection = viewModel::clearSelection,
        onBulkBlock = viewModel::bulkBlock,
        onBulkAllow = viewModel::bulkAllow,
        onBulkSetDailyLimit = viewModel::bulkSetDailyLimit,
        onBulkSetInternetBlocked = viewModel::bulkSetInternetBlocked,
        onOpenApp = onOpenApp,
        onRetry = { viewModel.refresh(forceRefresh = true) },
    )
}

@Composable
fun AppListScreen(
    uiState: AppListUiState,
    onQueryChange: (String) -> Unit,
    onFilterChange: (AppFilter) -> Unit,
    onOpenApp: (String) -> Unit,
    onRetry: () -> Unit = {},
    onSortChange: (AppSort) -> Unit = {},
    onCategoryChange: (AppCategory?) -> Unit = {},
    onToggleSelection: (String) -> Unit = {},
    onClearSelection: () -> Unit = {},
    onBulkBlock: () -> Unit = {},
    onBulkAllow: () -> Unit = {},
    onBulkSetDailyLimit: (Int?) -> Unit = {},
    onBulkSetInternetBlocked: (Boolean) -> Unit = {},
) {
    var selectionModeRequested by remember { mutableStateOf(false) }
    var showBulkLimitDialog by remember { mutableStateOf(false) }
    val inSelectionMode = selectionModeRequested || uiState.selectedPackages.isNotEmpty()

    // Exit explicit selection mode automatically once a bulk action clears the selection.
    var hadSelection by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.selectedPackages) {
        if (uiState.selectedPackages.isNotEmpty()) {
            hadSelection = true
        } else if (hadSelection) {
            hadSelection = false
            selectionModeRequested = false
        }
    }

    val exitSelectionMode = {
        selectionModeRequested = false
        hadSelection = false
        onClearSelection()
    }
    BackHandler(enabled = inSelectionMode, onBack = exitSelectionMode)

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = uiState.query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.apps_search_hint)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (uiState.query.isNotEmpty()) {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(Icons.Outlined.Clear, contentDescription = stringResource(R.string.apps_search_clear))
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.extraLarge,
                )
                IconButton(
                    onClick = {
                        if (inSelectionMode) {
                            exitSelectionMode()
                        } else {
                            selectionModeRequested = true
                        }
                    },
                ) {
                    Icon(
                        imageVector = if (inSelectionMode) Icons.Outlined.Close else Icons.Outlined.Checklist,
                        contentDescription = stringResource(
                            if (inSelectionMode) R.string.action_cancel else R.string.apps_select_mode,
                        ),
                    )
                }
                IconButton(onClick = onRetry) {
                    Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.apps_refresh))
                }
            }
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppFilter.entries.forEach { filter ->
                    val selected = filter == uiState.filter
                    FilterChip(
                        selected = selected,
                        onClick = { onFilterChange(filter) },
                        label = { Text(stringResource(filter.labelRes())) },
                        leadingIcon = if (selected) {
                            {
                                Icon(
                                    Icons.Outlined.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
            }
            SortAndCategoryRow(
                sort = uiState.sort,
                selectedCategory = uiState.selectedCategory,
                onSortChange = onSortChange,
                onCategoryChange = onCategoryChange,
            )
            AnimatedVisibility(visible = inSelectionMode) {
                BulkActionBar(
                    selectedCount = uiState.selectedPackages.size,
                    onBlock = onBulkBlock,
                    onAllow = onBulkAllow,
                    onOpenLimitDialog = { showBulkLimitDialog = true },
                    onBlockInternet = { onBulkSetInternetBlocked(true) },
                    onAllowInternet = { onBulkSetInternetBlocked(false) },
                    onCancel = exitSelectionMode,
                )
            }
            when {
                uiState.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                uiState.loadFailed -> Column(Modifier.padding(24.dp)) {
                    Text(
                        text = stringResource(R.string.apps_load_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
                }
                uiState.items.isEmpty() -> Text(
                    text = stringResource(R.string.apps_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
                else -> LazyColumn(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(uiState.items, key = { it.packageName }) { item ->
                        val selected = item.packageName in uiState.selectedPackages
                        AppRow(
                            item = item,
                            inSelectionMode = inSelectionMode,
                            isSelected = selected,
                            onClick = {
                                if (inSelectionMode) {
                                    onToggleSelection(item.packageName)
                                } else {
                                    onOpenApp(item.packageName)
                                }
                            },
                            onLongClick = { onToggleSelection(item.packageName) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }

    if (showBulkLimitDialog) {
        BulkDailyLimitDialog(
            onSelect = { minutes ->
                showBulkLimitDialog = false
                onBulkSetDailyLimit(minutes)
            },
            onDismiss = { showBulkLimitDialog = false },
        )
    }
}

@Composable
private fun SortAndCategoryRow(
    sort: AppSort,
    selectedCategory: AppCategory?,
    onSortChange: (AppSort) -> Unit,
    onCategoryChange: (AppCategory?) -> Unit,
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var categoryMenuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box {
            AssistChip(
                onClick = { sortMenuExpanded = true },
                label = { Text(stringResource(R.string.apps_sort_label, stringResource(sort.labelRes()))) },
                leadingIcon = {
                    Icon(
                        Icons.AutoMirrored.Outlined.Sort,
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                    )
                },
            )
            DropdownMenu(expanded = sortMenuExpanded, onDismissRequest = { sortMenuExpanded = false }) {
                AppSort.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(stringResource(option.labelRes())) },
                        trailingIcon = if (option == sort) {
                            { Icon(Icons.Outlined.Check, contentDescription = null) }
                        } else {
                            null
                        },
                        onClick = {
                            sortMenuExpanded = false
                            onSortChange(option)
                        },
                    )
                }
            }
        }
        Box {
            FilterChip(
                selected = selectedCategory != null,
                onClick = { categoryMenuExpanded = true },
                label = {
                    Text(
                        if (selectedCategory != null) {
                            stringResource(selectedCategory.labelRes())
                        } else {
                            stringResource(R.string.apps_category_filter)
                        },
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (selectedCategory != null) Icons.Outlined.Check else Icons.Outlined.Category,
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                    )
                },
            )
            DropdownMenu(expanded = categoryMenuExpanded, onDismissRequest = { categoryMenuExpanded = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.apps_category_all)) },
                    trailingIcon = if (selectedCategory == null) {
                        { Icon(Icons.Outlined.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = {
                        categoryMenuExpanded = false
                        onCategoryChange(null)
                    },
                )
                AppCategory.entries.forEach { category ->
                    DropdownMenuItem(
                        text = { Text(stringResource(category.labelRes())) },
                        trailingIcon = if (category == selectedCategory) {
                            { Icon(Icons.Outlined.Check, contentDescription = null) }
                        } else {
                            null
                        },
                        onClick = {
                            categoryMenuExpanded = false
                            onCategoryChange(category)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BulkActionBar(
    selectedCount: Int,
    onBlock: () -> Unit,
    onAllow: () -> Unit,
    onOpenLimitDialog: () -> Unit,
    onBlockInternet: () -> Unit,
    onAllowInternet: () -> Unit,
    onCancel: () -> Unit,
) {
    val hasSelection = selectedCount > 0
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (hasSelection) {
                        pluralStringResource(R.plurals.apps_selected_count, selectedCount, selectedCount)
                    } else {
                        stringResource(R.string.apps_select_hint)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(onClick = onBlock, enabled = hasSelection) {
                    Icon(Icons.Outlined.Block, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.apps_bulk_block))
                }
                FilledTonalButton(onClick = onAllow, enabled = hasSelection) {
                    Icon(Icons.Outlined.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.apps_bulk_allow))
                }
                FilledTonalButton(onClick = onOpenLimitDialog, enabled = hasSelection) {
                    Icon(Icons.Outlined.HourglassBottom, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.apps_bulk_limit))
                }
                FilledTonalButton(onClick = onBlockInternet, enabled = hasSelection) {
                    Icon(Icons.Outlined.PublicOff, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.apps_bulk_internet_off))
                }
                FilledTonalButton(onClick = onAllowInternet, enabled = hasSelection) {
                    Icon(Icons.Outlined.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.apps_bulk_internet_on))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BulkDailyLimitDialog(
    onSelect: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.reportsUserActivity(),
        icon = { Icon(Icons.Outlined.HourglassBottom, contentDescription = null) },
        title = { Text(stringResource(R.string.apps_bulk_limit_dialog_title)) },
        text = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BULK_LIMIT_PRESETS.forEach { preset ->
                    FilterChip(
                        selected = false,
                        onClick = { onSelect(preset) },
                        label = {
                            Text(
                                if (preset != null) {
                                    stringResource(R.string.duration_minutes, preset)
                                } else {
                                    stringResource(R.string.protection_category_budget_off)
                                },
                            )
                        },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppRow(
    item: AppListItemUi,
    inSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    ElevatedCard(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = if (item.isEssential) {
                    null
                } else {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongClick()
                    }
                },
            ),
        shape = MaterialTheme.shapes.large,
        colors = if (isSelected) {
            CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
            )
        } else {
            CardDefaults.elevatedCardColors()
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (inSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = if (item.isEssential) null else { _ -> onClick() },
                    enabled = !item.isEssential,
                )
                Spacer(Modifier.size(6.dp))
            }
            AppIcon(item.packageName)
            Spacer(Modifier.size(14.dp))
            Column(Modifier.weight(1f)) {
                Text(item.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val category = stringResource(item.category.labelRes())
                val usage = if (item.usedTodayMillis > 0) " · " + usageText(item.usedTodayMillis) else ""
                Text(
                    text = category + usage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.internetBlocked) {
                Icon(
                    Icons.Outlined.PublicOff,
                    contentDescription = stringResource(R.string.app_internet_blocked),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(18.dp),
                )
            }
            AppStatusBadge(item.status)
        }
    }
}

@StringRes
private fun AppFilter.labelRes(): Int = when (this) {
    AppFilter.ALL -> R.string.apps_filter_all
    AppFilter.BLOCKED -> R.string.apps_filter_blocked
    AppFilter.LIMITED -> R.string.apps_filter_limited
    AppFilter.FREE -> R.string.apps_filter_free
    AppFilter.SYSTEM -> R.string.apps_filter_system
}

@StringRes
private fun AppSort.labelRes(): Int = when (this) {
    AppSort.NAME -> R.string.apps_sort_name
    AppSort.USAGE_TODAY -> R.string.apps_sort_usage
    AppSort.STATUS -> R.string.apps_sort_status
}
