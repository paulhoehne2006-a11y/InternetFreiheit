package com.example.internet_freiheit.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.example.internet_freiheit.data.local.db.entity.RewardEntryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RewardDao {
    @Query("SELECT COALESCE(SUM(minutes), 0) FROM reward_entries")
    fun observeBalance(): Flow<Int>

    @Query("SELECT COALESCE(SUM(minutes), 0) FROM reward_entries")
    suspend fun balance(): Int

    /** Minutes redeemed on [epochDay], as a positive number. Take-backs of a task (with task id) do not count. */
    @Query("SELECT COALESCE(-SUM(minutes), 0) FROM reward_entries WHERE epoch_day = :epochDay AND minutes < 0 AND task_id IS NULL")
    suspend fun redeemedOn(epochDay: Long): Int

    @Query("SELECT COALESCE(-SUM(minutes), 0) FROM reward_entries WHERE epoch_day = :epochDay AND minutes < 0 AND task_id IS NULL")
    fun observeRedeemedOn(epochDay: Long): Flow<Int>

    /** Net minutes [taskId] holds for [epochDay]: earned minus taken back. */
    @Query("SELECT COALESCE(SUM(minutes), 0) FROM reward_entries WHERE task_id = :taskId AND epoch_day = :epochDay")
    suspend fun heldByTask(taskId: Long, epochDay: Long): Int

    @Insert
    suspend fun insert(entry: RewardEntryEntity)

    @Query("SELECT COALESCE(SUM(minutes), 0) FROM reward_entries WHERE epoch_day < :cutoffEpochDay")
    suspend fun sumBefore(cutoffEpochDay: Long): Int

    @Query("DELETE FROM reward_entries WHERE epoch_day < :cutoffEpochDay")
    suspend fun deleteBefore(cutoffEpochDay: Long)

    /**
     * Folds all entries before [cutoffEpochDay] into one carry-over entry (no task, the day before
     * the cutoff) so the balance stays the same while the table stays small.
     */
    @Transaction
    suspend fun compactBefore(cutoffEpochDay: Long) {
        val sum = sumBefore(cutoffEpochDay)
        deleteBefore(cutoffEpochDay)
        if (sum != 0) {
            insert(RewardEntryEntity(epochDay = cutoffEpochDay - 1, minutes = sum, taskId = null, createdAtMillis = cutoffEpochDay * 86_400_000L))
        }
    }
}
