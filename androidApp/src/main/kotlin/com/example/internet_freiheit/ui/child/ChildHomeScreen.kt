package com.example.internet_freiheit.ui.child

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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.AccessDecision
import com.example.internet_freiheit.domain.model.BlockReason
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.TimeWindow
import com.example.internet_freiheit.domain.usecase.AppTodayStatus
import com.example.internet_freiheit.ui.common.durationText
import com.example.internet_freiheit.ui.common.formatClockTime
import com.example.internet_freiheit.ui.common.formatMinuteOfDay
import com.example.internet_freiheit.ui.common.icon
import com.example.internet_freiheit.ui.components.AppIcon
import com.example.internet_freiheit.ui.components.SectionCard
import com.example.internet_freiheit.ui.theme.InternetFreiheitTheme
import com.example.internet_freiheit.ui.theme.InternetFreiheitThemeExtras

@Composable
fun ChildHomeRoute(
    onOpenParentArea: () -> Unit,
    viewModel: ChildHomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    ChildHomeScreen(uiState = uiState, onOpenParentArea = onOpenParentArea)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChildHomeScreen(
    uiState: ChildHomeUiState,
    onOpenParentArea: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    TextButton(onClick = onOpenParentArea) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.child_parent_area))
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
            if (uiState.isLoading) {
                CircularProgressIndicator(Modifier.padding(top = 48.dp))
                return@Box
            }
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (uiState.modes.isEmpty()) {
                    item { FreeCard() }
                } else {
                    items(uiState.modes, key = { it.mode }) { ModeCard(it) }
                }
                if (!uiState.isDeviceLocked) {
                    item { SectionTitle(stringResource(R.string.child_section_time)) }
                    if (uiState.restrictedApps.isEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.child_no_limits),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    } else {
                        item { AppListCard(uiState.restrictedApps) { restrictedText(it) } }
                    }
                    if (uiState.blockedApps.isNotEmpty()) {
                        item { SectionTitle(stringResource(R.string.child_section_blocked)) }
                        item { AppListCard(uiState.blockedApps) { blockedText(it) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun FreeCard() {
    val colors = InternetFreiheitThemeExtras.statusColors
    SectionCard(
        icon = Icons.Outlined.CheckCircle,
        title = stringResource(R.string.child_free_title),
        subtitle = stringResource(R.string.child_free_body),
        iconContainerColor = colors.allowedContainer,
        iconContentColor = colors.onAllowedContainer,
    )
}

@Composable
private fun ModeCard(mode: ChildModeUi) {
    val colors = InternetFreiheitThemeExtras.statusColors
    SectionCard(
        icon = mode.mode.icon(),
        title = modeTitle(mode),
        subtitle = stringResource(
            when (mode.mode) {
                QuickMode.LEARNING -> R.string.block_body_learning
                QuickMode.BEDTIME -> R.string.block_body_bedtime
                QuickMode.PUNISHMENT -> R.string.block_body_punishment
            },
        ),
        iconContainerColor = colors.blockedContainer,
        iconContentColor = colors.onBlockedContainer,
    )
}

@Composable
private fun modeTitle(mode: ChildModeUi): String {
    val end = mode.endsAtMillis?.let(::formatClockTime) ?: mode.scheduledEndMinuteOfDay?.let(::formatMinuteOfDay)
    return when (mode.mode) {
        QuickMode.LEARNING -> if (end != null) stringResource(R.string.block_title_learning_until, end) else stringResource(R.string.block_title_learning)
        QuickMode.BEDTIME -> if (end != null) stringResource(R.string.block_title_bedtime_until, end) else stringResource(R.string.block_title_bedtime)
        QuickMode.PUNISHMENT -> if (end != null) stringResource(R.string.block_title_punishment_until, end) else stringResource(R.string.block_title_punishment)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp, start = 4.dp),
    )
}

@Composable
private fun AppListCard(apps: List<AppTodayStatus>, detail: @Composable (AppTodayStatus) -> String) {
    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp),
        ) {
            apps.forEach { app ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(app.packageName, size = 36.dp)
                    Spacer(Modifier.size(14.dp))
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.size(12.dp))
                    Text(
                        text = detail(app),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun restrictedText(app: AppTodayStatus): String {
    val remaining = app.remainingTodayMillis
    val windowEnd = app.todayWindow?.endMinuteOfDay?.let(::formatMinuteOfDay)
    return when {
        remaining != null && windowEnd != null -> stringResource(R.string.child_time_left_until, durationText(remaining), windowEnd)
        remaining != null -> stringResource(R.string.child_time_left, durationText(remaining))
        windowEnd != null -> stringResource(R.string.child_allowed_until, windowEnd)
        else -> ""
    }
}

@Composable
private fun blockedText(app: AppTodayStatus): String = when (val reason = (app.decision as? AccessDecision.Blocked)?.reason) {
    is BlockReason.OutsideTimeWindow -> stringResource(
        R.string.child_reason_window,
        formatMinuteOfDay(reason.window.startMinuteOfDay),
        formatMinuteOfDay(reason.window.endMinuteOfDay),
    )
    BlockReason.NotAllowedToday -> stringResource(R.string.child_reason_not_today)
    is BlockReason.DailyLimitReached -> stringResource(R.string.child_reason_limit)
    is BlockReason.LearningMode -> stringResource(R.string.child_reason_learning)
    is BlockReason.Bedtime -> stringResource(R.string.child_reason_bedtime)
    is BlockReason.Punishment -> stringResource(R.string.child_reason_punishment)
    is BlockReason.TasksOpen -> stringResource(R.string.child_reason_tasks)
    BlockReason.AppBlocked, null -> stringResource(R.string.child_reason_blocked)
}

@Preview
@Composable
private fun ChildHomePreview() {
    InternetFreiheitTheme {
        ChildHomeScreen(
            uiState = ChildHomeUiState(
                isLoading = false,
                modes = listOf(ChildModeUi(QuickMode.LEARNING, endsAtMillis = 0L, scheduledEndMinuteOfDay = null)),
                restrictedApps = listOf(
                    AppTodayStatus("com.game", "Spiel", AccessDecision.Allowed, 40 * 60_000L, null),
                    AppTodayStatus("com.video", "Videos", AccessDecision.Allowed, null, TimeWindow.of(15, 0, 18, 0)),
                ),
                blockedApps = listOf(
                    AppTodayStatus("com.social", "Social", AccessDecision.Blocked(BlockReason.LearningMode(null)), null, null),
                ),
            ),
            onOpenParentArea = {},
        )
    }
}
