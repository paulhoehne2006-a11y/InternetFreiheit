package com.example.internet_freiheit.ui.parent.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.AccessMode
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.AppRule
import com.example.internet_freiheit.domain.model.TimeWindow
import com.example.internet_freiheit.ui.common.UiMessageEffect
import com.example.internet_freiheit.ui.common.usageText
import com.example.internet_freiheit.ui.components.AppIcon
import com.example.internet_freiheit.ui.components.SectionCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailRoute(
    onBack: () -> Unit,
    viewModel: AppDetailViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.messages.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    UiMessageEffect(message, snackbarHostState, viewModel::onMessageShown)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = uiState.app?.label ?: uiState.packageName,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val rule = uiState.rule
            when {
                uiState.isLoading -> CircularProgressIndicator(Modifier.padding(32.dp))
                uiState.loadFailed -> Column(Modifier.padding(24.dp)) {
                    Text(
                        text = stringResource(R.string.app_detail_load_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = viewModel::retry) { Text(stringResource(R.string.action_retry)) }
                }
                uiState.app == null -> MissingAppEmptyState(packageName = uiState.packageName, onBack = onBack)
                rule == null -> CircularProgressIndicator(Modifier.padding(32.dp))
                else -> AppDetailContent(
                    uiState = uiState,
                    rule = rule,
                    actions = AppDetailActions(
                        onAccessModeChange = viewModel::setAccessMode,
                        onWeekdayWindowChange = viewModel::setWeekdayWindow,
                        onWeekendWindowChange = viewModel::setWeekendWindow,
                        onDailyLimitChange = viewModel::setDailyLimit,
                        onWeekendDailyLimitChange = viewModel::setWeekendDailyLimit,
                        onAlwaysAllowedChange = viewModel::setAlwaysAllowed,
                        onInternetBlockedChange = viewModel::setInternetBlocked,
                        onCategoryChange = viewModel::setCategory,
                    ),
                )
            }
        }
    }
}

@Composable
private fun MissingAppEmptyState(packageName: String, onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .widthIn(max = 760.dp)
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        SectionCard(
            icon = Icons.Outlined.Info,
            title = stringResource(R.string.app_detail_not_installed_title),
            subtitle = stringResource(R.string.app_detail_not_installed_body, packageName),
        ) {
            FilledTonalButton(onClick = onBack, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.action_back))
            }
        }
    }
}

class AppDetailActions(
    val onAccessModeChange: (AccessMode) -> Unit,
    val onWeekdayWindowChange: (TimeWindow?) -> Unit,
    val onWeekendWindowChange: (TimeWindow?) -> Unit,
    val onDailyLimitChange: (Int?) -> Unit,
    val onWeekendDailyLimitChange: (Int?) -> Unit,
    val onAlwaysAllowedChange: (Boolean) -> Unit,
    val onInternetBlockedChange: (Boolean) -> Unit,
    val onCategoryChange: (AppCategory) -> Unit,
)

@Composable
private fun AppDetailContent(uiState: AppDetailUiState, rule: AppRule, actions: AppDetailActions) {
    val isEssential = uiState.app?.isEssential == true
    LazyColumn(
        modifier = Modifier
            .widthIn(max = 760.dp)
            .fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { HeaderCard(uiState, rule, isEssential) }
        if (isEssential) {
            item {
                Text(
                    text = stringResource(R.string.app_detail_essential_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        } else {
            item { WhitelistCard(rule, actions.onAlwaysAllowedChange) }
            if (rule.alwaysAllowed) {
                // Access mode and limits have no effect on a whitelisted app, so they are not offered.
                item {
                    Text(
                        text = stringResource(R.string.app_detail_always_allowed_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            } else {
                item { AccessCard(rule, actions) }
                if (rule.accessMode != AccessMode.BLOCKED) {
                    item { DailyLimitCard(rule, actions.onDailyLimitChange, actions.onWeekendDailyLimitChange) }
                }
            }
            item { InternetCard(rule, uiState.blockAllInternet, actions.onInternetBlockedChange) }
            item { CategoryCard(rule, actions.onCategoryChange) }
        }
    }
}

@Composable
private fun HeaderCard(uiState: AppDetailUiState, rule: AppRule, isEssential: Boolean) {
    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(uiState.packageName, size = 56.dp)
            Spacer(Modifier.size(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = uiState.app?.label ?: uiState.packageName,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = uiState.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    text = stringResource(R.string.app_detail_used_today, usageText(uiState.usedTodayMillis)),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            AppStatusBadge(statusOf(rule, isEssential))
        }
    }
}
