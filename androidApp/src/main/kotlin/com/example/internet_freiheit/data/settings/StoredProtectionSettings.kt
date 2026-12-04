package com.example.internet_freiheit.data.settings

import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.ProtectionSettings
import com.example.internet_freiheit.domain.model.TimeWindow
import kotlinx.serialization.Serializable

@Serializable
data class StoredProtectionSettings(
    val blockAllInternet: Boolean = false,
    val setupCompleted: Boolean = false,
    val breakReminderEnabled: Boolean = false,
    val holidayMode: Boolean = false,
    val categoryDailyLimitsMinutes: Map<String, Int> = emptyMap(),
    val breakUseMinutes: Int = ProtectionSettings.DEFAULT_BREAK_USE_MINUTES,
    val breakDurationMinutes: Int = ProtectionSettings.DEFAULT_BREAK_DURATION_MINUTES,
) {
    fun toDomain(): ProtectionSettings = ProtectionSettings(
        blockAllInternet = blockAllInternet,
        setupCompleted = setupCompleted,
        breakReminderEnabled = breakReminderEnabled,
        holidayMode = holidayMode,
        categoryDailyLimitsMinutes = categoryDailyLimitsMinutes.mapNotNull { (key, minutes) ->
            val category = runCatching { AppCategory.valueOf(key) }.getOrNull() ?: return@mapNotNull null
            if (minutes !in 1..TimeWindow.MINUTES_PER_DAY) return@mapNotNull null
            category to minutes
        }.toMap(),
        breakUseMinutes = breakUseMinutes.coerceIn(
            ProtectionSettings.MIN_BREAK_USE_MINUTES,
            ProtectionSettings.MAX_BREAK_USE_MINUTES,
        ),
        breakDurationMinutes = breakDurationMinutes.coerceIn(
            ProtectionSettings.MIN_BREAK_DURATION_MINUTES,
            ProtectionSettings.MAX_BREAK_DURATION_MINUTES,
        ),
    )

    companion object {
        fun fromDomain(settings: ProtectionSettings): StoredProtectionSettings = StoredProtectionSettings(
            blockAllInternet = settings.blockAllInternet,
            setupCompleted = settings.setupCompleted,
            breakReminderEnabled = settings.breakReminderEnabled,
            holidayMode = settings.holidayMode,
            categoryDailyLimitsMinutes = settings.categoryDailyLimitsMinutes
                .filterValues { it in 1..TimeWindow.MINUTES_PER_DAY }
                .mapKeys { (category, _) -> category.name },
            breakUseMinutes = settings.breakUseMinutes,
            breakDurationMinutes = settings.breakDurationMinutes,
        )
    }
}
