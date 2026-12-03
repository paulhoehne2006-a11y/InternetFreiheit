package com.example.internet_freiheit.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.example.internet_freiheit.data.local.db.entity.TamperLogEntryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TamperLogDao {
    @Query("SELECT * FROM tamper_log ORDER BY id DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<TamperLogEntryEntity>>

    @Query("SELECT * FROM tamper_log WHERE wall_clock_ms >= :fromWallClock ORDER BY id DESC")
    suspend fun getSince(fromWallClock: Long): List<TamperLogEntryEntity>

    @Insert
    suspend fun insert(entry: TamperLogEntryEntity): Long

    /** Keeps only the newest [keep] entries. */
    @Query("DELETE FROM tamper_log WHERE id NOT IN (SELECT id FROM tamper_log ORDER BY id DESC LIMIT :keep)")
    suspend fun trimTo(keep: Int)

    @Query("DELETE FROM tamper_log")
    suspend fun deleteAll()
}
