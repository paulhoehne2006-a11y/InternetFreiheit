package com.example.internet_freiheit.ui.parent.tasks

import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.semantics.Role
import com.example.internet_freiheit.ui.common.UiMessageEffect
import com.example.internet_freiheit.ui.common.LocalSnackbarHostState
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.ChoreTask
import com.example.internet_freiheit.domain.model.TaskKind
import com.example.internet_freiheit.domain.model.TaskSchedule
import com.example.internet_freiheit.domain.model.TaskTimeOfDay
import com.example.internet_freiheit.domain.model.TimeWindow
import com.example.internet_freiheit.domain.usecase.TaskListItem
import com.example.internet_freiheit.ui.common.reportsUserActivity
import com.example.internet_freiheit.ui.common.taskKindText
import com.example.internet_freiheit.ui.common.label
import com.example.internet_freiheit.ui.common.taskScheduleText
import com.example.internet_freiheit.ui.common.taskTimeText
import com.example.internet_freiheit.ui.components.ConfirmDialog
import com.example.internet_freiheit.ui.components.TimeWindowDialog
import com.example.internet_freiheit.ui.theme.InternetFreiheitThemeExtras
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.roundToInt

private const val BONUS_STEP_MINUTES = 5
private const val BONUS_MAX_SLIDER_MINUTES = 120
private const val TITLE_MAX_LENGTH = 60

@Composable
fun TasksTab(viewModel: TasksViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.messages.current.collectAsStateWithLifecycle()
    UiMessageEffect(message, LocalSnackbarHostState.current, viewModel.messages::shown)
    var editingTaskId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingDeleteTaskId by rememberSaveable { mutableStateOf<Long?>(null) }

    val draft = when (val id = editingTaskId) {
        null -> null
        ChoreTask.NEW_ID -> TaskDraft(date = uiState.today)
        else -> uiState.items.firstOrNull { it.task.id == id }?.task?.let { TaskDraft.from(it, uiState.today) }
    }
    val pendingDelete = pendingDeleteTaskId?.let { id ->
        uiState.items.firstOrNull { it.task.id == id }?.task
    }

    TasksScreen(
        uiState = uiState,
        onAdd = { editingTaskId = ChoreTask.NEW_ID },
        onEdit = { editingTaskId = it.id },
        onSetDone = viewModel::setDoneToday,
        onDelete = { pendingDeleteTaskId = it.id },
        onRetry = viewModel::retry,
    )
    draft?.let { current ->
        TaskDialog(
            initial = current,
            today = uiState.today,
            existingTitles = uiState.items.map { it.task.title },
            onSave = {
                viewModel.save(it)
                editingTaskId = null
            },
            onDismiss = { editingTaskId = null },
        )
    }
    pendingDelete?.let { task ->
        ConfirmDialog(
            title = stringResource(R.string.task_delete),
            text = stringResource(R.string.task_delete_confirm, task.title),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = {
                viewModel.delete(task.id)
                pendingDeleteTaskId = null
            },
            onDismiss = { pendingDeleteTaskId = null },
        )
    }
}

@Composable
fun TasksScreen(
    uiState: TasksUiState,
    onAdd: () -> Unit,
    onEdit: (ChoreTask) -> Unit,
    onSetDone: (Long, Boolean) -> Unit,
    onDelete: (ChoreTask) -> Unit,
    onRetry: () -> Unit = {},
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        if (uiState.isLoading) {
            CircularProgressIndicator(Modifier.padding(top = 48.dp))
            return@Box
        }
        if (uiState.loadFailed) {
            Column(Modifier.padding(24.dp)) {
                Text(
                    text = stringResource(R.string.tasks_load_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
            }
            return@Box
        }
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (uiState.items.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.tasks_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
            items(uiState.items, key = { it.task.id }) { item ->
                TaskRow(item, uiState.today, onEdit, onSetDone, onDelete)
            }
        }
        ExtendedFloatingActionButton(
            onClick = onAdd,
            icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
            text = { Text(stringResource(R.string.tasks_add)) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp),
        )
    }
}

@Composable
private fun TaskRow(
    item: TaskListItem,
    today: LocalDate,
    onEdit: (ChoreTask) -> Unit,
    onSetDone: (Long, Boolean) -> Unit,
    onDelete: (ChoreTask) -> Unit,
) {
    val colors = InternetFreiheitThemeExtras.statusColors
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { onEdit(item.task) },
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            modifier = Modifier.padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (item.isDoneToday) Icons.Outlined.TaskAlt else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (item.isDoneToday) colors.allowed else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.task.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    text = listOfNotNull(taskKindText(item.task), taskScheduleText(item.task.schedule, today), taskTimeText(item.task.window))
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(
                        when {
                            !item.isDueToday -> R.string.task_status_not_due
                            item.isDoneToday -> R.string.task_status_done
                            item.isRequestedToday -> R.string.task_status_requested
                            else -> R.string.task_status_open
                        },
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (item.isRequestedToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (item.isDueToday) {
                TextButton(onClick = { onSetDone(item.task.id, !item.isDoneToday) }) {
                    Text(stringResource(if (item.isDoneToday) R.string.task_mark_undone else R.string.task_mark_done))
                }
            }
            IconButton(onClick = { onDelete(item.task) }) {
                Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.task_delete))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TaskDialog(
    initial: TaskDraft,
    today: LocalDate,
    existingTitles: List<String>,
    onSave: (TaskDraft) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by rememberSaveable { mutableStateOf(initial.title) }
    var kind by rememberSaveable { mutableStateOf(initial.kind) }
    var bonusMinutes by rememberSaveable { mutableIntStateOf(initial.bonusMinutes) }
    var isWeekly by rememberSaveable { mutableStateOf(initial.isWeekly) }
    var dateEpochDay by rememberSaveable { mutableLongStateOf(initial.date.toEpochDay()) }
    var dayMask by rememberSaveable {
        mutableIntStateOf(initial.days.fold(0) { mask, day -> mask or (1 shl day.ordinal) })
    }
    val days = remember(dayMask) {
        DayOfWeek.entries.filter { (dayMask and (1 shl it.ordinal)) != 0 }.toSet()
    }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var windowStart by rememberSaveable { mutableIntStateOf(initial.window?.startMinuteOfDay ?: NO_MINUTE) }
    var windowEnd by rememberSaveable { mutableIntStateOf(initial.window?.endMinuteOfDay ?: NO_MINUTE) }
    var showWindowPicker by rememberSaveable { mutableStateOf(false) }
    val window = if (windowStart == NO_MINUTE) null else TimeWindow(windowStart, windowEnd)
    val setWindow = { value: TimeWindow? ->
        windowStart = value?.startMinuteOfDay ?: NO_MINUTE
        windowEnd = value?.endMinuteOfDay ?: NO_MINUTE
    }

    val draft = initial.copy(
        title = title,
        kind = kind,
        bonusMinutes = bonusMinutes,
        isWeekly = isWeekly,
        date = LocalDate.ofEpochDay(dateEpochDay),
        days = days,
        window = window,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.reportsUserActivity(),
        title = {
            Text(stringResource(if (initial.id == ChoreTask.NEW_ID) R.string.task_dialog_title_new else R.string.task_dialog_title_edit))
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(TITLE_MAX_LENGTH) },
                    label = { Text(stringResource(R.string.task_title_field)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (initial.id == ChoreTask.NEW_ID) {
                    TaskSuggestions(
                        existingTitles = existingTitles,
                        selected = title,
                        onSelect = { suggestion, timeOfDay ->
                            title = suggestion
                            setWindow(timeOfDay.window)
                        },
                    )
                }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    TaskKind.entries.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = kind == option,
                            onClick = { kind = option },
                            shape = SegmentedButtonDefaults.itemShape(index, TaskKind.entries.size),
                        ) {
                            Text(stringResource(if (option == TaskKind.REQUIRED) R.string.task_kind_required else R.string.task_kind_bonus))
                        }
                    }
                }
                if (kind == TaskKind.BONUS) {
                    Column {
                        Text(stringResource(R.string.task_bonus_minutes_label, bonusMinutes), style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = bonusMinutes.toFloat(),
                            onValueChange = { bonusMinutes = (it / BONUS_STEP_MINUTES).roundToInt() * BONUS_STEP_MINUTES },
                            valueRange = BONUS_STEP_MINUTES.toFloat()..BONUS_MAX_SLIDER_MINUTES.toFloat(),
                            steps = BONUS_MAX_SLIDER_MINUTES / BONUS_STEP_MINUTES - 2,
                        )
                    }
                }
                TaskTimeSelector(window = window, onPreset = setWindow, onCustom = { showWindowPicker = true })
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(false, true).forEachIndexed { index, weekly ->
                        SegmentedButton(
                            selected = isWeekly == weekly,
                            onClick = { isWeekly = weekly },
                            shape = SegmentedButtonDefaults.itemShape(index, 2),
                        ) {
                            Text(stringResource(if (weekly) R.string.task_schedule_weekly else R.string.task_schedule_once))
                        }
                    }
                }
                if (isWeekly) {
                    val names = stringArrayResource(R.array.weekdays_short)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DayOfWeek.entries.forEach { day ->
                            FilterChip(
                                selected = day in days,
                                onClick = { dayMask = dayMask xor (1 shl day.ordinal) },
                                label = { Text(names[day.ordinal]) },
                            )
                        }
                    }
                } else {
                    OutlinedButton(onClick = { showDatePicker = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(taskScheduleText(TaskSchedule.Once(LocalDate.ofEpochDay(dateEpochDay)), today))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(draft) }, enabled = draft.isValid) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )

    if (showWindowPicker) {
        TimeWindowDialog(
            initial = window ?: TimeWindow.of(16, 0, 18, 0),
            onConfirm = { picked ->
                showWindowPicker = false
                setWindow(picked)
            },
            onDismiss = { showWindowPicker = false },
            // A task belongs to one day, so its window must not run past midnight.
            validate = { picked ->
                when {
                    picked.startMinuteOfDay == picked.endMinuteOfDay -> R.string.time_window_error_empty
                    picked.crossesMidnight -> R.string.time_window_error_task_midnight
                    else -> null
                }
            },
        )
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = dateEpochDay * MILLIS_PER_DAY,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis / MILLIS_PER_DAY >= today.toEpochDay()
            },
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            modifier = Modifier.reportsUserActivity(),
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let {
                            dateEpochDay = Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate().toEpochDay()
                        }
                        showDatePicker = false
                    },
                ) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text(stringResource(R.string.action_cancel)) } },
        ) {
            DatePicker(state = pickerState)
        }
    }
}

/** Time of day of a task: presets plus a custom window. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskTimeSelector(window: TimeWindow?, onPreset: (TimeWindow?) -> Unit, onCustom: () -> Unit) {
    val preset = TaskTimeOfDay.of(window)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.task_time_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TaskTimeOfDay.entries.forEach { option ->
                FilterChip(selected = preset == option, onClick = { onPreset(option.window) }, label = { Text(option.label()) })
            }
            FilterChip(
                selected = preset == null,
                onClick = onCustom,
                label = { Text(if (preset == null) taskTimeText(window).orEmpty() else stringResource(R.string.task_time_custom)) },
            )
        }
        if (window != null) {
            Text(
                stringResource(R.string.task_time_hint, taskTimeText(window).orEmpty()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Common chores as one-tap titles with a fitting time of day; existing ones are left out. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskSuggestions(existingTitles: List<String>, selected: String, onSelect: (String, TaskTimeOfDay) -> Unit) {
    val titles = stringArrayResource(R.array.task_suggestions)
    val times = stringArrayResource(R.array.task_suggestion_times)
    val existing = remember(existingTitles) { existingTitles.map { it.trim().lowercase() }.toSet() }
    val suggestions = titles.mapIndexed { index, title ->
        title to (times.getOrNull(index)?.let { name -> TaskTimeOfDay.entries.firstOrNull { it.name == name } } ?: TaskTimeOfDay.ALL_DAY)
    }.filter { it.first.lowercase() !in existing }
    if (suggestions.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.task_suggestions_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            suggestions.forEach { (suggestion, timeOfDay) ->
                FilterChip(
                    selected = selected.trim() == suggestion,
                    onClick = { onSelect(suggestion, timeOfDay) },
                    label = { Text(suggestion) },
                )
            }
        }
    }
}

private const val MILLIS_PER_DAY = 86_400_000L
private const val NO_MINUTE = -1
