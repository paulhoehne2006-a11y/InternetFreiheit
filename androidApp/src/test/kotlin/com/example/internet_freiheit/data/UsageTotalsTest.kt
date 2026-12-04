package com.example.internet_freiheit.data

import android.app.usage.UsageEvents
import com.example.internet_freiheit.data.usage.UsageEventRecord
import com.example.internet_freiheit.data.usage.computeForegroundTotals
import org.junit.Assert.assertEquals
import org.junit.Test

class UsageTotalsTest {

    @Test
    fun appAlreadyOpenBeforeMidnightRunsUntilEndWithoutEvents() {
        val start = 1_000_000L
        val end = start + 30 * 60_000L

        val totals = computeForegroundTotals(
            events = emptyList(),
            start = start,
            end = end,
            initiallyOpenPackage = "com.example.game",
        )

        assertEquals(mapOf("com.example.game" to 30 * 60_000L), totals)
    }

    @Test
    fun initiallyOpenAppClosesCleanlyOnPauseWithoutDoubleCounting() {
        val start = 1_000_000L
        val end = start + 60_000L
        val events = listOf(
            UsageEventRecord(
                packageName = "com.example.game",
                className = "com.example.game.MainActivity",
                eventType = UsageEvents.Event.ACTIVITY_PAUSED,
                timeStamp = start + 15_000L,
            ),
            UsageEventRecord(
                packageName = "com.example.game",
                className = "com.example.game.MainActivity",
                eventType = UsageEvents.Event.ACTIVITY_RESUMED,
                timeStamp = start + 40_000L,
            ),
            UsageEventRecord(
                packageName = "com.example.game",
                className = "com.example.game.MainActivity",
                eventType = UsageEvents.Event.ACTIVITY_PAUSED,
                timeStamp = start + 50_000L,
            ),
        )

        val totals = computeForegroundTotals(
            events = events,
            start = start,
            end = end,
            initiallyOpenPackage = "com.example.game",
        )

        assertEquals(mapOf("com.example.game" to 25_000L), totals)
    }

    @Test
    fun screenNonInteractiveAndKeyguardShownEndOpenSessionsWithoutPhantomTime() {
        val start = 500_000L
        val end = start + 120_000L

        val screenOffEvents = listOf(
            UsageEventRecord(
                packageName = "com.example.video",
                className = "PlayerActivity",
                eventType = UsageEvents.Event.ACTIVITY_RESUMED,
                timeStamp = start + 10_000L,
            ),
            UsageEventRecord(
                packageName = "android",
                className = null,
                eventType = UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                timeStamp = start + 40_000L,
            ),
        )
        assertEquals(
            mapOf("com.example.video" to 30_000L),
            computeForegroundTotals(screenOffEvents, start, end),
        )

        val keyguardEvents = listOf(
            UsageEventRecord(
                packageName = "com.example.browser",
                className = "BrowserActivity",
                eventType = UsageEvents.Event.ACTIVITY_RESUMED,
                timeStamp = start + 5_000L,
            ),
            UsageEventRecord(
                packageName = "android",
                className = null,
                eventType = UsageEvents.Event.KEYGUARD_SHOWN,
                timeStamp = start + 25_000L,
            ),
        )
        assertEquals(
            mapOf("com.example.browser" to 20_000L),
            computeForegroundTotals(keyguardEvents, start, end),
        )
    }

    @Test
    fun simultaneousActivitiesOfSameAppAreMergedWithoutDoubleCounting() {
        val start = 100_000L
        val end = start + 100_000L
        val events = listOf(
            // Split-screen / PiP: two activities of com.example.video overlap across [10k, 50k]
            UsageEventRecord("com.example.video", "MainActivity", UsageEvents.Event.ACTIVITY_RESUMED, start + 10_000L),
            UsageEventRecord("com.example.video", "PipActivity", UsageEvents.Event.ACTIVITY_RESUMED, start + 20_000L),
            UsageEventRecord("com.example.video", "MainActivity", UsageEvents.Event.ACTIVITY_PAUSED, start + 35_000L),
            UsageEventRecord("com.example.video", "PipActivity", UsageEvents.Event.ACTIVITY_PAUSED, start + 50_000L),
            // Plus a separate later session [70k, 80k]
            UsageEventRecord("com.example.video", "MainActivity", UsageEvents.Event.ACTIVITY_RESUMED, start + 70_000L),
            UsageEventRecord("com.example.video", "MainActivity", UsageEvents.Event.ACTIVITY_PAUSED, start + 80_000L),
        )

        val totals = computeForegroundTotals(events, start, end)

        // Merged [10k, 50k] = 40k plus [70k, 80k] = 10k -> 50k (never 25k + 30k + 10k = 65k).
        assertEquals(mapOf("com.example.video" to 50_000L), totals)
    }

    @Test
    fun userInteractionBeforePauseDoesNotBreakPreMidnightAttribution() {
        val start = 200_000L
        val end = start + 60_000L
        val events = listOf(
            // USER_INTERACTION must not mark the activity key as already seen before its first pause.
            UsageEventRecord("com.example.reader", "ReaderActivity", UsageEvents.Event.USER_INTERACTION, start + 5_000L),
            UsageEventRecord("com.example.reader", "ReaderActivity", UsageEvents.Event.ACTIVITY_PAUSED, start + 20_000L),
            // A duplicate pause/stop afterwards must NOT re-attribute from start again.
            UsageEventRecord("com.example.reader", "ReaderActivity", UsageEvents.Event.ACTIVITY_STOPPED, start + 25_000L),
        )

        val totals = computeForegroundTotals(events, start, end)

        assertEquals(mapOf("com.example.reader" to 20_000L), totals)
    }

    @Test
    fun invalidOrEmptyRangeReturnsEmptyMap() {
        val start = 10_000L
        val events = listOf(
            UsageEventRecord("com.example.game", "Main", UsageEvents.Event.ACTIVITY_RESUMED, start),
        )
        assertEquals(emptyMap<String, Long>(), computeForegroundTotals(events, start, start, "com.example.game"))
        assertEquals(emptyMap<String, Long>(), computeForegroundTotals(events, start, start - 1L, "com.example.game"))
    }
}
