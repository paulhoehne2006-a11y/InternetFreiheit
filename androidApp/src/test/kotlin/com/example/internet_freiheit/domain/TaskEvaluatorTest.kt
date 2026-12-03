package com.example.internet_freiheit.domain

import com.example.internet_freiheit.domain.engine.TaskEvaluator
import com.example.internet_freiheit.domain.model.ChoreTask
import com.example.internet_freiheit.domain.model.TaskCompletion
import com.example.internet_freiheit.domain.model.TaskEffect
import com.example.internet_freiheit.domain.model.TaskKind
import com.example.internet_freiheit.domain.model.TaskSchedule
import org.junit.Assert.assertEquals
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
    fun onlyConfirmedBonusTasksAddMinutes() {
        val tasks = listOf(
            task(1, TaskKind.REQUIRED, TaskSchedule.Once(wednesday)),
            task(2, TaskKind.BONUS, TaskSchedule.Once(wednesday), bonus = 15),
            task(3, TaskKind.BONUS, TaskSchedule.Once(wednesday), bonus = 20),
        )
        val completions = listOf(
            TaskCompletion(1, wednesday, 0L),
            TaskCompletion(2, wednesday, 0L),
        )
        val effect = TaskEvaluator.effect(TaskEvaluator.dueOn(tasks, completions, wednesday))
        assertEquals(TaskEffect(openRequiredCount = 0, bonusMinutes = 15), effect)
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
