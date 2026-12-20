package com.example.internet_freiheit.domain.model

/** Where the child is in the cycle of screen time and forced breaks. */
data class BreakState(
    /** Remaining time of a running break; 0 = none. */
    val breakRemainingMillis: Long,
    /** Time until the next break starts; null while breaks are off or one is running. */
    val untilBreakMillis: Long?,
) {
    init {
        require(breakRemainingMillis >= 0L) { "breakRemainingMillis must be >= 0: $breakRemainingMillis" }
        require(untilBreakMillis == null || untilBreakMillis >= 0L) {
            "untilBreakMillis must be >= 0: $untilBreakMillis"
        }
    }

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

/** Lengths of the use and break phases the parents configured. */
data class BreakTimes(val useMillis: Long, val breakMillis: Long) {
    init {
        require(useMillis > 0L) { "useMillis must be > 0: $useMillis" }
        require(breakMillis > 0L) { "breakMillis must be > 0: $breakMillis" }
    }
}

/**
 * Screen session of the break tracker: when it started and since when the screen is off.
 *
 * Whether turning the screen on starts a new session depends on the configured [BreakTimes] (a
 * running break must be sat out). Screen changes that arrive before they are known, e.g. right
 * after a reboot, are therefore held back and replayed with them: deciding with the default times
 * could cut a longer configured break short. Not thread-safe; used from the main thread.
 */
class BreakSession(sessionStartElapsed: Long?, screenOffElapsed: Long?) {
    var sessionStartElapsed: Long? = sessionStartElapsed
        private set
    var screenOffElapsed: Long? = screenOffElapsed
        private set
    var times: BreakTimes? = null
        private set

    private val heldBack = ArrayDeque<Pair<Boolean, Long>>()

    /** The screen turned on or off at [nowElapsed]; true if the session changed. */
    fun onScreen(interactive: Boolean, nowElapsed: Long): Boolean {
        val current = times
        if (current == null) {
            if (heldBack.size == MAX_HELD_BACK) heldBack.removeFirst()
            heldBack.addLast(interactive to nowElapsed)
            return false
        }
        return apply(interactive, nowElapsed, current)
    }

    /** Takes over the configured [times]; the first ones also replay held-back screen changes. True if the session changed. */
    fun onTimes(times: BreakTimes): Boolean {
        this.times = times
        var changed = false
        while (heldBack.isNotEmpty()) {
            val (interactive, at) = heldBack.removeFirst()
            changed = apply(interactive, at, times) || changed
        }
        return changed
    }

    private fun apply(interactive: Boolean, nowElapsed: Long, times: BreakTimes): Boolean {
        if (!interactive) {
            screenOffElapsed = nowElapsed
            return true
        }
        if (BreakPolicy.shouldResetSession(sessionStartElapsed, screenOffElapsed, nowElapsed, times.useMillis, times.breakMillis)) {
            sessionStartElapsed = nowElapsed
        }
        screenOffElapsed = null
        return true
    }

    private companion object {
        /** Only reached if the settings never load; the oldest changes matter least then. */
        const val MAX_HELD_BACK = 32
    }
}

/**
 * Screen breaks: after [USE_MILLIS] (or a parent-configured duration) of continuous screen time,
 * distracting apps pause for [BREAK_MILLIS] (or the configured break duration). The screen being
 * off for [RESET_OFF_MILLIS] or longer starts a new session.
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
    fun state(
        sessionStartElapsed: Long?,
        nowElapsed: Long,
        useMillis: Long = USE_MILLIS,
        breakMillis: Long = BREAK_MILLIS,
    ): BreakState {
        require(useMillis > 0L) { "useMillis must be > 0: $useMillis" }
        require(breakMillis > 0L) { "breakMillis must be > 0: $breakMillis" }
        if (sessionStartElapsed == null || nowElapsed < sessionStartElapsed) return BreakState.NONE
        val cycleMillis = useMillis + breakMillis
        val phase = (nowElapsed - sessionStartElapsed) % cycleMillis
        return if (phase >= useMillis) {
            BreakState(breakRemainingMillis = cycleMillis - phase, untilBreakMillis = null)
        } else {
            BreakState(breakRemainingMillis = 0L, untilBreakMillis = useMillis - phase)
        }
    }

    /**
     * Whether turning the screen back on at [nowElapsed] after it was off since [screenOffElapsed]
     * starts a new session. If a forced break was already running at [screenOffElapsed], the screen
     * must stay off at least until that break ends (never shorter than [RESET_OFF_MILLIS]), so a
     * 5-minute screen-off cannot cut short a longer forced break.
     */
    fun shouldResetSession(
        sessionStartElapsed: Long?,
        screenOffElapsed: Long?,
        nowElapsed: Long,
        useMillis: Long = USE_MILLIS,
        breakMillis: Long = BREAK_MILLIS,
    ): Boolean {
        require(useMillis > 0L) { "useMillis must be > 0: $useMillis" }
        require(breakMillis > 0L) { "breakMillis must be > 0: $breakMillis" }
        if (sessionStartElapsed == null) return true
        if (screenOffElapsed == null) return false
        val stateAtOff = state(sessionStartElapsed, screenOffElapsed, useMillis = useMillis, breakMillis = breakMillis)
        val requiredOffMillis = if (stateAtOff.isOnBreak) {
            maxOf(RESET_OFF_MILLIS, stateAtOff.breakRemainingMillis)
        } else {
            RESET_OFF_MILLIS
        }
        return nowElapsed >= screenOffElapsed + requiredOffMillis
    }
}
