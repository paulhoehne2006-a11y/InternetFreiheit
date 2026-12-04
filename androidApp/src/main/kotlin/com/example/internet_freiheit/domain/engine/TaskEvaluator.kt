package com.example.internet_freiheit.domain.engine

import com.example.internet_freiheit.domain.model.ChoreTask
import com.example.internet_freiheit.domain.model.RewardPolicy
import com.example.internet_freiheit.domain.model.TaskCompletion
import com.example.internet_freiheit.domain.model.TaskDayStatus
import com.example.internet_freiheit.domain.model.TaskDoneRequest
import com.example.internet_freiheit.domain.model.TaskEffect
import com.example.internet_freiheit.domain.model.TaskKind
import com.example.internet_freiheit.domain.model.TaskStreak
import com.example.internet_freiheit.domain.model.TimeWindow
import java.time.LocalDate

object TaskEvaluator {

    /** Tasks due on [date] with their status; required tasks first, then by title. */
    fun dueOn(
        tasks: List<ChoreTask>,
        completions: List<TaskCompletion>,
        date: LocalDate,
        requests: List<TaskDoneRequest> = emptyList(),
    ): List<TaskDayStatus> {
        val done = completions.filter { it.date == date }.mapTo(HashSet()) { it.taskId }
        val requested = requests.filter { it.date == date }.mapTo(HashSet()) { it.taskId }
        return tasks
            .filter { it.isDueOn(date) }
            .sortedWith(compareBy({ it.kind.ordinal }, { it.title.lowercase() }))
            .map { TaskDayStatus(it, isDone = it.id in done, isRequested = it.id !in done && it.id in requested) }
    }

    /**
     * Confirmed bonus tasks no longer raise the limits directly: their minutes go to the reward
     * account. [extraBonusMinutes] are today's redeemed reward minutes plus the streak bonus.
     */
    fun effect(statuses: List<TaskDayStatus>, extraBonusMinutes: Int = 0, minuteOfDay: Int? = null): TaskEffect {
        val open = statuses.filter { it.task.kind == TaskKind.REQUIRED && !it.isDone }
        return TaskEffect(
            openRequiredCount = open.count { minuteOfDay == null || it.task.isActiveAt(minuteOfDay) },
            bonusMinutes = extraBonusMinutes,
        )
    }

    /** Next minute of the day at which a window of an open required task starts or ends, if any is left today. */
    fun nextWindowChangeMinute(statuses: List<TaskDayStatus>, minuteOfDay: Int): Int? = statuses
        .filter { it.task.kind == TaskKind.REQUIRED && !it.isDone }
        .mapNotNull { it.task.window }
        .flatMap { listOf(it.startMinuteOfDay, it.endMinuteOfDay) }
        .filter { it in (minuteOfDay + 1) until TimeWindow.MINUTES_PER_DAY }
        .minOrNull()

    /**
     * Days in a row on which every required task was confirmed, counted back from yesterday plus
     * today once today's are done. Days without required tasks neither count nor break the streak;
     * a task only counts from the day it was created ([createdOn]). Looks back at most [maxDays]
     * days, the same window in which confirmations are kept and loaded
     * ([RewardPolicy.HISTORY_DAYS]).
     */
    fun streak(
        tasks: List<ChoreTask>,
        completions: List<TaskCompletion>,
        today: LocalDate,
        createdOn: (ChoreTask) -> LocalDate,
        maxDays: Long = RewardPolicy.HISTORY_DAYS,
    ): TaskStreak {
        val required = tasks.filter { it.kind == TaskKind.REQUIRED }
        val oldest = today.minusDays(maxDays)
        val doneByDay = completions
            .filter { !it.date.isBefore(oldest) }
            .groupBy({ it.date }, { it.taskId })
            .mapValues { it.value.toHashSet() }
        fun allDone(day: LocalDate): Boolean? {
            val due = required.filter { it.isDueOn(day) && !createdOn(it).isAfter(day) }
            if (due.isEmpty()) return null
            val done = doneByDay[day].orEmpty()
            return due.all { it.id in done }
        }
        var untilYesterday = 0
        for (back in 1..maxDays) {
            when (allDone(today.minusDays(back))) {
                true -> untilYesterday++
                false -> break
                null -> Unit
            }
        }
        val days = untilYesterday + if (allDone(today) == true) 1 else 0
        val bonus = if (untilYesterday >= RewardPolicy.STREAK_DAYS_FOR_BONUS) RewardPolicy.STREAK_BONUS_MINUTES else 0
        return TaskStreak(days = days, bonusMinutesToday = bonus)
    }
}
