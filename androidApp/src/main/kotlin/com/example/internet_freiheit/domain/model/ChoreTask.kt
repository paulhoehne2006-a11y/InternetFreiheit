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
    /** Time of day the task is meant for; an open required task only locks apps inside it. null = all day. */
    val window: TimeWindow? = null,
) {
    init {
        require(title.isNotBlank()) { "title must not be blank" }
        require(window?.crossesMidnight != true) { "A task window must not cross midnight" }
        require(bonusMinutes in 0..MAX_BONUS_MINUTES) { "bonusMinutes out of range: $bonusMinutes" }
    }

    fun isActiveAt(minuteOfDay: Int): Boolean = window?.contains(minuteOfDay) ?: true

    fun isDueOn(date: LocalDate): Boolean = when (schedule) {
        is TaskSchedule.Once -> schedule.date == date
        is TaskSchedule.Weekly -> date.dayOfWeek in schedule.days
    }

    companion object {
        const val MAX_BONUS_MINUTES = 240
        const val NEW_ID = 0L
    }
}

/** Common times of day for tasks. */
enum class TaskTimeOfDay(val window: TimeWindow?) {
    ALL_DAY(null),
    MORNING(TimeWindow.of(6, 0, 9, 0)),
    AFTER_SCHOOL(TimeWindow(13 * 60, TimeWindow.MINUTES_PER_DAY)),
    EVENING(TimeWindow(18 * 60, TimeWindow.MINUTES_PER_DAY)),
    ;

    companion object {
        /** The preset matching [window], or null for a custom window. */
        fun of(window: TimeWindow?): TaskTimeOfDay? = entries.firstOrNull { it.window == window }
    }
}

/** A parent confirmed [taskId] as done on [date]. */
data class TaskCompletion(
    val taskId: Long,
    val date: LocalDate,
    val confirmedAtMillis: Long,
)

/** The child reported [taskId] as done on [date]; a parent still has to confirm it. */
data class TaskDoneRequest(
    val taskId: Long,
    val date: LocalDate,
    val requestedAtMillis: Long,
)

data class TaskDayStatus(
    val task: ChoreTask,
    val isDone: Boolean,
    /** Reported as done by the child, not yet confirmed. */
    val isRequested: Boolean = false,
)

/** Effect of today's tasks on the access rules. */
data class TaskEffect(
    val openRequiredCount: Int,
    /** Extra minutes on every daily limit today: redeemed reward minutes plus a streak bonus. */
    val bonusMinutes: Int,
    /** Time until a window of an open required task starts or ends, which changes [openRequiredCount]. */
    val changesInMillis: Long? = null,
) {
    init {
        require(openRequiredCount >= 0) { "openRequiredCount must be >= 0: $openRequiredCount" }
        require(bonusMinutes >= 0) { "bonusMinutes must be >= 0: $bonusMinutes" }
        require(changesInMillis == null || changesInMillis >= 0L) {
            "changesInMillis must be >= 0: $changesInMillis"
        }
    }

    companion object {
        val NONE = TaskEffect(openRequiredCount = 0, bonusMinutes = 0)
    }
}
