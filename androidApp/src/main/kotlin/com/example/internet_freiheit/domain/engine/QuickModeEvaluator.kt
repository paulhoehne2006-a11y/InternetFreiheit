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
        val schedule = state.schedule
        if (state.isScheduleEnabled && schedule != null && schedule.contains(time.minuteOfDay)) {
            return ActiveQuickMode(state.mode, remainingMillis = null, scheduledEndMinuteOfDay = schedule.endMinuteOfDay)
        }
        return null
    }

    /** True if the mode was manually activated with a duration that has run out. */
    fun isManualTimerExpired(state: QuickModeState, time: EvaluationTime): Boolean {
        val timer = state.timer ?: return false
        return state.isActive && timer.isExpired(time.elapsedRealtime, time.bootCount)
    }
}
