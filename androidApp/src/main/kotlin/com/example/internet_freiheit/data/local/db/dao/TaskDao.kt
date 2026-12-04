package com.example.internet_freiheit.data.local.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.example.internet_freiheit.data.local.db.entity.TaskCompletionEntity
import com.example.internet_freiheit.data.local.db.entity.TaskDoneRequestEntity
import com.example.internet_freiheit.data.local.db.entity.TaskEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY created_at")
    fun observeTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks ORDER BY created_at")
    suspend fun getTasks(): List<TaskEntity>

    @Upsert
    suspend fun upsert(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM task_done_requests")
    fun observeDoneRequests(): Flow<List<TaskDoneRequestEntity>>

    @Upsert
    suspend fun upsertDoneRequest(request: TaskDoneRequestEntity)

    @Query("DELETE FROM task_done_requests WHERE task_id = :taskId AND epoch_day = :epochDay")
    suspend fun deleteDoneRequest(taskId: Long, epochDay: Long)

    @Query("DELETE FROM task_done_requests WHERE epoch_day < :epochDay")
    suspend fun deleteDoneRequestsBefore(epochDay: Long)

    @Query("SELECT * FROM task_completions WHERE epoch_day >= :fromEpochDay")
    suspend fun getCompletionsSince(fromEpochDay: Long): List<TaskCompletionEntity>

    /** All stored confirmations; old ones are removed daily, so the table stays small. */
    @Query("SELECT * FROM task_completions")
    fun observeCompletions(): Flow<List<TaskCompletionEntity>>

    @Query("SELECT * FROM task_completions WHERE epoch_day = :epochDay")
    suspend fun getCompletions(epochDay: Long): List<TaskCompletionEntity>

    @Upsert
    suspend fun upsertCompletion(completion: TaskCompletionEntity)

    @Query("DELETE FROM task_completions WHERE task_id = :taskId AND epoch_day = :epochDay")
    suspend fun deleteCompletion(taskId: Long, epochDay: Long)

    /** Removes confirmations before [epochDay]; they are not needed any more. */
    @Query("DELETE FROM task_completions WHERE epoch_day < :epochDay")
    suspend fun deleteCompletionsBefore(epochDay: Long)

    /** Removes one-off tasks whose day is over. */
    @Query("DELETE FROM tasks WHERE once_epoch_day IS NOT NULL AND once_epoch_day < :epochDay")
    suspend fun deleteOneOffTasksBefore(epochDay: Long)

    /** Removes old history in one transaction: confirmations and one-off tasks before [cutoffEpochDay], done requests before [todayEpochDay]. */
    @Transaction
    suspend fun deleteHistoryBefore(cutoffEpochDay: Long, todayEpochDay: Long) {
        deleteCompletionsBefore(cutoffEpochDay)
        deleteOneOffTasksBefore(cutoffEpochDay)
        deleteDoneRequestsBefore(todayEpochDay)
    }
}
