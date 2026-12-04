package com.example.internet_freiheit.ui.parent.dashboard

import com.example.internet_freiheit.ui.common.UiMessageEffect
import com.example.internet_freiheit.ui.common.LocalSnackbarHostState
import com.example.internet_freiheit.ui.components.StatusBadge
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.GppGood
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.TimeWindow
import com.example.internet_freiheit.ui.common.formatClockTime
import com.example.internet_freiheit.ui.components.SectionCard
import com.example.internet_freiheit.ui.theme.InternetFreiheitThemeExtras
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun DashboardTab(
    onOpenProtection: () -> Unit,
    onOpenApp: (String) -> Unit,
    onOpenTasks: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.messages.current.collectAsStateWithLifecycle()
    UiMessageEffect(message, LocalSnackbarHostState.current, viewModel.messages::shown)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    DashboardScreen(
        uiState = uiState,
        onOpenProtection = onOpenProtection,
        onOpenApp = onOpenApp,
        onEndAllowance = viewModel::endAllowance,
        onConfirmClock = viewModel::confirmClock,
        onOpenTasks = onOpenTasks,
        onStartMode = viewModel::startMode,
        onStopMode = viewModel::stopMode,
        onExtendMode = viewModel::extendMode,
        onEndModeToday = viewModel::endModeToday,
        onScheduleChange = viewModel::setSchedule,
        onBlockAllInternetChange = viewModel::setBlockAllInternet,
        onHolidayModeChange = viewModel::setHolidayMode,
        onRetryLoad = viewModel::refresh,
    )
}

@Composable
fun DashboardScreen(
    uiState: DashboardUiState,
    onOpenProtection: () -> Unit,
    onOpenApp: (String) -> Unit,
    onEndAllowance: () -> Unit,
    onConfirmClock: () -> Unit,
    onOpenTasks: () -> Unit,
    onStartMode: (QuickMode, Long?) -> Unit,
    onStopMode: (QuickMode) -> Unit,
    onScheduleChange: (QuickMode, Boolean, TimeWindow) -> Unit,
    onBlockAllInternetChange: (Boolean) -> Unit,
    onExtendMode: (QuickMode, Long) -> Unit = { _, _ -> },
    onEndModeToday: (QuickMode) -> Unit = {},
    onHolidayModeChange: (Boolean) -> Unit = {},
    onRetryLoad: () -> Unit = {},
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (uiState.clockChanged) item { ClockChangedCard(onConfirmClock) }
            // Problems first; a calm confirmation only when there is nothing to fix.
            if (uiState.warnings.isEmpty()) {
                if (uiState.protectionStatus != null) item { ProtectionCompleteCard(onOpenProtection) }
            } else {
                items(uiState.warnings, key = { it.toString() }) { WarningCard(it, onOpenProtection) }
            }
            uiState.today.specialAllowanceEndsAtMillis?.let { endsAt ->
                item { SpecialAllowanceCard(endsAt, onEndAllowance) }
            }
            // Most frequent actions first: confirming tasks, then quick modes; reports below.
            item { SectionTitle(stringResource(R.string.dashboard_today)) }
            item { TasksSummaryCard(uiState.today, onOpenTasks) }
            item { HolidayModeCard(uiState.holidayMode, onHolidayModeChange) }
            item { SectionTitle(stringResource(R.string.dashboard_quick_modes)) }
            items(uiState.quickModes, key = { it.mode }) { mode ->
                QuickModeCard(mode, onStartMode, onStopMode, onScheduleChange, onExtendMode, onEndModeToday)
            }
            item { SectionTitle(stringResource(R.string.dashboard_usage)) }
            item {
                if (uiState.usageFailed) {
                    LoadFailedCard(onRetryLoad)
                } else {
                    UsageCard(uiState.usage, onOpenProtection, onOpenApp)
                }
            }
            item { SectionTitle(stringResource(R.string.weekly_report_title)) }
            item {
                val report = uiState.weeklyReport
                when {
                    report != null -> WeeklyReportCard(report, onOpenApp)
                    uiState.weeklyReportFailed -> LoadFailedCard(onRetryLoad)
                    else -> WeeklyReportLoadingCard()
                }
            }
            item { SectionTitle(stringResource(R.string.dashboard_internet)) }
            item { InternetCard(uiState, onBlockAllInternetChange) }
        }
    }
}

@Composable
private fun LoadFailedCard(onRetry: () -> Unit) {
    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(20.dp)) {
            Text(
                text = stringResource(R.string.dashboard_load_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
        }
    }
}

@Composable
private fun WeeklyReportLoadingCard() {
    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 112.dp)
                .padding(20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(modifier = Modifier.size(28.dp))
        }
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
private fun ProtectionCompleteCard(onOpenProtection: () -> Unit) {
    val colors = InternetFreiheitThemeExtras.statusColors
    SectionCard(
        icon = Icons.Outlined.GppGood,
        title = stringResource(R.string.dashboard_protection_complete),
        subtitle = stringResource(R.string.dashboard_protection_complete_body),
        iconContainerColor = colors.allowedContainer,
        iconContentColor = colors.onAllowedContainer,
        modifier = Modifier.clickable(role = Role.Button, onClick = onOpenProtection),
        trailing = { Icon(Icons.Outlined.ChevronRight, contentDescription = null) },
    )
}

@Composable
private fun ClockChangedCard(onConfirm: () -> Unit) {
    val colors = InternetFreiheitThemeExtras.statusColors
    val locale = LocalLocale.current.platformLocale
    val formattedDeviceTime = remember(locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale)
            .format(ZonedDateTime.now())
    }
    SectionCard(
        icon = Icons.Outlined.Schedule,
        title = stringResource(R.string.clock_changed_title),
        // Date and time, as a wrong date is just as much of a problem as a wrong hour.
        subtitle = stringResource(R.string.clock_changed_body, formattedDeviceTime),
        iconContainerColor = colors.blockedContainer,
        iconContentColor = colors.onBlockedContainer,
    ) {
        FilledTonalButton(onClick = onConfirm, modifier = Modifier.align(Alignment.End)) {
            Text(stringResource(R.string.clock_changed_confirm))
        }
    }
}

@Composable
private fun SpecialAllowanceCard(endsAtMillis: Long, onEnd: () -> Unit) {
    val colors = InternetFreiheitThemeExtras.statusColors
    SectionCard(
        icon = Icons.Outlined.LockOpen,
        title = stringResource(R.string.special_allowance_active_title),
        subtitle = stringResource(R.string.special_allowance_active_until, formatClockTime(endsAtMillis)),
        iconContainerColor = colors.limitedContainer,
        iconContentColor = colors.onLimitedContainer,
    ) {
        FilledTonalButton(onClick = onEnd, modifier = Modifier.align(Alignment.End)) {
            Text(stringResource(R.string.special_allowance_end))
        }
    }
}

@Composable
private fun TasksSummaryCard(today: DashboardToday, onOpenTasks: () -> Unit) {
    val colors = InternetFreiheitThemeExtras.statusColors
    val allDone = today.tasksDone == today.tasksDue
    SectionCard(
        icon = Icons.Outlined.TaskAlt,
        title = stringResource(R.string.tab_tasks),
        subtitle = if (today.tasksDue == 0) {
            stringResource(R.string.dashboard_tasks_none)
        } else {
            stringResource(R.string.dashboard_tasks_progress, today.tasksDone, today.tasksDue)
        },
        iconContainerColor = if (allDone) colors.allowedContainer else colors.limitedContainer,
        iconContentColor = if (allDone) colors.onAllowedContainer else colors.onLimitedContainer,
        modifier = Modifier.clickable(role = Role.Button, onClick = onOpenTasks),
        trailing = { Icon(Icons.Outlined.ChevronRight, contentDescription = null) },
    ) {
        if (today.tasksWaiting > 0) {
            // The parents' most common job: the child is waiting for a confirmation.
            StatusBadge(
                text = pluralStringResource(R.plurals.dashboard_tasks_waiting, today.tasksWaiting, today.tasksWaiting),
                containerColor = colors.limitedContainer,
                contentColor = colors.onLimitedContainer,
            )
        }
    }
}

@Composable
private fun WarningCard(warning: DashboardWarning, onOpenProtection: () -> Unit) {
    val colors = InternetFreiheitThemeExtras.statusColors
    val (title, body) = when (warning) {
        is DashboardWarning.ProtectionMissing -> stringResource(R.string.dashboard_protection_incomplete) to
            pluralStringResource(R.plurals.dashboard_protection_missing, warning.missingCount, warning.missingCount)
        DashboardWarning.VpnLockdown -> stringResource(R.string.protection_vpn_lockdown_title) to
            stringResource(R.string.internet_vpn_lockdown)
        DashboardWarning.VpnMissing -> stringResource(R.string.protection_vpn_title) to
            stringResource(R.string.internet_vpn_missing)
    }
    val severe = warning !is DashboardWarning.ProtectionMissing
    SectionCard(
        icon = if (severe) Icons.Outlined.WarningAmber else Icons.Outlined.GppMaybe,
        title = title,
        subtitle = body,
        iconContainerColor = if (severe) colors.blockedContainer else colors.limitedContainer,
        iconContentColor = if (severe) colors.onBlockedContainer else colors.onLimitedContainer,
        modifier = Modifier.clickable(role = Role.Button, onClick = onOpenProtection),
        trailing = { Icon(Icons.Outlined.ChevronRight, contentDescription = null) },
    )
}

@Composable
private fun HolidayModeCard(holidayMode: Boolean, onHolidayModeChange: (Boolean) -> Unit) {
    val haptic = LocalHapticFeedback.current
    SectionCard(
        icon = Icons.Outlined.BeachAccess,
        title = stringResource(R.string.dashboard_holiday_mode_title),
        subtitle = stringResource(R.string.dashboard_holiday_mode_body),
        iconContainerColor = if (holidayMode) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        },
        iconContentColor = if (holidayMode) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSecondaryContainer
        },
        trailing = {
            val switchLabel = stringResource(R.string.dashboard_holiday_mode_title)
            Switch(
                modifier = Modifier.semantics { contentDescription = switchLabel },
                checked = holidayMode,
                onCheckedChange = { enabled ->
                    haptic.performHapticFeedback(if (enabled) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    onHolidayModeChange(enabled)
                },
            )
        },
    )
}
