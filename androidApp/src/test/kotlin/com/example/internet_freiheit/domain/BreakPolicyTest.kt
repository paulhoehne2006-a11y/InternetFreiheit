package com.example.internet_freiheit.domain

import com.example.internet_freiheit.domain.model.BreakPolicy
import com.example.internet_freiheit.domain.model.BreakSnapshot
import com.example.internet_freiheit.domain.model.RestoredSession
import com.example.internet_freiheit.domain.model.BreakState
import org.junit.Assert.assertEquals
import org.junit.Test

class BreakPolicyTest {
    private val minute = 60_000L

    @Test
    fun cyclesBetweenUseAndBreak() {
        assertEquals(BreakState(0L, 45 * minute), BreakPolicy.state(sessionStartElapsed = 0L, nowElapsed = 0L))
        assertEquals(BreakState(0L, 1 * minute), BreakPolicy.state(0L, 44 * minute))
        assertEquals(BreakState(10 * minute, null), BreakPolicy.state(0L, 45 * minute))
        assertEquals(BreakState(1 * minute, null), BreakPolicy.state(0L, 54 * minute))
        assertEquals(BreakState(0L, 45 * minute), BreakPolicy.state(0L, 55 * minute))
    }

    @Test
    fun noSessionMeansNoBreak() {
        assertEquals(BreakState.NONE, BreakPolicy.state(sessionStartElapsed = null, nowElapsed = 99 * minute))
    }

    @Test
    fun restoreWithinSameBootKeepsElapsedTimes() {
        val snapshot = BreakSnapshot(bootCount = 4, sessionStartElapsed = 100L, screenOffElapsed = null, sessionStartWall = 5_000L, screenOffWall = null)
        assertEquals(RestoredSession(100L, null), BreakPolicy.restore(snapshot, bootCount = 4, nowElapsed = 900L, nowWall = 6_000L))
    }

    @Test
    fun restoreAfterRebootCarriesSessionOverByWallClock() {
        // Session started 30 min before switching off; the phone was off for 1 min and has been up 20 s.
        val offWall = 1_000 * minute
        val snapshot = BreakSnapshot(
            bootCount = 4,
            sessionStartElapsed = 50 * minute,
            screenOffElapsed = 80 * minute,
            sessionStartWall = offWall - 30 * minute,
            screenOffWall = offWall,
        )
        val nowWall = offWall + minute
        val restored = BreakPolicy.restore(snapshot, bootCount = 5, nowElapsed = 20_000L, nowWall = nowWall)
        assertEquals(RestoredSession(20_000L - 31 * minute, 20_000L - minute), restored)
        // Screen on again within the reset time: the running session continues.
        assertEquals(BreakState(0L, 14 * minute), BreakPolicy.state(restored.sessionStartElapsed, 20_000L))
    }

    @Test
    fun restoreAfterCrashWithScreenOnStartsOver() {
        val snapshot = BreakSnapshot(bootCount = 4, sessionStartElapsed = 0L, screenOffElapsed = null, sessionStartWall = 0L, screenOffWall = null)
        assertEquals(RestoredSession(null, null), BreakPolicy.restore(snapshot, bootCount = 5, nowElapsed = 0L, nowWall = 10 * minute))
    }

    @Test
    fun unknownBootCountTrustsOnlyWallClock() {
        val snapshot = BreakSnapshot(bootCount = -1, sessionStartElapsed = 999 * minute, screenOffElapsed = null, sessionStartWall = 0L, screenOffWall = null)
        assertEquals(RestoredSession(null, null), BreakPolicy.restore(snapshot, bootCount = -1, nowElapsed = 0L, nowWall = minute))
    }
}
