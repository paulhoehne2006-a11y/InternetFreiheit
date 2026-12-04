package com.example.internet_freiheit.ui.parent.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.QuickModeState
import com.example.internet_freiheit.domain.model.TimeWindow
import com.example.internet_freiheit.ui.common.descriptionRes
import com.example.internet_freiheit.ui.common.durationText
import com.example.internet_freiheit.ui.common.format
import com.example.internet_freiheit.ui.common.formatMinuteOfDay
import com.example.internet_freiheit.ui.common.icon
import com.example.internet_freiheit.ui.common.titleRes
import com.example.internet_freiheit.ui.components.DurationDialog
import com.example.internet_freiheit.ui.components.DurationOption
import com.example.internet_freiheit.ui.components.SectionCard
import com.example.internet_freiheit.ui.components.StatusBadge
import com.example.internet_freiheit.ui.components.TimeWindowDialog
import com.example.internet_freiheit.ui.theme.InternetFreiheitThemeExtras

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE
private val EXTEND_OPTIONS = listOf(15 * MINUTE, 30 * MINUTE)

@Composable
internal fun QuickModeCard(
    mode: QuickModeUi,
    onStartMode: (QuickMode, Long?) -> Unit,
    onStopMode: (QuickMode) -> Unit,
    onScheduleChange: (QuickMode, Boolean, TimeWindow) -> Unit,
    onExtendMode: (QuickMode, Long) -> Unit = { _, _ -> },
    onEndModeToday: (QuickMode) -> Unit = {},
) {
    val colors = InternetFreiheitThemeExtras.statusColors
    val haptic = LocalHapticFeedback.current
    var showDurationDialog by rememberSaveable { mutableStateOf(false) }
    var showScheduleDialog by rememberSaveable { mutableStateOf(false) }

    SectionCard(
        icon = mode.mode.icon(),
        title = stringResource(mode.mode.titleRes()),
        subtitle = stringResource(mode.mode.descriptionRes()),
        iconContainerColor = if (mode.isActive) colors.blockedContainer else MaterialTheme.colorScheme.secondaryContainer,
        iconContentColor = if (mode.isActive) colors.onBlockedContainer else MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        if (mode.isActive) {
            StatusBadge(
                text = activeText(mode),
                containerColor = colors.blockedContainer,
                contentColor = colors.onBlockedContainer,
            )
        }
        if (mode.mode == QuickMode.BEDTIME) {
            val window = mode.schedule ?: QuickModeState.DEFAULT_BEDTIME_WINDOW
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.mode_bedtime_schedule), style = MaterialTheme.typography.bodyLarge)
                    // A real button: large enough to hit and announced as such.
                    TextButton(
                        onClick = { showScheduleDialog = true },
                        contentPadding = PaddingValues(horizontal = 0.dp),
                    ) { Text(stringResource(R.string.mode_bedtime_change_times, window.format())) }
                }
                val switchLabel = stringResource(R.string.mode_bedtime_schedule)
                Switch(
                    modifier = Modifier.semantics { contentDescription = switchLabel },
                    checked = mode.isScheduleEnabled,
                    onCheckedChange = { enabled ->
                        haptic.performHapticFeedback(if (enabled) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                        onScheduleChange(QuickMode.BEDTIME, enabled, window)
                    },
                )
            }
            if (showScheduleDialog) {
                TimeWindowDialog(
                    initial = window,
                    onConfirm = {
                        showScheduleDialog = false
                        onScheduleChange(QuickMode.BEDTIME, mode.isScheduleEnabled, it)
                    },
                    onDismiss = { showScheduleDialog = false },
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (mode.isManuallyActive) {
                if (mode.remainingMillis != null) {
                    EXTEND_OPTIONS.forEach { extra ->
                        FilledTonalButton(onClick = { onExtendMode(mode.mode, extra) }) {
                            Text(stringResource(R.string.mode_extend, (extra / MINUTE).toInt()))
                        }
                    }
                }
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onStopMode(mode.mode)
                    },
                ) { Text(stringResource(R.string.mode_stop)) }
            } else if (mode.isScheduledActive) {
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onEndModeToday(mode.mode)
                    },
                ) { Text(stringResource(R.string.mode_end_today)) }
            } else if (!mode.isActive) {
                if (mode.mode == QuickMode.PUNISHMENT) {
                    Button(
                        onClick = { showDurationDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.blocked, contentColor = colors.onBlocked),
                    ) { Text(stringResource(R.string.mode_start)) }
                } else {
                    FilledTonalButton(onClick = { showDurationDialog = true }) { Text(stringResource(R.string.mode_start)) }
                }
            }
        }
    }

    if (showDurationDialog) {
        DurationDialog(
            title = stringResource(mode.mode.titleRes()),
            options = durationOptions(mode.mode),
            confirmLabel = stringResource(R.string.mode_start),
            onConfirm = { duration ->
                showDurationDialog = false
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                onStartMode(mode.mode, duration)
            },
            onDismiss = { showDurationDialog = false },
        )
    }
}

@Composable
private fun activeText(mode: QuickModeUi): String {
    val remaining = mode.remainingMillis
    val scheduledEnd = mode.scheduledEndMinuteOfDay
    return when {
        remaining != null -> stringResource(R.string.mode_active_remaining, durationText(remaining))
        scheduledEnd != null -> stringResource(R.string.mode_active_until_schedule, formatMinuteOfDay(scheduledEnd))
        else -> stringResource(R.string.mode_active_until_manual)
    }
}

@Composable
private fun durationOptions(mode: QuickMode): List<DurationOption> {
    val untilStop = DurationOption(stringResource(R.string.duration_until_stop), null)
    return when (mode) {
        QuickMode.LEARNING -> listOf(
            DurationOption(durationText(30 * MINUTE), 30 * MINUTE),
            DurationOption(durationText(HOUR), HOUR),
            DurationOption(durationText(2 * HOUR), 2 * HOUR),
            DurationOption(durationText(3 * HOUR), 3 * HOUR),
            untilStop,
        )
        QuickMode.BEDTIME -> listOf(
            untilStop,
            DurationOption(durationText(HOUR), HOUR),
            DurationOption(durationText(10 * HOUR), 10 * HOUR),
        )
        QuickMode.PUNISHMENT -> listOf(
            DurationOption(durationText(HOUR), HOUR),
            DurationOption(durationText(3 * HOUR), 3 * HOUR),
            DurationOption(durationText(24 * HOUR), 24 * HOUR),
            untilStop,
        )
    }
}
