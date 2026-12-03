package com.example.internet_freiheit.data

import com.example.internet_freiheit.data.usage.ForegroundTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForegroundTrackerTest {
    private val hour = 60 * 60_000L

    @Test
    fun firstQueryLooksBackOneDay() {
        val tracker = ForegroundTracker()
        assertEquals(10 * hour - ForegroundTracker.INITIAL_LOOKBACK_MILLIS, tracker.windowStart(10 * hour))
    }

    @Test
    fun keepsAppOpenedLongAgoWhileNoNewEventsArrive() {
        val tracker = ForegroundTracker()
        tracker.windowStart(0L)
        tracker.onResumed("com.game", "Main")
        tracker.completed(0L)

        // Hours later the incremental range holds no events for the game any more.
        val start = tracker.windowStart(3 * hour)
        assertEquals(-ForegroundTracker.OVERLAP_MILLIS, start)
        tracker.completed(3 * hour)
        assertEquals("com.game", tracker.currentPackage)
    }

    @Test
    fun pauseOfOtherActivityDoesNotClear() {
        val tracker = ForegroundTracker()
        tracker.windowStart(0L)
        tracker.onResumed("com.game", "Main")
        tracker.onPaused("com.game", "Splash")
        assertEquals("com.game", tracker.currentPackage)
        tracker.onPaused("com.game", "Main")
        assertNull(tracker.currentPackage)
    }

    @Test
    fun replayingOverlappingEventsKeepsResult() {
        val tracker = ForegroundTracker()
        tracker.windowStart(0L)
        tracker.onResumed("com.a", "A")
        tracker.onPaused("com.a", "A")
        tracker.onResumed("com.b", "B")
        tracker.completed(1_000L)
        // The overlap feeds the last events again.
        tracker.windowStart(5_000L)
        tracker.onPaused("com.a", "A")
        tracker.onResumed("com.b", "B")
        assertEquals("com.b", tracker.currentPackage)
    }

    @Test
    fun clockGoingBackStartsOver() {
        val tracker = ForegroundTracker()
        tracker.windowStart(10 * hour)
        tracker.onResumed("com.game", "Main")
        tracker.completed(10 * hour)

        assertEquals(5 * hour - ForegroundTracker.INITIAL_LOOKBACK_MILLIS, tracker.windowStart(5 * hour))
        assertNull(tracker.currentPackage)
    }
}
