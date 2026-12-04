package com.example.internet_freiheit.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.TimeWindow
import com.example.internet_freiheit.ui.common.reportsUserActivity

/**
 * Two-step picker for a daily window: first start, then end time. [validate] returns an error text
 * for a window that cannot be used here; the dialog then stays open and explains why.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeWindowDialog(
    initial: TimeWindow,
    onConfirm: (TimeWindow) -> Unit,
    onDismiss: () -> Unit,
    validate: (TimeWindow) -> Int? = { window ->
        if (window.startMinuteOfDay == window.endMinuteOfDay) R.string.time_window_error_empty else null
    },
) {
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    var pickingEnd by rememberSaveable { mutableStateOf(false) }
    var startMinute by rememberSaveable { mutableIntStateOf(initial.startMinuteOfDay) }
    val initialEnd = initial.endMinuteOfDay % TimeWindow.MINUTES_PER_DAY
    val startState = rememberTimePickerState(startMinute / 60, startMinute % 60, is24Hour = true)
    val endState = rememberTimePickerState(initialEnd / 60, initialEnd % 60, is24Hour = true)

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.reportsUserActivity(),
        title = {
            Text(
                text = stringResource(if (pickingEnd) R.string.time_window_pick_end else R.string.time_window_pick_start),
                modifier = Modifier.semantics { heading() },
            )
        },
        text = {
            // The clock face is tall: scrollable, so large fonts or landscape never cut off the buttons or errors.
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (pickingEnd) TimePicker(state = endState) else TimePicker(state = startState)
                error?.let {
                    Text(
                        text = stringResource(it),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (!pickingEnd) {
                        startMinute = startState.hour * 60 + startState.minute
                        pickingEnd = true
                    } else {
                        val end = endState.hour * 60 + endState.minute
                        // "until 00:00" means end of day, but 00:00–00:00 stays an (invalid) empty window.
                        val resolvedEnd = if (end == 0 && startMinute > 0) TimeWindow.MINUTES_PER_DAY else end
                        if (startMinute == resolvedEnd) {
                            error = R.string.time_window_error_empty
                        } else {
                            val window = TimeWindow(startMinute, resolvedEnd)
                            error = validate(window)
                            if (error == null) onConfirm(window)
                        }
                    }
                },
            ) {
                Text(stringResource(if (pickingEnd) R.string.action_save else R.string.action_next))
            }
        },
        dismissButton = {
            if (pickingEnd) {
                // Back to the start time instead of losing it.
                TextButton(onClick = {
                    pickingEnd = false
                    error = null
                }) { Text(stringResource(R.string.action_back)) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}

data class DurationOption(val label: String, val durationMillis: Long?)

/** Lets the parent choose how long a quick mode stays active. */
@Composable
fun DurationDialog(
    title: String,
    options: List<DurationOption>,
    confirmLabel: String,
    onConfirm: (Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedIndex by rememberSaveable { mutableIntStateOf(0) }
    val safeIndex = if (options.isEmpty()) 0 else selectedIndex.coerceIn(0, options.lastIndex)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.reportsUserActivity(),
        title = { Text(title, modifier = Modifier.semantics { heading() }) },
        text = {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                options.forEachIndexed { index, option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = index == safeIndex,
                                onClick = { selectedIndex = index },
                                role = Role.RadioButton,
                            )
                            .heightIn(min = 48.dp)
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = index == safeIndex, onClick = null)
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { options.getOrNull(safeIndex)?.let { onConfirm(it.durationMillis) } },
                enabled = options.isNotEmpty(),
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.reportsUserActivity(),
        title = { Text(title, modifier = Modifier.semantics { heading() }) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
