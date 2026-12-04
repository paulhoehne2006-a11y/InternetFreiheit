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

/** Stored screen session, so a restart of the app or the device does not reset the break timer. */
data class BreakSnapshot(
    val bootCount: Int,
    val sessionStartElapsed: Long?,
    val screenOffElapsed: Long?,
    val sessionStartWall: Long?,
    val screenOffWall: Long?,
)

data class RestoredSession(val sessionStartElapsed: Long?, val screenOffElapsed: Long?)

/**
 * Screen breaks: after [USE_MILLIS] of continuous screen time, distracting apps pause for
 * [BREAK_MILLIS]. The screen being off for [RESET_OFF_MILLIS] or longer starts a new session.
 */
object BreakPolicy {
    const val USE_MILLIS = 45 * 60_000L
    const val BREAK_MILLIS = 10 * 60_000L
    const val RESET_OFF_MILLIS = 5 * 60_000L

    /**
     * Session start and screen-off time of [snapshot] as elapsedRealtime of the current boot. Within
     * the same boot they are taken over as they are; after a reboot they are carried over by the wall
     * clock, so switching the phone off and on does not start a new session.
     */
    fun restore(snapshot: BreakSnapshot, bootCount: Int, nowElapsed: Long, nowWall: Long): RestoredSession {
        // An unknown boot count (-1) cannot tell boots apart, so only the wall clock is trusted then.
        if (bootCount >= 0 && snapshot.bootCount == bootCount) return RestoredSession(snapshot.sessionStartElapsed, snapshot.screenOffElapsed)
        val startWall = snapshot.sessionStartWall ?: return RestoredSession(null, null)
        // Without a recorded screen-off the device died while in use: its downtime is unknown.
        val offWall = snapshot.screenOffWall ?: return RestoredSession(null, null)
        if (offWall > nowWall || startWall > offWall) return RestoredSession(null, null)
        return RestoredSession(
            sessionStartElapsed = nowElapsed - (nowWall - startWall),
            screenOffElapsed = nowElapsed - (nowWall - offWall),
        )
    }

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

    /**
     * Whether turning the screen back on at [nowElapsed] after it was off since [screenOffElapsed]
     * starts a new session. If a forced break was already running at [screenOffElapsed], the screen
     * must stay off at least until that break ends (never shorter than [RESET_OFF_MILLIS]), so a
     * 5-minute screen-off cannot cut short a 10-minute forced break.
     */
    fun shouldResetSession(sessionStartElapsed: Long?, screenOffElapsed: Long?, nowElapsed: Long): Boolean {
        if (sessionStartElapsed == null) return true
        if (screenOffElapsed == null) return false
        val stateAtOff = state(sessionStartElapsed, screenOffElapsed)
        val requiredOffMillis = if (stateAtOff.isOnBreak) {
            maxOf(RESET_OFF_MILLIS, stateAtOff.breakRemainingMillis)
        } else {
            RESET_OFF_MILLIS
        }
        return nowElapsed >= screenOffElapsed + requiredOffMillis
    }
}
