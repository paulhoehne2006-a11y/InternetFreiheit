package com.example.internet_freiheit.data.repository

import com.example.internet_freiheit.data.local.db.dao.TamperLogDao
import com.example.internet_freiheit.data.local.db.entity.TamperLogEntryEntity
import com.example.internet_freiheit.data.local.db.toDomain
import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.model.TamperLogEntry
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.domain.time.ClockSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TamperLogRepositoryImpl @Inject constructor(
    private val dao: TamperLogDao,
    private val clock: ClockSource,
) : TamperLogRepository {
    override fun observeRecent(limit: Int): Flow<List<TamperLogEntry>> =
        dao.observeRecent(limit).map { entities -> entities.map { it.toDomain() } }.distinctUntilChanged()

    override suspend fun log(type: TamperEventType, details: String?) {
        dao.insertAndTrim(
            TamperLogEntryEntity(
                type = type,
                wallClockMillis = clock.currentTimeMillis(),
                elapsedRealtimeMillis = clock.elapsedRealtime(),
                bootCount = clock.bootCount(),
                details = details,
            ),
            MAX_ENTRIES,
        )
    }

    override suspend fun entriesSince(fromMillis: Long): List<TamperLogEntry> = dao.getSince(fromMillis).map { it.toDomain() }

    override suspend fun clear() = dao.deleteAll()

    private companion object {
        const val MAX_ENTRIES = 1_000
    }
}
