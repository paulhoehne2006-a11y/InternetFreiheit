package com.example.internet_freiheit.domain.repository

import com.example.internet_freiheit.domain.model.ChoreTask
import com.example.internet_freiheit.domain.model.TaskCompletion
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

interface TaskRepository {
    fun observeTasks(): Flow<List<ChoreTask>>

    suspend fun getTasks(): List<ChoreTask>

    fun observeCompletions(): Flow<List<TaskCompletion>>

    suspend fun getCompletions(date: LocalDate): List<TaskCompletion>

    /** Inserts a task with [ChoreTask.NEW_ID] or replaces an existing one. */
    suspend fun save(task: ChoreTask)

    suspend fun delete(taskId: Long)

    suspend fun confirm(completion: TaskCompletion)

    suspend fun undoConfirmation(taskId: Long, date: LocalDate)

    /** Drops confirmations and one-off tasks of days before [today]. */
    suspend fun deleteHistoryBefore(today: LocalDate)
}
