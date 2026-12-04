package com.example.internet_freiheit.data.local.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.example.internet_freiheit.data.local.db.entity.QuickModeStateEntity
import com.example.internet_freiheit.domain.model.QuickMode
import kotlinx.coroutines.flow.Flow

@Dao
interface QuickModeStateDao {
    @Query("SELECT * FROM quick_mode_states")
    fun observeAll(): Flow<List<QuickModeStateEntity>>

    @Query("SELECT * FROM quick_mode_states")
    suspend fun getAll(): List<QuickModeStateEntity>

    @Query("SELECT * FROM quick_mode_states WHERE mode = :mode")
    suspend fun get(mode: QuickMode): QuickModeStateEntity?

    @Upsert
    suspend fun upsert(state: QuickModeStateEntity)
}
