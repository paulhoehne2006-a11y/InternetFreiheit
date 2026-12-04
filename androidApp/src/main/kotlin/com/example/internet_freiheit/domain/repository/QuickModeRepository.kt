package com.example.internet_freiheit.domain.repository

import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.QuickModeState
import kotlinx.coroutines.flow.Flow

interface QuickModeRepository {
    /** Emits the state of every [QuickMode]; modes never saved are reported with their defaults. */
    fun observeStates(): Flow<List<QuickModeState>>

    suspend fun getState(mode: QuickMode): QuickModeState

    suspend fun saveState(state: QuickModeState)

    /**
     * Atomic read-modify-write of one mode: [transform] gets the stored state (or the default) and
     * its result is saved, with no other update of any mode in between. [transform] must be quick
     * and free of side effects; it may run while a lock and a database transaction are held.
     *
     * @return the saved state.
     */
    suspend fun updateState(mode: QuickMode, transform: (QuickModeState) -> QuickModeState): QuickModeState
}
