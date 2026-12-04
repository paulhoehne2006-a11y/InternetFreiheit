package com.example.internet_freiheit.data.settings

import androidx.datastore.core.DataStore
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.ProtectionSettings
import com.example.internet_freiheit.domain.model.TimeWindow
import com.example.internet_freiheit.domain.repository.ProtectionSettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProtectionSettingsRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<StoredProtectionSettings>,
) : ProtectionSettingsRepository {

    override val settings: Flow<ProtectionSettings> =
        dataStore.data.map { it.toDomain() }.distinctUntilChanged()

    override suspend fun update(transform: (ProtectionSettings) -> ProtectionSettings) {
        dataStore.updateData { stored -> StoredProtectionSettings.fromDomain(transform(stored.toDomain())) }
    }

    override suspend fun setHolidayMode(enabled: Boolean) {
        update { it.copy(holidayMode = enabled) }
    }

    override suspend fun setCategoryDailyLimit(category: AppCategory, minutes: Int?) {
        val validated = minutes?.takeIf { it > 0 }?.coerceAtMost(TimeWindow.MINUTES_PER_DAY)
        update { current ->
            val updated = if (validated == null) {
                current.categoryDailyLimitsMinutes - category
            } else {
                current.categoryDailyLimitsMinutes + (category to validated)
            }
            current.copy(categoryDailyLimitsMinutes = updated)
        }
    }

    override suspend fun setBreakPolicy(useMinutes: Int, breakMinutes: Int) {
        require(useMinutes in ProtectionSettings.MIN_BREAK_USE_MINUTES..ProtectionSettings.MAX_BREAK_USE_MINUTES) {
            "useMinutes out of range: $useMinutes"
        }
        require(breakMinutes in ProtectionSettings.MIN_BREAK_DURATION_MINUTES..ProtectionSettings.MAX_BREAK_DURATION_MINUTES) {
            "breakMinutes out of range: $breakMinutes"
        }
        update { it.copy(breakUseMinutes = useMinutes, breakDurationMinutes = breakMinutes) }
    }
}
