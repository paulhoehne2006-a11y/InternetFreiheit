package com.example.internet_freiheit.domain

import com.example.internet_freiheit.domain.model.MonotonicTimer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MonotonicTimerTest {

    @Test
    fun remainingDecreasesWithElapsedRealtime() {
        val timer = MonotonicTimer.start(durationMillis = 60_000, nowElapsedRealtime = 10_000, bootCount = 5)
        assertEquals(60_000, timer.remainingMillis(10_000, 5))
        assertEquals(30_000, timer.remainingMillis(40_000, 5))
        assertEquals(0, timer.remainingMillis(100_000, 5))
        assertTrue(timer.isExpired(70_000, 5))
    }

    @Test
    fun rebootDoesNotShortenTimer() {
        val timer = MonotonicTimer.start(durationMillis = 60_000, nowElapsedRealtime = 10_000, bootCount = 5)
        val checkpointed = timer.checkpoint(nowElapsedRealtime = 30_000, bootCount = 5)
        assertEquals(20_000, checkpointed.consumedMillis)

        // After reboot elapsedRealtime restarts; only checkpointed time counts as consumed.
        assertFalse(checkpointed.isSameBoot(nowElapsedRealtime = 5_000, bootCount = 6))
        assertEquals(40_000, checkpointed.remainingMillis(nowElapsedRealtime = 5_000, bootCount = 6))

        val rebased = checkpointed.checkpoint(nowElapsedRealtime = 5_000, bootCount = 6)
        assertEquals(30_000, rebased.remainingMillis(nowElapsedRealtime = 15_000, bootCount = 6))
    }

    @Test
    fun elapsedRealtimeGoingBackwardsIsTreatedAsReboot() {
        val timer = MonotonicTimer.start(durationMillis = 60_000, nowElapsedRealtime = 50_000, bootCount = -1)
        assertFalse(timer.isSameBoot(nowElapsedRealtime = 1_000, bootCount = -1))
        assertEquals(60_000, timer.remainingMillis(nowElapsedRealtime = 1_000, bootCount = -1))
    }
}
