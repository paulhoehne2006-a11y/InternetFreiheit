package com.example.internet_freiheit.domain.model

/** Where the child is in the cycle of screen time and forced breaks. */
data class BreakState(
    /** Remaining time of a running break; 0 = none. */
    val breakRemainingMillis: Long,
    /** Time until the next break starts; null while breaks are off or one is running. */
    val untilBreakMillis: Long?,
) {
    val isOnBreak: Boolean
        get() = breakRemainingMillis > 0L

    companion object {
        val NONE = BreakState(breakRemainingMillis = 0L, untilBreakMillis = null)
    }
}

/**
 * Screen breaks: after [USE_MILLIS] of continuous screen time, distracting apps pause for
 * [BREAK_MILLIS]. The screen being off for [RESET_OFF_MILLIS] or longer starts a new session.
 */
object BreakPolicy {
    const val USE_MILLIS = 45 * 60_000L
    const val BREAK_MILLIS = 10 * 60_000L
    const val RESET_OFF_MILLIS = 5 * 60_000L

    /** Repeats use and break phases from [sessionStartElapsed] on. */
    fun state(sessionStartElapsed: Long?, nowElapsed: Long): BreakState {
        if (sessionStartElapsed == null || nowElapsed < sessionStartElapsed) return BreakState.NONE
        val phase = (nowElapsed - sessionStartElapsed) % (USE_MILLIS + BREAK_MILLIS)
        return if (phase >= USE_MILLIS) {
            BreakState(breakRemainingMillis = USE_MILLIS + BREAK_MILLIS - phase, untilBreakMillis = null)
        } else {
            BreakState(breakRemainingMillis = 0L, untilBreakMillis = USE_MILLIS - phase)
        }
    }
}
