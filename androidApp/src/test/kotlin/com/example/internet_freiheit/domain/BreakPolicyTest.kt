package com.example.internet_freiheit.domain

import com.example.internet_freiheit.domain.model.BreakPolicy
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
}
