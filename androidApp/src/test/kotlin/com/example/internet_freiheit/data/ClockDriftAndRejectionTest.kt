package com.example.internet_freiheit.data

import com.example.internet_freiheit.domain.model.ClockDriftPolicy
import com.example.internet_freiheit.domain.model.RejectionThrottle
import com.example.internet_freiheit.domain.model.RejectionThrottleSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockDriftAndRejectionTest {

    private val minute = 60_000L
    private val baseWall = 1_800_000_000_000L

    @Test
    fun unknownNegativeBootCountIsNeverTreatedAsSameBoot() {
        val unknownRef = ClockDriftPolicy.Reference(
            offsetMillis = baseWall,
            bootCount = RejectionThrottle.UNKNOWN_BOOT_COUNT,
            elapsedRealtime = 10_000L,
        )

        // Even with a huge wall-clock jump and identical negative bootCount (-1), sameBoot is false.
        val result = ClockDriftPolicy.check(
            reference = unknownRef,
            wallMillis = baseWall + 60 * minute + 20_000L,
            elapsedRealtime = 20_000L,
            bootCount = RejectionThrottle.UNKNOWN_BOOT_COUNT,
            trusted = false,
        )
        assertFalse(result.manualChange)
        assertEquals(baseWall + 60 * minute, result.reference.offsetMillis)

        // isWithinThreshold also rejects negative boot counts on either side.
        assertFalse(ClockDriftPolicy.isWithinThreshold(unknownRef, baseWall, bootCount = -1))
        assertFalse(ClockDriftPolicy.isWithinThreshold(unknownRef, baseWall, bootCount = 1))
        val validRef = ClockDriftPolicy.Reference(offsetMillis = baseWall, bootCount = 3, elapsedRealtime = 10_000L)
        assertFalse(ClockDriftPolicy.isWithinThreshold(validRef, baseWall, bootCount = -1))
        assertFalse(ClockDriftPolicy.isWithinThreshold(validRef, baseWall, bootCount = 4))
        assertTrue(ClockDriftPolicy.isWithinThreshold(validRef, baseWall + ClockDriftPolicy.LOCK_THRESHOLD_MILLIS, bootCount = 3))
        assertFalse(ClockDriftPolicy.isWithinThreshold(validRef, baseWall + ClockDriftPolicy.LOCK_THRESHOLD_MILLIS + 1L, bootCount = 3))
    }

    @Test
    fun detectsCumulativeDriftOverFiveMinutesAcrossSmallSteps() {
        val initial = ClockDriftPolicy.check(
            reference = null,
            wallMillis = baseWall + 1_000L,
            elapsedRealtime = 1_000L,
            bootCount = 5,
            trusted = true,
        )
        assertFalse(initial.manualChange)

        // Step 1: +2 minutes -> below threshold, original reference must be preserved.
        val step1 = ClockDriftPolicy.check(
            reference = initial.reference,
            wallMillis = baseWall + 2 * minute + 10_000L,
            elapsedRealtime = 10_000L,
            bootCount = 5,
            trusted = false,
        )
        assertFalse(step1.manualChange)
        assertEquals(initial.reference, step1.reference)

        // Step 2: +2 more minutes (cumulative +4 min) -> still below 5-min threshold, reference unchanged.
        val step2 = ClockDriftPolicy.check(
            reference = step1.reference,
            wallMillis = baseWall + 4 * minute + 20_000L,
            elapsedRealtime = 20_000L,
            bootCount = 5,
            trusted = false,
        )
        assertFalse(step2.manualChange)
        assertEquals(initial.reference, step2.reference)

        // Step 3: +1 more minute (exact 5-min threshold) -> still not triggered.
        val atThreshold = ClockDriftPolicy.check(
            reference = step2.reference,
            wallMillis = baseWall + 5 * minute + 30_000L,
            elapsedRealtime = 30_000L,
            bootCount = 5,
            trusted = false,
        )
        assertFalse(atThreshold.manualChange)
        assertEquals(initial.reference, atThreshold.reference)

        // Step 4: +1 ms beyond 5 minutes -> detected as manual change, reference re-anchored to current.
        val step4 = ClockDriftPolicy.check(
            reference = atThreshold.reference,
            wallMillis = baseWall + 5 * minute + 1L + 40_000L,
            elapsedRealtime = 40_000L,
            bootCount = 5,
            trusted = false,
        )
        assertTrue(step4.manualChange)
        assertEquals(baseWall + 5 * minute + 1L, step4.reference.offsetMillis)

        // Backward drift > 5 minutes is also detected.
        val backward = ClockDriftPolicy.check(
            reference = initial.reference,
            wallMillis = baseWall - 6 * minute + 50_000L,
            elapsedRealtime = 50_000L,
            bootCount = 5,
            trusted = false,
        )
        assertTrue(backward.manualChange)
    }

    @Test
    fun trustedUpdateReAnchorsReferenceWithoutFlaggingManualChange() {
        val ref = ClockDriftPolicy.Reference(offsetMillis = baseWall, bootCount = 2, elapsedRealtime = 5_000L)

        // Untrusted +10 min jump flags manual change.
        val untrusted = ClockDriftPolicy.check(
            reference = ref,
            wallMillis = baseWall + 10 * minute + 6_000L,
            elapsedRealtime = 6_000L,
            bootCount = 2,
            trusted = false,
        )
        assertTrue(untrusted.manualChange)

        // Trusted +10 min jump (e.g. NTP sync or parent present) does NOT flag and updates reference.
        val trusted = ClockDriftPolicy.check(
            reference = ref,
            wallMillis = baseWall + 10 * minute + 6_000L,
            elapsedRealtime = 6_000L,
            bootCount = 2,
            trusted = true,
        )
        assertFalse(trusted.manualChange)
        assertEquals(baseWall + 10 * minute, trusted.reference.offsetMillis)

        // Subsequent untrusted check near the new trusted offset passes cleanly.
        val followUp = ClockDriftPolicy.check(
            reference = trusted.reference,
            wallMillis = baseWall + 10 * minute + 1_000L + 7_000L,
            elapsedRealtime = 7_000L,
            bootCount = 2,
            trusted = false,
        )
        assertFalse(followUp.manualChange)
    }

    @Test
    fun rejectionThrottleCountsWithinTenMinuteWindowAndReportsOnNextWindow() {
        val window = 10 * minute
        val throttle = RejectionThrottle(windowMillis = window)

        // First rejection opens the window and logs with 0 suppressed.
        assertEquals(0, throttle.onRejected(nowElapsed = 1_000L))

        // Rejections inside the 10-minute window are suppressed.
        assertNull(throttle.onRejected(nowElapsed = 1_000L + 1 * minute))
        assertNull(throttle.onRejected(nowElapsed = 1_000L + 5 * minute))
        assertNull(throttle.onRejected(nowElapsed = 1_000L + window - 1L))

        // First rejection at or after 10 minutes opens a new window and reports the 3 suppressed ones.
        assertEquals(3, throttle.onRejected(nowElapsed = 1_000L + window))

        // Next window without intermediate rejections reports 0.
        assertEquals(0, throttle.onRejected(nowElapsed = 1_000L + 2 * window))
    }

    @Test
    fun rejectionThrottlePersistsAndRestoresStateAcrossReconstruction() {
        val window = 10 * minute
        var saved: RejectionThrottleSnapshot? = null
        val first = RejectionThrottle(
            windowMillis = window,
            onPersist = { saved = it },
        )

        assertEquals(0, first.onRejected(nowElapsed = 50_000L, bootCount = 7))
        assertNull(first.onRejected(nowElapsed = 50_000L + 2 * minute, bootCount = 7))
        assertNull(first.onRejected(nowElapsed = 50_000L + 4 * minute, bootCount = 7))

        val snapshot = saved
        assertNotNull(snapshot)
        assertEquals(50_000L, snapshot!!.windowStartElapsed)
        assertEquals(7, snapshot.windowBootCount)
        assertEquals(2, snapshot.suppressed)

        // Recreate throttle from persisted snapshot (e.g. after service restart in same boot).
        val restored = RejectionThrottle(
            windowMillis = window,
            initialWindowStart = snapshot.windowStartElapsed,
            initialBootCount = snapshot.windowBootCount,
            initialSuppressed = snapshot.suppressed,
            onPersist = { saved = it },
        )

        // Still inside the original 10-min window -> suppressed count becomes 3.
        assertNull(restored.onRejected(nowElapsed = 50_000L + 8 * minute, bootCount = 7))
        assertEquals(3, saved!!.suppressed)

        // After the 10-min window elapses -> logs and reports all 3 suppressed rejections.
        assertEquals(3, restored.onRejected(nowElapsed = 50_000L + window, bootCount = 7))
        assertEquals(0, saved.suppressed)

        // Reboot (different valid bootCount) resets the window immediately and flushes suppressed count.
        assertNull(restored.onRejected(nowElapsed = 50_000L + window + minute, bootCount = 7))
        assertEquals(1, restored.onRejected(nowElapsed = 5_000L, bootCount = 8))
    }
}
