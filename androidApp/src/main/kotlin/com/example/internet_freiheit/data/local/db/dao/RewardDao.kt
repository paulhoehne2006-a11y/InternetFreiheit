package com.example.internet_freiheit.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.example.internet_freiheit.data.local.db.entity.RewardEntryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RewardDao {
    @Query("SELECT COALESCE(SUM(minutes), 0) FROM reward_entries")
    fun observeBalance(): Flow<Int>

    @Query("SELECT COALESCE(SUM(minutes), 0) FROM reward_entries")
    suspend fun balance(): Int

    /** Minutes redeemed on [epochDay], as a positive number. */
    @Query("SELECT COALESCE(-SUM(minutes), 0) FROM reward_entries WHERE epoch_day = :epochDay AND minutes < 0")
    suspend fun redeemedOn(epochDay: Long): Int

    @Query("SELECT COALESCE(-SUM(minutes), 0) FROM reward_entries WHERE epoch_day = :epochDay AND minutes < 0")
    fun observeRedeemedOn(epochDay: Long): Flow<Int>

    @Insert
    suspend fun insert(entry: RewardEntryEntity)

    @Query("DELETE FROM reward_entries WHERE task_id = :taskId AND epoch_day = :epochDay")
    suspend fun deleteEarned(taskId: Long, epochDay: Long)
}
