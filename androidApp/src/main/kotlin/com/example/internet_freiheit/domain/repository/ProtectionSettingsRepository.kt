package com.example.internet_freiheit.domain.repository

import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.ProtectionSettings
import kotlinx.coroutines.flow.Flow

interface ProtectionSettingsRepository {
    val settings: Flow<ProtectionSettings>

    suspend fun update(transform: (ProtectionSettings) -> ProtectionSettings)

    suspend fun setHolidayMode(enabled: Boolean)

    /** Sets a shared daily limit in minutes for [category], or removes it when [minutes] is null or <= 0. */
    suspend fun setCategoryDailyLimit(category: AppCategory, minutes: Int?)
}
