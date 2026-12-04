package com.example.internet_freiheit.domain

import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.engine.DefaultRules
import com.example.internet_freiheit.domain.model.ClockDriftPolicy
import com.example.internet_freiheit.domain.model.RejectionThrottle
import com.example.internet_freiheit.domain.model.RewardPolicy
import com.example.internet_freiheit.domain.security.LockoutPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesAndPoliciesTest {
    private val minute = 60_000L

    @Test
    fun earningIsIdempotentAndCapped() {
        assertEquals(30, RewardPolicy.earnBooking(taskMinutes = 30, heldByTask = 0, balance = 0))
        assertEquals(0, RewardPolicy.earnBooking(taskMinutes = 30, heldByTask = 30, balance = 30))
        assertEquals(15, RewardPolicy.earnBooking(taskMinutes = 30, heldByTask = 15, balance = 15))
        assertEquals(10, RewardPolicy.earnBooking(taskMinutes = 30, heldByTask = 0, balance = RewardPolicy.MAX_BALANCE_MINUTES - 10))
    }

    @Test
    fun takingBackNeverTurnsTheBalanceNegative() {
        // Earned 30, redeemed 30: nothing left to take back, and a new confirmation pays nothing.
        assertEquals(0, RewardPolicy.revokeBooking(heldByTask = 30, balance = 0))
        assertEquals(0, RewardPolicy.earnBooking(taskMinutes = 30, heldByTask = 30, balance = 0))
        // Earned 30, redeemed 15: 15 are taken back; confirming again pays those 15 again.
        assertEquals(15, RewardPolicy.revokeBooking(heldByTask = 30, balance = 15))
        assertEquals(15, RewardPolicy.earnBooking(taskMinutes = 30, heldByTask = 15, balance = 0))
        assertEquals(30, RewardPolicy.revokeBooking(heldByTask = 30, balance = 100))
    }

    @Test
    fun clockSetInSmallStepsIsDetected() {
        var result = ClockDriftPolicy.check(null, wallMillis = 1_000 * minute, elapsedRealtime = 0L, bootCount = 1, trusted = false)
        assertFalse(result.manualChange)
        // Four steps of 2 minutes each, one per minute of real time.
        for (step in 1..4) {
            val elapsed = step * minute
            result = ClockDriftPolicy.check(result.reference, 1_000 * minute + elapsed + step * 2 * minute, elapsed, 1, trusted = false)
            assertEquals("step $step", step == 3, result.manualChange)
            if (result.manualChange) break
        }
    }

    @Test
    fun trustedClockAndRebootResetTheReference() {
        val start = ClockDriftPolicy.check(null, 0L, 0L, 1, trusted = false).reference
        assertFalse(ClockDriftPolicy.check(start, 60 * minute, minute, 1, trusted = true).manualChange)
        // After a reboot elapsedRealtime starts again; that is no clock change.
        assertFalse(ClockDriftPolicy.check(start, 500 * minute, minute, 2, trusted = false).manualChange)
        assertFalse(ClockDriftPolicy.check(start.copy(elapsedRealtime = 10 * minute), 500 * minute, minute, 1, trusted = false).manualChange)
    }

    @Test
    fun pinIsDisabledAfterFifteenAttempts() {
        assertEquals(15, LockoutPolicy.ATTEMPTS_UNTIL_DISABLED)
        assertFalse(LockoutPolicy.isDisabled(4))
        assertTrue(LockoutPolicy.isDisabled(5))
    }

    @Test
    fun rejectionsAreLoggedOncePerWindow() {
        val throttle = RejectionThrottle(windowMillis = 10 * minute)
        assertEquals(0, throttle.onRejected(0L))
        assertNull(throttle.onRejected(minute))
        assertNull(throttle.onRejected(2 * minute))
        assertEquals(2, throttle.onRejected(11 * minute))
    }

    @Test
    fun distractingAppsAreNeverAllowedByDefault() {
        // Snapchat registers as camera, but is social media.
        assertFalse(DefaultRules.suggestsAlwaysAllowed(AppCategory.SOCIAL_MEDIA, isToolApp = false, isPreinstalledCamera = true))
        assertFalse(DefaultRules.suggestsAlwaysAllowed(AppCategory.ENTERTAINMENT, isToolApp = true, isPreinstalledCamera = false))
        assertTrue(DefaultRules.suggestsAlwaysAllowed(AppCategory.UTILITY, isToolApp = false, isPreinstalledCamera = true))
        assertTrue(DefaultRules.suggestsAlwaysAllowed(AppCategory.COMMUNICATION, isToolApp = true, isPreinstalledCamera = false))
        assertFalse(DefaultRules.suggestsAlwaysAllowed(AppCategory.UTILITY, isToolApp = false, isPreinstalledCamera = false))
    }
}
