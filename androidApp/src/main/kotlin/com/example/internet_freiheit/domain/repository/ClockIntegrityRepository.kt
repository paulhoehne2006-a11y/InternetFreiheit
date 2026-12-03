package com.example.internet_freiheit.domain.repository

import kotlinx.coroutines.flow.StateFlow

/**
 * Whether the system clock was set by hand while automatic time was off. Time windows, bedtime and
 * daily limits rely on the clock, so apps stay locked until a parent confirms the time is right.
 * Time zone changes (e.g. on holiday) never count.
 */
interface ClockIntegrityRepository {
    val clockChanged: StateFlow<Boolean>

    fun markChanged()

    /** A parent confirmed the current time, or automatic time is on again. */
    fun clear()
}
