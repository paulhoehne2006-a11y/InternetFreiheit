package com.example.internet_freiheit.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.ChoreTask
import com.example.internet_freiheit.domain.model.TaskKind
import com.example.internet_freiheit.domain.model.TaskSchedule
import com.example.internet_freiheit.domain.model.TaskTimeOfDay
import com.example.internet_freiheit.domain.model.TimeWindow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** "Pflicht" or "Bonus · +15 Min. Extra-Zeit". */
@Composable
fun taskKindText(task: ChoreTask): String = when (task.kind) {
    TaskKind.REQUIRED -> stringResource(R.string.task_kind_required)
    TaskKind.BONUS -> stringResource(R.string.task_kind_bonus) + " · " + stringResource(R.string.task_bonus_value, task.bonusMinutes)
}

/** "ab 18:00 Uhr" or "06:00–09:00 Uhr"; null for all-day tasks. */
@Composable
fun taskTimeText(window: TimeWindow?): String? = when {
    window == null -> null
    window.endMinuteOfDay == TimeWindow.MINUTES_PER_DAY -> stringResource(R.string.task_time_from, formatMinuteOfDay(window.startMinuteOfDay))
    else -> stringResource(R.string.task_time_window, formatMinuteOfDay(window.startMinuteOfDay), formatMinuteOfDay(window.endMinuteOfDay))
}

@Composable
fun TaskTimeOfDay.label(): String = stringResource(
    when (this) {
        TaskTimeOfDay.ALL_DAY -> R.string.task_time_all_day
        TaskTimeOfDay.MORNING -> R.string.task_time_morning
        TaskTimeOfDay.AFTER_SCHOOL -> R.string.task_time_after_school
        TaskTimeOfDay.EVENING -> R.string.task_time_evening
    },
)

/** "Heute", "Am 05.12." or "Mo, Mi, Fr" / "Täglich". */
@Composable
fun taskScheduleText(schedule: TaskSchedule, today: LocalDate): String = when (schedule) {
    is TaskSchedule.Once -> when (schedule.date) {
        today -> stringResource(R.string.task_today)
        today.plusDays(1) -> stringResource(R.string.task_tomorrow)
        else -> stringResource(R.string.task_on_date, schedule.date.format(DATE_FORMAT))
    }
    is TaskSchedule.Weekly -> if (schedule.days.size == DayOfWeek.entries.size) {
        stringResource(R.string.task_every_day)
    } else {
        val names = stringArrayResource(R.array.weekdays_short)
        schedule.days.sorted().joinToString(", ") { names[it.ordinal] }
    }
}

private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.", Locale.ROOT)
