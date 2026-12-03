package com.example.internet_freiheit.domain.model

import java.time.DayOfWeek
import java.time.LocalDate

enum class TaskKind {
    /** Blocks distracting apps until a parent confirmed it for the day. */
    REQUIRED,

    /** Optional; once confirmed it raises today's daily limits by its bonus minutes. */
    BONUS,
}

/** When a task is due. */
sealed interface TaskSchedule {
    data class Once(val date: LocalDate) : TaskSchedule

    /** Due again on each of [days]; a confirmation only counts for its own day. */
    data class Weekly(val days: Set<DayOfWeek>) : TaskSchedule {
        init {
            require(days.isNotEmpty()) { "A weekly task needs at least one day" }
        }
    }
}

/** A task the parents set for the child. */
data class ChoreTask(
    val id: Long,
    val title: String,
    val kind: TaskKind,
    /** Extra minutes for every daily limit once confirmed; only used for [TaskKind.BONUS]. */
    val bonusMinutes: Int,
    val schedule: TaskSchedule,
    val createdAtMillis: Long,
) {
    init {
        require(title.isNotBlank()) { "title must not be blank" }
        require(bonusMinutes in 0..MAX_BONUS_MINUTES) { "bonusMinutes out of range: $bonusMinutes" }
    }

    fun isDueOn(date: LocalDate): Boolean = when (schedule) {
        is TaskSchedule.Once -> schedule.date == date
        is TaskSchedule.Weekly -> date.dayOfWeek in schedule.days
    }

    companion object {
        const val MAX_BONUS_MINUTES = 240
        const val NEW_ID = 0L
    }
}

/** A parent confirmed [taskId] as done on [date]. */
data class TaskCompletion(
    val taskId: Long,
    val date: LocalDate,
    val confirmedAtMillis: Long,
)

data class TaskDayStatus(
    val task: ChoreTask,
    val isDone: Boolean,
)

/** Effect of today's tasks on the access rules. */
data class TaskEffect(
    val openRequiredCount: Int,
    val bonusMinutes: Int,
) {
    companion object {
        val NONE = TaskEffect(openRequiredCount = 0, bonusMinutes = 0)
    }
}
