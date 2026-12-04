package com.example.internet_freiheit.domain

import com.example.internet_freiheit.domain.engine.QuickModeEvaluator
import com.example.internet_freiheit.domain.model.EvaluationTime
import com.example.internet_freiheit.domain.model.MonotonicTimer
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.QuickModeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class QuickModeScheduleTest {
    private val minute = 60_000L
    private val bedtime = QuickModeState.default(QuickMode.BEDTIME).copy(isScheduleEnabled = true) // 20:30 – 07:00

    private fun at(dateTime: LocalDateTime, elapsed: Long = 1_000_000L) = EvaluationTime(elapsed, 3, dateTime)

    @Test
    fun occurrenceStartDayFollowsTheEvening() {
        val evening = at(LocalDateTime.of(2026, 12, 2, 21, 0))
        val morning = at(LocalDateTime.of(2026, 12, 3, 6, 0))
        val wednesday = LocalDate.of(2026, 12, 2).toEpochDay()
        assertEquals(wednesday, QuickModeEvaluator.scheduleOccurrenceStartDay(bedtime, evening))
        assertEquals(wednesday, QuickModeEvaluator.scheduleOccurrenceStartDay(bedtime, morning))
        assertNull(QuickModeEvaluator.scheduleOccurrenceStartDay(bedtime, at(LocalDateTime.of(2026, 12, 3, 12, 0))))
    }

    @Test
    fun endingTonightKeepsTomorrowNight() {
        val skipped = bedtime.copy(scheduleSkippedEpochDay = LocalDate.of(2026, 12, 2).toEpochDay())
        assertNull(QuickModeEvaluator.evaluate(skipped, at(LocalDateTime.of(2026, 12, 2, 22, 0))))
        assertNull(QuickModeEvaluator.evaluate(skipped, at(LocalDateTime.of(2026, 12, 3, 6, 59))))
        assertNotNull(QuickModeEvaluator.evaluate(skipped, at(LocalDateTime.of(2026, 12, 3, 20, 30))))
    }

    @Test
    fun extendAddsToTheRemainingTime() {
        val running = QuickModeState.default(QuickMode.PUNISHMENT).copy(
            isActive = true,
            timer = MonotonicTimer.start(30 * minute, nowElapsedRealtime = 0L, bootCount = 3),
        )
        val now = at(LocalDateTime.of(2026, 12, 2, 12, 0), elapsed = 10 * minute)
        val extended = QuickModeEvaluator.extend(running, 15 * minute, now)!!
        assertEquals(35 * minute, extended.timer!!.remainingMillis(10 * minute, 3))
    }

    @Test
    fun extendNeedsARunningTimer() {
        val unlimited = QuickModeState.default(QuickMode.PUNISHMENT).copy(isActive = true)
        val now = at(LocalDateTime.of(2026, 12, 2, 12, 0))
        assertNull(QuickModeEvaluator.extend(unlimited, minute, now))
        assertNull(QuickModeEvaluator.extend(QuickModeState.default(QuickMode.LEARNING), minute, now))
    }
}
