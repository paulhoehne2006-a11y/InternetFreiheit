package com.example.internet_freiheit.domain.repository

import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.model.TamperLogEntry
import kotlinx.coroutines.flow.Flow

interface TamperLogRepository {
    fun observeRecent(limit: Int): Flow<List<TamperLogEntry>>

    suspend fun log(type: TamperEventType, details: String? = null)

    suspend fun clear()
}
