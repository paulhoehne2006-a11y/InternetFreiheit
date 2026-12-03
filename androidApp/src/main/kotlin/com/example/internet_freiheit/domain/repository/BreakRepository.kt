package com.example.internet_freiheit.domain.repository

import com.example.internet_freiheit.domain.model.BreakState

/** Tracks continuous screen time for the screen breaks. */
interface BreakRepository {
    /** [BreakState.NONE] while screen breaks are turned off. */
    fun currentState(): BreakState = stateIn(0L)

    /** The state [aheadMillis] from now if the screen stays on. */
    fun stateIn(aheadMillis: Long): BreakState
}
