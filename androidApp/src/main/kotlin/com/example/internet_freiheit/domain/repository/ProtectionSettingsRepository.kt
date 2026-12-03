package com.example.internet_freiheit.domain.repository

import com.example.internet_freiheit.domain.model.ProtectionSettings
import kotlinx.coroutines.flow.Flow

interface ProtectionSettingsRepository {
    val settings: Flow<ProtectionSettings>

    suspend fun update(transform: (ProtectionSettings) -> ProtectionSettings)
}
