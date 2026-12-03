package com.example.internet_freiheit.domain

import com.example.internet_freiheit.domain.engine.TaskEvaluator
import com.example.internet_freiheit.domain.model.ChoreTask
import com.example.internet_freiheit.domain.model.RewardPolicy
import com.example.internet_freiheit.domain.model.TaskCompletion
import com.example.internet_freiheit.domain.model.TaskDoneRequest
import com.example.internet_freiheit.domain.model.TaskEffect
import com.example.internet_freiheit.domain.model.TaskKind
import com.example.internet_freiheit.domain.model.TaskSchedule
import com.example.internet_freiheit.domain.model.TaskTimeOfDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class TaskEvaluatorTest {

    // 2026-12-02 is a Wednesday.
    private val wednesday = LocalDate.of(2026, 12, 2)

    private fun task(id: Long, kind: TaskKind, schedule: TaskSchedule, bonus: Int = 0, title: String = "Task $id") =
        ChoreTask(id, title, kind, bonus, schedule, createdAtMillis = 0L)

    @Test
    fun weeklyAndOneOffTasksAreDueOnlyOnTheirDays() {
        val tasks = listOf(
            task(1, TaskKind.REQUIRED, TaskSchedule.Weekly(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))),
            task(2, TaskKind.REQUIRED, TaskSchedule.Weekly(setOf(DayOfWeek.TUESDAY))),
            task(3, TaskKind.BONUS, TaskSchedule.Once(wednesday), bonus = 10),
            task(4, TaskKind.BONUS, TaskSchedule.Once(wednesday.plusDays(1)), bonus = 10),
        )
        assertEquals(listOf(1L, 3L), TaskEvaluator.dueOn(tasks, emptyList(), wednesday).map { it.task.id })
    }

    @Test
    fun confirmationOnlyCountsForItsOwnDay() {
        val weekly = task(1, TaskKind.REQUIRED, TaskSchedule.Weekly(DayOfWeek.entries.toSet()))
        val yesterday = TaskCompletion(1, wednesday.minusDays(1), confirmedAtMillis = 0L)
        val statuses = TaskEvaluator.dueOn(listOf(weekly), listOf(yesterday), wednesday)
        assertEquals(TaskEffect(openRequiredCount = 1, bonusMinutes = 0), TaskEvaluator.effect(statuses))
    }

    @Test
    fun bonusTasksGoToTheRewardAccountNotDirectlyToTheLimits() {
        val tasks = listOf(
            task(1, TaskKind.REQUIRED, TaskSchedule.Once(wednesday)),
            task(2, TaskKind.BONUS, TaskSchedule.Once(wednesday), bonus = 15),
        )
        val completions = listOf(TaskCompletion(1, wednesday, 0L), TaskCompletion(2, wednesday, 0L))
        val statuses = TaskEvaluator.dueOn(tasks, completions, wednesday)
        assertEquals(TaskEffect(openRequiredCount = 0, bonusMinutes = 0), TaskEvaluator.effect(statuses))
        assertEquals(TaskEffect(openRequiredCount = 0, bonusMinutes = 30), TaskEvaluator.effect(statuses, extraBonusMinutes = 30))
    }

    @Test
    fun reportedTaskStaysOpenUntilConfirmed() {
        val required = task(1, TaskKind.REQUIRED, TaskSchedule.Once(wednesday))
        val request = TaskDoneRequest(1, wednesday, requestedAtMillis = 0L)
        val reported = TaskEvaluator.dueOn(listOf(required), emptyList(), wednesday, listOf(request)).single()
        assertTrue(reported.isRequested)
        assertEquals(1, TaskEvaluator.effect(listOf(reported)).openRequiredCount)
        val confirmed = TaskEvaluator.dueOn(listOf(required), listOf(TaskCompletion(1, wednesday, 0L)), wednesday, listOf(request)).single()
        assertFalse(confirmed.isRequested)
    }

    private val daily = task(1, TaskKind.REQUIRED, TaskSchedule.Weekly(DayOfWeek.entries.toSet()))
    private val longAgo: (ChoreTask) -> LocalDate = { LocalDate.of(2026, 1, 1) }

    private fun doneOn(vararg daysBack: Long) = daysBack.map { TaskCompletion(1, wednesday.minusDays(it), 0L) }

    @Test
    fun streakCountsDaysInARowAndTodayOnceDone() {
        assertEquals(3, TaskEvaluator.streak(listOf(daily), doneOn(1, 2, 3, 5), wednesday, longAgo).days)
        assertEquals(4, TaskEvaluator.streak(listOf(daily), doneOn(0, 1, 2, 3, 5), wednesday, longAgo).days)
        // An open task today does not break the streak yet.
        assertEquals(0, TaskEvaluator.streak(listOf(daily), doneOn(2, 3), wednesday, longAgo).days)
    }

    @Test
    fun streakBonusNeedsSevenDaysUntilYesterday() {
        val six = TaskEvaluator.streak(listOf(daily), doneOn(0, 1, 2, 3, 4, 5, 6), wednesday, longAgo)
        assertEquals(7, six.days)
        assertEquals(0, six.bonusMinutesToday)
        val seven = TaskEvaluator.streak(listOf(daily), doneOn(1, 2, 3, 4, 5, 6, 7), wednesday, longAgo)
        assertEquals(RewardPolicy.STREAK_BONUS_MINUTES, seven.bonusMinutesToday)
    }

    @Test
    fun daysWithoutRequiredTasksAndTasksCreatedLaterAreNeutral() {
        val weekdaysOnly = task(1, TaskKind.REQUIRED, TaskSchedule.Weekly(setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY)))
        // Tue and Mon done, Thu to Sun not due, the Wednesday before done, then a miss.
        val streak = TaskEvaluator.streak(listOf(weekdaysOnly), doneOn(1, 2, 7), wednesday, longAgo)
        assertEquals(3, streak.days)
        val createdYesterday: (ChoreTask) -> LocalDate = { wednesday.minusDays(1) }
        assertEquals(1, TaskEvaluator.streak(listOf(daily), doneOn(1), wednesday, createdYesterday).days)
    }

    @Test
    fun requiredTaskLocksOnlyInsideItsTimeOfDay() {
        val evening = task(1, TaskKind.REQUIRED, TaskSchedule.Once(wednesday)).copy(window = TaskTimeOfDay.EVENING.window)
        val morning = task(2, TaskKind.REQUIRED, TaskSchedule.Once(wednesday)).copy(window = TaskTimeOfDay.MORNING.window)
        val statuses = TaskEvaluator.dueOn(listOf(evening, morning), emptyList(), wednesday)
        assertEquals(1, TaskEvaluator.effect(statuses, minuteOfDay = 7 * 60).openRequiredCount)
        assertEquals(0, TaskEvaluator.effect(statuses, minuteOfDay = 14 * 60).openRequiredCount)
        assertEquals(1, TaskEvaluator.effect(statuses, minuteOfDay = 19 * 60).openRequiredCount)
        assertEquals(9 * 60, TaskEvaluator.nextWindowChangeMinute(statuses, 7 * 60))
        assertEquals(18 * 60, TaskEvaluator.nextWindowChangeMinute(statuses, 14 * 60))
        assertNull(TaskEvaluator.nextWindowChangeMinute(statuses, 19 * 60))
    }

    @Test
    fun requiredTasksComeFirst() {
        val tasks = listOf(
            task(1, TaskKind.BONUS, TaskSchedule.Once(wednesday), bonus = 5, title = "A"),
            task(2, TaskKind.REQUIRED, TaskSchedule.Once(wednesday), title = "Z"),
        )
        assertEquals(listOf(2L, 1L), TaskEvaluator.dueOn(tasks, emptyList(), wednesday).map { it.task.id })
    }
}
