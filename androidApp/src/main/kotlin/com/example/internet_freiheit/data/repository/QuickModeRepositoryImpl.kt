package com.example.internet_freiheit.data.repository

import com.example.internet_freiheit.data.local.db.dao.QuickModeStateDao
import com.example.internet_freiheit.data.local.db.entity.QuickModeStateEntity
import com.example.internet_freiheit.data.local.db.toDomain
import com.example.internet_freiheit.data.local.db.toEntity
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.QuickModeState
import com.example.internet_freiheit.domain.repository.QuickModeRepository
import com.example.internet_freiheit.domain.repository.TransactionRunner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class QuickModeRepositoryImpl @Inject constructor(
    private val dao: QuickModeStateDao,
    private val transaction: TransactionRunner,
) : QuickModeRepository {

    /** Serializes read-modify-write updates; always taken before the transaction, never inside one. */
    private val updateMutex = Mutex()

    override fun observeStates(): Flow<List<QuickModeState>> =
        dao.observeAll().map(::toFullStateList).distinctUntilChanged()

    override suspend fun getStates(): List<QuickModeState> =
        toFullStateList(dao.getAll())

    private fun toFullStateList(entities: List<QuickModeStateEntity>): List<QuickModeState> {
        val stored = entities.associate { it.mode to it.toDomain() }
        return QuickMode.entries.map { mode -> stored[mode] ?: QuickModeState.default(mode) }
    }

    override suspend fun getState(mode: QuickMode): QuickModeState =
        dao.get(mode)?.toDomain() ?: QuickModeState.default(mode)

    override suspend fun saveState(state: QuickModeState) = dao.upsert(state.toEntity())

    override suspend fun updateState(mode: QuickMode, transform: (QuickModeState) -> QuickModeState): QuickModeState =
        updateMutex.withLock {
            transaction.run {
                val current = getState(mode)
                val updated = transform(current)
                // An unchanged state is not written, so a periodic no-op update causes no database traffic.
                if (updated != current) dao.upsert(updated.toEntity())
                updated
            }
        }
}
