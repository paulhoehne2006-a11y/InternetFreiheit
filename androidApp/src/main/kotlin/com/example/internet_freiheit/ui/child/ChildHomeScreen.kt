package com.example.internet_freiheit.ui.child

import com.example.internet_freiheit.ui.common.UiMessageEffect
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.remember
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.AccessDecision
import com.example.internet_freiheit.domain.model.BlockReason
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.RewardPolicy
import com.example.internet_freiheit.domain.model.TaskDayStatus
import com.example.internet_freiheit.domain.model.TaskKind
import com.example.internet_freiheit.domain.model.TaskStreak
import com.example.internet_freiheit.domain.model.TimeWindow
import com.example.internet_freiheit.domain.usecase.AppTodayStatus
import com.example.internet_freiheit.domain.usecase.RedeemSpecialAllowanceUseCase
import com.example.internet_freiheit.ui.auth.lock.PinUnlockRoute
import com.example.internet_freiheit.ui.common.durationText
import com.example.internet_freiheit.ui.common.formatClockTime
import com.example.internet_freiheit.ui.common.formatMinuteOfDay
import com.example.internet_freiheit.ui.common.icon
import com.example.internet_freiheit.ui.common.taskKindText
import com.example.internet_freiheit.ui.common.taskTimeText
import com.example.internet_freiheit.ui.components.AppIcon
import com.example.internet_freiheit.ui.components.SectionCard
import com.example.internet_freiheit.ui.theme.InternetFreiheitTheme
import com.example.internet_freiheit.ui.theme.InternetFreiheitThemeExtras
import com.example.internet_freiheit.ui.common.reportsUserActivity

@Composable
fun ChildHomeRoute(
    onOpenParentArea: () -> Unit,
    viewModel: ChildHomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pinRequest by viewModel.pinRequest.collectAsStateWithLifecycle()
    val isChoosingDuration by viewModel.isChoosingAllowanceDuration.collectAsStateWithLifecycle()
    val message by viewModel.messages.current.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    UiMessageEffect(message, snackbarHostState, viewModel.messages::shown)

    ChildHomeScreen(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onOpenParentArea = onOpenParentArea,
        onReportTaskDone = viewModel::reportTaskDone,
        onConfirmTaskNow = viewModel::requestTaskConfirmation,
        onRequestSpecialAllowance = viewModel::startSpecialAllowance,
        onRedeemReward = viewModel::redeem,
        onRetry = viewModel::retry,
    )
    if (isChoosingDuration) {
        AllowanceDurationDialog(
            onChoose = viewModel::chooseAllowanceDuration,
            onDismiss = viewModel::cancelSpecialAllowance,
        )
    }
    pinRequest?.let { request ->
        Dialog(
            onDismissRequest = viewModel::closePin,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(Modifier.fillMaxSize().reportsUserActivity(), color = MaterialTheme.colorScheme.background) {
                PinUnlockRoute(
                    controller = request.controller,
                    onUnlocked = viewModel::onPinAccepted,
                    onRecoveryVerified = viewModel::closePin,
                    showRecoveryOption = false,
                    onCancel = viewModel::closePin,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChildHomeScreen(
    uiState: ChildHomeUiState,
    onOpenParentArea: () -> Unit,
    onReportTaskDone: (TaskDayStatus) -> Unit,
    onConfirmTaskNow: (TaskDayStatus) -> Unit,
    onRequestSpecialAllowance: () -> Unit,
    onRedeemReward: (Int) -> Unit,
    onRetry: () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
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
                val loading = stringResource(R.string.child_loading)
                CircularProgressIndicator(
                    Modifier
                        .padding(top = 48.dp)
                        .semantics { contentDescription = loading },
                )
                return@Box
            }
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (uiState.loadFailed) item(key = "load_failed") { LoadFailedCard(uiState.isRetrying, onRetry) }
                val allowanceEnd = uiState.specialAllowanceEndsAtMillis
                if (allowanceEnd != null) item { SpecialAllowanceCard(allowanceEnd) }
                when {
                    uiState.loadFailed -> Unit
                    uiState.modes.isNotEmpty() -> items(uiState.modes, key = { it.mode }) { ModeCard(it) }
                    uiState.openRequiredTasks > 0 -> item { TasksPendingCard(uiState.openRequiredTasks) }
                    allowanceEnd == null -> item { FreeCard(someAppsBlocked = uiState.blockedApps.isNotEmpty()) }
                }
                if (uiState.tasks.isNotEmpty()) {
                    item { SectionTitle(stringResource(R.string.child_section_tasks)) }
                    item { TasksCard(uiState.tasks, uiState.busyTaskIds, onReportTaskDone, onConfirmTaskNow) }
                }
                if (uiState.hasTasks || uiState.rewardBalanceMinutes > 0) {
                    item { SectionTitle(stringResource(R.string.child_section_rewards)) }
                    item { RewardsCard(uiState.streak, uiState.rewardBalanceMinutes, uiState.isRedeeming, onRedeemReward) }
                }
                if (!uiState.isDeviceLocked && !uiState.loadFailed) {
                    // A used-up limit moves the app to the blocked list, so "no limits" would be wrong then.
                    if (uiState.restrictedApps.isNotEmpty() || uiState.blockedApps.isEmpty()) {
                        item { SectionTitle(stringResource(R.string.child_section_time)) }
                    }
                    if (uiState.restrictedApps.isEmpty() && uiState.blockedApps.isEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.child_no_limits),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    } else if (uiState.restrictedApps.isNotEmpty()) {
                        appStatusItems("restricted", uiState.restrictedApps) { restrictedText(it) }
                    }
                    if (uiState.blockedApps.isNotEmpty()) {
                        item { SectionTitle(stringResource(R.string.child_section_blocked)) }
                        appStatusItems("blocked", uiState.blockedApps) { blockedText(it) }
                    }
                }
                if (uiState.canRequestSpecialAllowance) {
                    item {
                        OutlinedButton(
                            onClick = onRequestSpecialAllowance,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                        ) {
                            Icon(Icons.Outlined.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.special_allowance_action))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadFailedCard(isRetrying: Boolean, onRetry: () -> Unit) {
    SectionCard(
        icon = Icons.Outlined.ErrorOutline,
        title = stringResource(R.string.child_load_failed_title),
        subtitle = stringResource(R.string.child_load_failed_body),
        iconContainerColor = MaterialTheme.colorScheme.errorContainer,
        iconContentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        FilledTonalButton(
            onClick = onRetry,
            enabled = !isRetrying,
            modifier = Modifier.align(Alignment.End),
        ) {
            if (isRetrying) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.size(8.dp))
            }
            Text(stringResource(R.string.action_retry))
        }
    }
}

@Composable
private fun TasksPendingCard(openCount: Int) {
    val colors = InternetFreiheitThemeExtras.statusColors
    SectionCard(
        icon = Icons.Outlined.TaskAlt,
        title = stringResource(R.string.block_title_tasks),
        subtitle = pluralStringResource(R.plurals.block_body_tasks, openCount, openCount),
        iconContainerColor = colors.limitedContainer,
        iconContentColor = colors.onLimitedContainer,
    )
}

@Composable
private fun FreeCard(someAppsBlocked: Boolean) {
    val colors = InternetFreiheitThemeExtras.statusColors
    SectionCard(
        // With single apps blocked, "all free" would contradict the list of blocked apps below.
        icon = if (someAppsBlocked) Icons.Outlined.Lock else Icons.Outlined.CheckCircle,
        title = stringResource(if (someAppsBlocked) R.string.child_no_mode_title else R.string.child_free_title),
        subtitle = stringResource(if (someAppsBlocked) R.string.child_no_mode_body else R.string.child_free_body),
        iconContainerColor = if (someAppsBlocked) colors.limitedContainer else colors.allowedContainer,
        iconContentColor = if (someAppsBlocked) colors.onLimitedContainer else colors.onAllowedContainer,
    )
}

@Composable
private fun SpecialAllowanceCard(endsAtMillis: Long) {
    val colors = InternetFreiheitThemeExtras.statusColors
    SectionCard(
        icon = Icons.Outlined.LockOpen,
        title = stringResource(R.string.special_allowance_active_title),
        subtitle = stringResource(R.string.special_allowance_active_until, formatClockTime(endsAtMillis)),
        iconContainerColor = colors.allowedContainer,
        iconContentColor = colors.onAllowedContainer,
    )
}

@Composable
private fun TasksCard(
    tasks: List<TaskDayStatus>,
    busyTaskIds: Set<Long>,
    onReportDone: (TaskDayStatus) -> Unit,
    onConfirmNow: (TaskDayStatus) -> Unit,
) {
    val colors = InternetFreiheitThemeExtras.statusColors
    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(vertical = 8.dp)) {
            tasks.forEach { status ->
                val statusText = stringResource(
                    when {
                        status.isDone -> R.string.child_task_confirmed
                        status.isRequested -> R.string.child_task_requested
                        else -> R.string.child_task_open
                    },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (status.isDone) Icons.Outlined.TaskAlt else Icons.Outlined.RadioButtonUnchecked,
                        contentDescription = statusText,
                        tint = if (status.isDone) colors.allowed else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = status.task.title,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = listOfNotNull(taskKindText(status.task), taskTimeText(status.task.window)).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    if (status.isDone) {
                        Text(
                            text = stringResource(R.string.child_task_confirmed),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (status.isRequested) {
                        Text(
                            text = stringResource(R.string.child_task_requested),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        val doneLabel = stringResource(R.string.child_task_report_done_for, status.task.title)
                        FilledTonalButton(
                            onClick = { onReportDone(status) },
                            enabled = status.task.id !in busyTaskIds,
                            modifier = Modifier.semantics { contentDescription = doneLabel },
                        ) {
                            Text(stringResource(R.string.child_task_report_done))
                        }
                    }
                }
                if (status.isRequested && !status.isDone) {
                    // Below the title, so a long label never squeezes the task name.
                    val confirmLabel = stringResource(R.string.child_task_confirm_now_for, status.task.title)
                    TextButton(
                        onClick = { onConfirmNow(status) },
                        modifier = Modifier
                            .align(Alignment.End)
                            .padding(end = 8.dp)
                            .semantics { contentDescription = confirmLabel },
                    ) {
                        Text(stringResource(R.string.child_task_confirm_now))
                    }
                }
            }
            if (tasks.any { it.task.kind == TaskKind.REQUIRED && !it.isDone }) {
                Text(
                    text = stringResource(R.string.child_tasks_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** Task streak and the reward account with redeem buttons. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RewardsCard(streak: TaskStreak, balanceMinutes: Int, isRedeeming: Boolean, onRedeem: (Int) -> Unit) {
    val colors = InternetFreiheitThemeExtras.statusColors
    val streakText = when {
        streak.bonusMinutesToday > 0 -> stringResource(R.string.child_streak_bonus_active, streak.bonusMinutesToday)
        else -> pluralStringResource(
            R.plurals.child_streak_until_bonus,
            (RewardPolicy.STREAK_DAYS_FOR_BONUS - streak.days).coerceAtLeast(1),
            (RewardPolicy.STREAK_DAYS_FOR_BONUS - streak.days).coerceAtLeast(1),
            RewardPolicy.STREAK_BONUS_MINUTES,
        )
    }
    SectionCard(
        icon = Icons.Outlined.LocalFireDepartment,
        title = pluralStringResource(R.plurals.child_streak_title, streak.days, streak.days),
        subtitle = streakText,
        iconContainerColor = if (streak.bonusMinutesToday > 0) colors.allowedContainer else MaterialTheme.colorScheme.secondaryContainer,
        iconContentColor = if (streak.bonusMinutesToday > 0) colors.onAllowedContainer else MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = stringResource(R.string.child_reward_balance, balanceMinutes),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(R.string.child_reward_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val smallest = RewardPolicy.REDEEM_OPTIONS_MINUTES.min()
        if (balanceMinutes < smallest) {
            // Explains why the buttons below are greyed out.
            Text(
                text = stringResource(R.string.block_reward_too_little, smallest, smallest - balanceMinutes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Wraps onto further lines with large fonts or on narrow screens instead of squeezing the buttons.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            RewardPolicy.REDEEM_OPTIONS_MINUTES.forEach { minutes ->
                FilledTonalButton(onClick = { onRedeem(minutes) }, enabled = balanceMinutes >= minutes && !isRedeeming) {
                    Text(stringResource(R.string.child_reward_redeem, minutes))
                }
            }
        }
    }
}

@Composable
private fun AllowanceDurationDialog(onChoose: (Long) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.reportsUserActivity(),
        icon = { Icon(Icons.Outlined.LockOpen, contentDescription = null) },
        title = { Text(stringResource(R.string.special_allowance_action)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.special_allowance_choose_body))
                RedeemSpecialAllowanceUseCase.ALLOWED_DURATIONS.forEach { duration ->
                    OutlinedButton(onClick = { onChoose(duration) }, modifier = Modifier.fillMaxWidth()) {
                        Text(durationText(duration))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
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
        modifier = Modifier
            .padding(top = 8.dp, start = 4.dp)
            .semantics { heading() },
    )
}

private fun LazyListScope.appStatusItems(
    keyPrefix: String,
    apps: List<AppTodayStatus>,
    detail: @Composable (AppTodayStatus) -> String,
) {
    items(
        items = apps,
        key = { "$keyPrefix:${it.packageName}" },
        contentType = { "app_status_row" },
    ) { app ->
        AppStatusRow(app = app, detail = detail(app))
    }
}

@Composable
private fun AppStatusRow(app: AppTodayStatus, detail: String) {
    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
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
                text = detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
    is BlockReason.CategoryLimitReached -> stringResource(R.string.child_reason_category_limit)
    is BlockReason.LearningMode -> stringResource(R.string.child_reason_learning)
    is BlockReason.Bedtime -> stringResource(R.string.child_reason_bedtime)
    is BlockReason.Punishment -> stringResource(R.string.child_reason_punishment)
    is BlockReason.TasksOpen -> stringResource(R.string.child_reason_tasks)
    is BlockReason.ScreenBreak -> stringResource(R.string.child_reason_break)
    BlockReason.ClockChanged -> stringResource(R.string.child_reason_clock_changed)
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
            onReportTaskDone = {},
            onConfirmTaskNow = {},
            onRedeemReward = {},
            onRequestSpecialAllowance = {},
        )
    }
}
