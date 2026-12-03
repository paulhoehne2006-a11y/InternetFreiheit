package com.example.internet_freiheit.domain.repository

import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.QuickModeState
import kotlinx.coroutines.flow.Flow

interface QuickModeRepository {
    /** Emits the state of every [QuickMode]; modes never saved are reported with their defaults. */
    fun observeStates(): Flow<List<QuickModeState>>

    suspend fun getState(mode: QuickMode): QuickModeState

    suspend fun saveState(state: QuickModeState)
}
