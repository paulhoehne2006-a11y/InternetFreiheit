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

    /**
     * Sets screen-break intervals: continuous screen time before a break ([useMinutes], 15..180)
     * and break duration ([breakMinutes], 5..60).
     */
    suspend fun setBreakPolicy(useMinutes: Int, breakMinutes: Int) {
        require(useMinutes in ProtectionSettings.MIN_BREAK_USE_MINUTES..ProtectionSettings.MAX_BREAK_USE_MINUTES) {
            "useMinutes out of range: $useMinutes"
        }
        require(breakMinutes in ProtectionSettings.MIN_BREAK_DURATION_MINUTES..ProtectionSettings.MAX_BREAK_DURATION_MINUTES) {
            "breakMinutes out of range: $breakMinutes"
        }
        update { it.copy(breakUseMinutes = useMinutes, breakDurationMinutes = breakMinutes) }
    }
}
