package com.example.internet_freiheit.domain.repository

import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.model.TamperLogEntry
import kotlinx.coroutines.flow.Flow

interface TamperLogRepository {
    fun observeRecent(limit: Int): Flow<List<TamperLogEntry>>

    suspend fun log(type: TamperEventType, details: String? = null)

    /** Entries recorded at or after the wall-clock time [fromMillis]. */
    suspend fun entriesSince(fromMillis: Long): List<TamperLogEntry>

    suspend fun clear()
}
