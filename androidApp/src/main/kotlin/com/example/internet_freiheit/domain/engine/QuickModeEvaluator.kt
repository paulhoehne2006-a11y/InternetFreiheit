package com.example.internet_freiheit.domain.engine

import com.example.internet_freiheit.domain.model.EvaluationTime
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.QuickModeState

/** A quick mode that is in effect right now. */
data class ActiveQuickMode(
    val mode: QuickMode,
    /** Remaining time of a manually started mode with a duration; null = until deactivated or schedule end. */
    val remainingMillis: Long?,
    /** End of the automatic schedule window, if the mode is active because of its schedule. */
    val scheduledEndMinuteOfDay: Int?,
)

object QuickModeEvaluator {

    fun activeModes(states: List<QuickModeState>, time: EvaluationTime): Map<QuickMode, ActiveQuickMode> =
        states.mapNotNull { evaluate(it, time) }.associateBy { it.mode }

    fun evaluate(state: QuickModeState, time: EvaluationTime): ActiveQuickMode? {
        if (state.isActive) {
            val timer = state.timer
            if (timer == null) return ActiveQuickMode(state.mode, remainingMillis = null, scheduledEndMinuteOfDay = null)
            val remaining = timer.remainingMillis(time.elapsedRealtime, time.bootCount)
            if (remaining > 0L) return ActiveQuickMode(state.mode, remainingMillis = remaining, scheduledEndMinuteOfDay = null)
        }
        val startDay = scheduleOccurrenceStartDay(state, time) ?: return null
        if (startDay == state.scheduleSkippedEpochDay) return null
        return ActiveQuickMode(state.mode, remainingMillis = null, scheduledEndMinuteOfDay = state.schedule?.endMinuteOfDay)
    }

    /** Start day (epoch day) of the schedule occurrence running now; null outside the schedule. */
    fun scheduleOccurrenceStartDay(state: QuickModeState, time: EvaluationTime): Long? {
        val schedule = state.schedule
        if (!state.isScheduleEnabled || schedule == null) return null
        val today = time.dateTime.toLocalDate().toEpochDay()
        return when {
            schedule.containsStartedToday(time.minuteOfDay) -> today
            schedule.containsStartedYesterday(time.minuteOfDay) -> today - 1
            else -> null
        }
    }

    /**
     * [state] with [extraMillis] more on its running timer, or null if the mode is not running with
     * a timer. The timer is checkpointed first, so the extension counts from now.
     */
    fun extend(state: QuickModeState, extraMillis: Long, time: EvaluationTime): QuickModeState? {
        val timer = state.timer ?: return null
        if (!state.isActive || timer.isExpired(time.elapsedRealtime, time.bootCount)) return null
        val current = timer.checkpoint(time.elapsedRealtime, time.bootCount)
        return state.copy(timer = current.copy(durationMillis = current.durationMillis + extraMillis))
    }

    /** True if the mode was manually activated with a duration that has run out. */
    fun isManualTimerExpired(state: QuickModeState, time: EvaluationTime): Boolean {
        val timer = state.timer ?: return false
        return state.isActive && timer.isExpired(time.elapsedRealtime, time.bootCount)
    }
}
