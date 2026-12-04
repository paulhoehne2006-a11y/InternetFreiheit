package com.example.internet_freiheit.ui.parent.apps

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.PublicOff
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.AccessMode
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.AppRule
import com.example.internet_freiheit.domain.model.TimeWindow
import com.example.internet_freiheit.ui.common.format
import com.example.internet_freiheit.ui.common.labelRes
import com.example.internet_freiheit.ui.components.SectionCard
import com.example.internet_freiheit.ui.components.TimeWindowDialog
import kotlin.math.roundToInt

private const val LIMIT_MIN = 15
private const val LIMIT_MAX = 300
private const val LIMIT_STEP = 15

@Composable
internal fun WhitelistCard(rule: AppRule, onChange: (Boolean) -> Unit) {
    val haptic = LocalHapticFeedback.current
    SectionCard(
        icon = Icons.Outlined.VerifiedUser,
        title = stringResource(R.string.app_detail_always_allowed),
        subtitle = stringResource(R.string.app_detail_always_allowed_body),
        iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
        iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        trailing = {
            val switchLabel = stringResource(R.string.app_detail_always_allowed)
            Switch(
                modifier = Modifier.semantics { contentDescription = switchLabel },
                checked = rule.alwaysAllowed,
                onCheckedChange = {
                    haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    onChange(it)
                },
            )
        },
    )
}

@Composable
internal fun AccessCard(rule: AppRule, actions: AppDetailActions) {
    val haptic = LocalHapticFeedback.current
    SectionCard(
        icon = Icons.Outlined.Schedule,
        title = stringResource(R.string.app_detail_access),
        subtitle = stringResource(
            when (rule.accessMode) {
                AccessMode.ALLOWED -> R.string.app_detail_access_allowed_body
                AccessMode.TIME_WINDOW -> R.string.app_detail_access_window_body
                AccessMode.BLOCKED -> R.string.app_detail_access_blocked_body
            },
        ),
    ) {
        val modes = listOf(
            AccessMode.ALLOWED to R.string.app_status_allowed,
            AccessMode.TIME_WINDOW to R.string.app_detail_access_window,
            AccessMode.BLOCKED to R.string.app_status_blocked,
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            modes.forEachIndexed { index, (mode, labelRes) ->
                SegmentedButton(
                    selected = rule.accessMode == mode,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        actions.onAccessModeChange(mode)
                    },
                    shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                ) {
                    Text(stringResource(labelRes), maxLines = 1)
                }
            }
        }
        if (rule.accessMode == AccessMode.TIME_WINDOW) {
            WindowRow(
                label = stringResource(R.string.app_detail_weekdays),
                window = rule.weekdayWindow,
                defaultWindow = AppDetailViewModel.DEFAULT_WEEKDAY_WINDOW,
                onChange = actions.onWeekdayWindowChange,
            )
            WindowRow(
                label = stringResource(R.string.app_detail_weekend),
                window = rule.weekendWindow,
                defaultWindow = AppDetailViewModel.DEFAULT_WEEKEND_WINDOW,
                onChange = actions.onWeekendWindowChange,
            )
        }
    }
}

@Composable
private fun WindowRow(
    label: String,
    window: TimeWindow?,
    defaultWindow: TimeWindow,
    onChange: (TimeWindow?) -> Unit,
) {
    var showDialog by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (window != null) {
                TextButton(onClick = { showDialog = true }, contentPadding = PaddingValues(0.dp)) {
                    Text(window.format())
                }
            } else {
                Text(
                    text = stringResource(R.string.app_detail_not_allowed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        Switch(
            checked = window != null,
            onCheckedChange = { onChange(if (it) defaultWindow else null) },
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
    if (showDialog && window != null) {
        TimeWindowDialog(
            initial = window,
            onConfirm = {
                showDialog = false
                onChange(it)
            },
            onDismiss = { showDialog = false },
        )
    }
}

@Composable
internal fun DailyLimitCard(rule: AppRule, onChange: (Int?) -> Unit, onWeekendChange: (Int?) -> Unit) {
    val limit = rule.dailyLimitMinutes
    val weekendLimit = rule.weekendDailyLimitMinutes
    SectionCard(
        icon = Icons.Outlined.HourglassBottom,
        title = stringResource(R.string.app_detail_daily_limit),
        subtitle = if (limit != null) {
            stringResource(R.string.app_detail_daily_limit_value, limit)
        } else {
            stringResource(R.string.app_detail_daily_limit_off)
        },
        trailing = {
            val switchLabel = stringResource(R.string.app_detail_daily_limit)
            Switch(
                modifier = Modifier.semantics { contentDescription = switchLabel },
                checked = limit != null,
                onCheckedChange = { onChange(if (it) AppDetailViewModel.DEFAULT_DAILY_LIMIT_MINUTES else null) },
            )
        },
    ) {
        if (limit != null) {
            LimitSlider(limit, onChange)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.app_detail_weekend_limit),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                val switchLabel = stringResource(R.string.app_detail_weekend_limit)
                Switch(
                    modifier = Modifier.semantics { contentDescription = switchLabel },
                    checked = weekendLimit != null,
                    onCheckedChange = { onWeekendChange(if (it) limit else null) },
                )
            }
            if (weekendLimit != null) {
                LimitSlider(weekendLimit, onWeekendChange, label = R.string.app_detail_weekend_limit_value)
            }
        }
    }
}

@Composable
private fun LimitSlider(minutes: Int, onChange: (Int) -> Unit, label: Int = R.string.app_detail_daily_limit_value) {
    val sliderState = remember(minutes) {
        SliderState(
            minutes.coerceIn(LIMIT_MIN, LIMIT_MAX).toFloat(),
            (LIMIT_MAX - LIMIT_MIN) / LIMIT_STEP - 1,
            LIMIT_MIN.toFloat()..LIMIT_MAX.toFloat(),
        )
    }
    Slider(
        state = sliderState,
        onValueChange = { sliderState.value = it },
        onValueChangeFinished = { onChange(sliderState.value.roundToInt()) },
    )
    Text(
        text = stringResource(label, sliderState.value.roundToInt()),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
internal fun InternetCard(rule: AppRule, blockAllInternet: Boolean, onChange: (Boolean) -> Unit) {
    val haptic = LocalHapticFeedback.current
    // Make every override visible: the switch must never claim "online" while the app is offline.
    val overrideHint = when {
        rule.alwaysAllowed -> stringResource(R.string.app_detail_internet_always_allowed)
        blockAllInternet -> stringResource(R.string.app_detail_internet_block_all_active)
        else -> null
    }
    SectionCard(
        icon = Icons.Outlined.PublicOff,
        title = stringResource(R.string.app_internet_blocked),
        subtitle = stringResource(R.string.app_detail_internet_body),
        trailing = {
            val switchLabel = stringResource(R.string.app_internet_blocked)
            Switch(
                modifier = Modifier.semantics { contentDescription = switchLabel },
                checked = (rule.internetBlocked || blockAllInternet) && !rule.alwaysAllowed,
                enabled = !rule.alwaysAllowed && !blockAllInternet,
                onCheckedChange = {
                    haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    onChange(it)
                },
            )
        },
    ) {
        if (overrideHint != null) {
            Text(
                text = overrideHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun CategoryCard(rule: AppRule, onChange: (AppCategory) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    SectionCard(
        icon = Icons.Outlined.Category,
        title = stringResource(R.string.app_detail_category),
        subtitle = stringResource(R.string.app_detail_category_body),
    ) {
        Box {
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.DropdownList) { expanded = true },
                shape = MaterialTheme.shapes.medium,
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(rule.category.labelRes()), modifier = Modifier.weight(1f))
                    Icon(Icons.Outlined.ExpandMore, contentDescription = null)
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                AppCategory.entries.forEach { category ->
                    DropdownMenuItem(
                        text = { Text(stringResource(category.labelRes())) },
                        onClick = {
                            expanded = false
                            onChange(category)
                        },
                    )
                }
            }
        }
    }
}
