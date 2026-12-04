package com.example.internet_freiheit.domain.model

/** Why an app is currently not usable. Shown to the child on the lock overlay. */
sealed interface BlockReason {
    data object AppBlocked : BlockReason

    /** App is limited to [window] today and the current time lies outside of it. */
    data class OutsideTimeWindow(val window: TimeWindow) : BlockReason

    /** App has no allowed time window on the current day type (weekday/weekend). */
    data object NotAllowedToday : BlockReason

    data class DailyLimitReached(val limitMinutes: Int) : BlockReason

    data class CategoryLimitReached(val category: AppCategory, val limitMinutes: Int) : BlockReason

    data class LearningMode(val remainingMillis: Long?) : BlockReason

    /** [endMinuteOfDay] is set when the bedtime comes from the automatic schedule. */
    data class Bedtime(val endMinuteOfDay: Int?, val remainingMillis: Long?) : BlockReason

    data class Punishment(val remainingMillis: Long?) : BlockReason

    /** Required tasks of today are not confirmed yet. */
    data class TasksOpen(val openCount: Int) : BlockReason

    /** Screen break after long continuous use. */
    data class ScreenBreak(val remainingMillis: Long) : BlockReason

    /** The system clock was set by hand; locked until a parent confirms the time. */
    data object ClockChanged : BlockReason
}

sealed interface AccessDecision {
    data object Allowed : AccessDecision

    data class Blocked(val reason: BlockReason) : AccessDecision
}
