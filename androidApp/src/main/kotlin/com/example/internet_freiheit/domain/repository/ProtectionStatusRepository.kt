package com.example.internet_freiheit.domain.repository

import com.example.internet_freiheit.domain.model.ProtectionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface ProtectionStatusRepository {
    fun currentStatus(): ProtectionStatus

    suspend fun fetchStatus(): ProtectionStatus = withContext(Dispatchers.IO) { currentStatus() }
}
