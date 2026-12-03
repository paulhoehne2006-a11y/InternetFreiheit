package com.example.internet_freiheit.data.repository

import com.example.internet_freiheit.data.local.db.dao.QuickModeStateDao
import com.example.internet_freiheit.data.local.db.toDomain
import com.example.internet_freiheit.data.local.db.toEntity
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.QuickModeState
import com.example.internet_freiheit.domain.repository.QuickModeRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class QuickModeRepositoryImpl @Inject constructor(
    private val dao: QuickModeStateDao,
) : QuickModeRepository {
    override fun observeStates(): Flow<List<QuickModeState>> =
        dao.observeAll().map { entities ->
            val stored = entities.associate { it.mode to it.toDomain() }
            QuickMode.entries.map { mode -> stored[mode] ?: QuickModeState.default(mode) }
        }

    override suspend fun getState(mode: QuickMode): QuickModeState =
        dao.get(mode)?.toDomain() ?: QuickModeState.default(mode)

    override suspend fun saveState(state: QuickModeState) = dao.upsert(state.toEntity())
}
