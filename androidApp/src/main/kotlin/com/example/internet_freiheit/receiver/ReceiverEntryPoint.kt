package com.example.internet_freiheit.receiver

import com.example.internet_freiheit.data.system.GuardStateStore
import com.example.internet_freiheit.di.ApplicationScope
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.service.GuardHousekeeping
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope

/** Dependency access for system broadcast receivers that cannot use constructor injection. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReceiverEntryPoint {
    fun tamperLogRepository(): TamperLogRepository

    fun guardHousekeeping(): GuardHousekeeping

    fun guardStateStore(): GuardStateStore

    fun clockSource(): ClockSource

    @ApplicationScope
    fun applicationScope(): CoroutineScope
}
