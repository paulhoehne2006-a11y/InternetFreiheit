package com.example.internet_freiheit.data.repository

import com.example.internet_freiheit.data.local.db.dao.TaskDao
import com.example.internet_freiheit.data.local.db.toDomain
import com.example.internet_freiheit.data.local.db.toEntity
import com.example.internet_freiheit.domain.model.ChoreTask
import com.example.internet_freiheit.domain.model.TaskCompletion
import com.example.internet_freiheit.domain.model.TaskDoneRequest
import com.example.internet_freiheit.domain.repository.TaskRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TaskRepositoryImpl @Inject constructor(
    private val dao: TaskDao,
) : TaskRepository {

    override fun observeTasks(): Flow<List<ChoreTask>> = dao.observeTasks().map { list -> list.map { it.toDomain() } }.distinctUntilChanged()

    override suspend fun getTasks(): List<ChoreTask> = dao.getTasks().map { it.toDomain() }

    override fun observeCompletions(): Flow<List<TaskCompletion>> =
        dao.observeCompletions().map { list -> list.map { it.toDomain() } }.distinctUntilChanged()

    override suspend fun getCompletions(date: LocalDate): List<TaskCompletion> =
        dao.getCompletions(date.toEpochDay()).map { it.toDomain() }

    override suspend fun save(task: ChoreTask) = dao.upsert(task.toEntity())

    override suspend fun delete(taskId: Long) = dao.delete(taskId)

    override suspend fun confirm(completion: TaskCompletion) = dao.upsertCompletion(completion.toEntity())

    override suspend fun undoConfirmation(taskId: Long, date: LocalDate) = dao.deleteCompletion(taskId, date.toEpochDay())

    override suspend fun getCompletionsSince(from: LocalDate): List<TaskCompletion> =
        dao.getCompletionsSince(from.toEpochDay()).map { it.toDomain() }

    override fun observeDoneRequests(): Flow<List<TaskDoneRequest>> =
        dao.observeDoneRequests().map { list -> list.map { it.toDomain() } }.distinctUntilChanged()

    override suspend fun requestDone(request: TaskDoneRequest) = dao.upsertDoneRequest(request.toEntity())

    override suspend fun withdrawDoneRequest(taskId: Long, date: LocalDate) = dao.deleteDoneRequest(taskId, date.toEpochDay())

    override suspend fun deleteHistoryBefore(cutoff: LocalDate, today: LocalDate) {
        dao.deleteHistoryBefore(cutoff.toEpochDay(), today.toEpochDay())
    }
}
