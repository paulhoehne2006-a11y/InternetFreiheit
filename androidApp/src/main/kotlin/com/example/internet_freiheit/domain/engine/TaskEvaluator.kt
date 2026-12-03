package com.example.internet_freiheit.domain.engine

import com.example.internet_freiheit.domain.model.ChoreTask
import com.example.internet_freiheit.domain.model.TaskCompletion
import com.example.internet_freiheit.domain.model.TaskDayStatus
import com.example.internet_freiheit.domain.model.TaskEffect
import com.example.internet_freiheit.domain.model.TaskKind
import java.time.LocalDate

object TaskEvaluator {

    /** Tasks due on [date] with their status; required tasks first, then by title. */
    fun dueOn(tasks: List<ChoreTask>, completions: List<TaskCompletion>, date: LocalDate): List<TaskDayStatus> {
        val done = completions.filter { it.date == date }.mapTo(HashSet()) { it.taskId }
        return tasks
            .filter { it.isDueOn(date) }
            .sortedWith(compareBy({ it.kind.ordinal }, { it.title.lowercase() }))
            .map { TaskDayStatus(it, isDone = it.id in done) }
    }

    fun effect(statuses: List<TaskDayStatus>): TaskEffect = TaskEffect(
        openRequiredCount = statuses.count { it.task.kind == TaskKind.REQUIRED && !it.isDone },
        bonusMinutes = statuses.filter { it.task.kind == TaskKind.BONUS && it.isDone }.sumOf { it.task.bonusMinutes },
    )
}
