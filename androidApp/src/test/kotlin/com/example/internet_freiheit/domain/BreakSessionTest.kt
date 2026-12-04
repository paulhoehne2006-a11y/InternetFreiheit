package com.example.internet_freiheit.domain

import com.example.internet_freiheit.domain.model.BreakPolicy
import com.example.internet_freiheit.domain.model.BreakSession
import com.example.internet_freiheit.domain.model.BreakTimes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BreakSessionTest {
    private val minute = 60_000L
    private val use60Break15 = BreakTimes(useMillis = 60 * minute, breakMillis = 15 * minute)

    @Test
    fun screenOnBeforeTheConfiguredTimesAreKnownCannotCutAConfiguredBreakShort() {
        // Restored after a reboot: the 60/15 break started at minute 60 and the screen went off at 61.
        val session = BreakSession(sessionStartElapsed = 0L, screenOffElapsed = 61 * minute)

        // The screen comes on 6 minutes later, before the parents' settings are loaded.
        assertFalse(session.onScreen(interactive = true, nowElapsed = 67 * minute))
        assertEquals(0L, session.sessionStartElapsed)

        // With 60/15 the break needs 14 more minutes off, so the session must go on (45/10 would reset it).
        session.onTimes(use60Break15)
        assertEquals(0L, session.sessionStartElapsed)
        assertNull(session.screenOffElapsed)
        assertEquals(8 * minute, BreakPolicy.state(0L, 67 * minute, use60Break15.useMillis, use60Break15.breakMillis).breakRemainingMillis)
    }

    @Test
    fun screenOnAfterTheTimesAreKnownStartsANewSessionWhenTheScreenWasOffLongEnough() {
        val session = BreakSession(sessionStartElapsed = 0L, screenOffElapsed = null)
        session.onTimes(use60Break15)

        assertTrue(session.onScreen(interactive = false, nowElapsed = 20 * minute))
        assertEquals(20 * minute, session.screenOffElapsed)
        assertTrue(session.onScreen(interactive = true, nowElapsed = 25 * minute))

        assertEquals(25 * minute, session.sessionStartElapsed)
        assertNull(session.screenOffElapsed)
    }

    @Test
    fun screenChangesHeldBackForTheTimesAreReplayedInOrderAtTheirOwnTimes() {
        val session = BreakSession(sessionStartElapsed = 0L, screenOffElapsed = 61 * minute)

        session.onScreen(interactive = true, nowElapsed = 67 * minute)
        session.onScreen(interactive = false, nowElapsed = 70 * minute)
        session.onScreen(interactive = true, nowElapsed = 90 * minute)
        assertEquals(0L, session.sessionStartElapsed)

        assertTrue(session.onTimes(use60Break15))

        // 67: break still running, no reset; 70: off during the break (5 min left); 90: off for 20 min -> new session.
        assertEquals(90 * minute, session.sessionStartElapsed)
        assertNull(session.screenOffElapsed)
    }

    @Test
    fun withoutAStoredSessionTheFirstScreenOnStartsOneOnceTheTimesAreKnown() {
        val session = BreakSession(sessionStartElapsed = null, screenOffElapsed = null)

        session.onScreen(interactive = true, nowElapsed = 3 * minute)
        assertNull(session.sessionStartElapsed)

        session.onTimes(BreakTimes(useMillis = 45 * minute, breakMillis = 10 * minute))
        assertEquals(3 * minute, session.sessionStartElapsed)
    }

    @Test
    fun laterTimeChangesKeepTheRunningSession() {
        val session = BreakSession(sessionStartElapsed = 5 * minute, screenOffElapsed = null)
        session.onTimes(use60Break15)

        assertFalse(session.onTimes(BreakTimes(useMillis = 30 * minute, breakMillis = 5 * minute)))
        assertEquals(5 * minute, session.sessionStartElapsed)
        assertEquals(30 * minute, session.times?.useMillis)
    }
}
