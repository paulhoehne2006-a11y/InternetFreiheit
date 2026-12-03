package com.example.internet_freiheit.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.TimeWindow

/** Two-step picker for a daily window: first start, then end time. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeWindowDialog(
    initial: TimeWindow,
    onConfirm: (TimeWindow) -> Unit,
    onDismiss: () -> Unit,
) {
    var pickingEnd by rememberSaveable { mutableStateOf(false) }
    var startMinute by rememberSaveable { mutableIntStateOf(initial.startMinuteOfDay) }
    val initialEnd = initial.endMinuteOfDay % TimeWindow.MINUTES_PER_DAY
    val startState = rememberTimePickerState(startMinute / 60, startMinute % 60, is24Hour = true)
    val endState = rememberTimePickerState(initialEnd / 60, initialEnd % 60, is24Hour = true)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (pickingEnd) R.string.time_window_pick_end else R.string.time_window_pick_start))
        },
        text = {
            if (pickingEnd) TimePicker(state = endState) else TimePicker(state = startState)
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (!pickingEnd) {
                        startMinute = startState.hour * 60 + startState.minute
                        pickingEnd = true
                    } else {
                        val end = endState.hour * 60 + endState.minute
                        onConfirm(TimeWindow(startMinute, if (end == 0) TimeWindow.MINUTES_PER_DAY else end))
                    }
                },
            ) {
                Text(stringResource(if (pickingEnd) R.string.action_save else R.string.action_next))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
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
    var selectedIndex by remember { mutableIntStateOf(0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                options.forEachIndexed { index, option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = index == selectedIndex,
                                onClick = { selectedIndex = index },
                                role = Role.RadioButton,
                            )
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = index == selectedIndex, onClick = null)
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
            TextButton(onClick = { onConfirm(options[selectedIndex].durationMillis) }) { Text(confirmLabel) }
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
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
