package com.example.internet_freiheit.domain.model

/** Parent-configured global protection options. */
data class ProtectionSettings(
    val blockAllInternet: Boolean = false,
    /** The first-run setup assistant was finished. */
    val setupCompleted: Boolean = false,
    /** Distracting apps pause for a while after long continuous screen time. */
    val breakReminderEnabled: Boolean = false,
    /** Holiday mode: uses weekend rules for app daily limits and time windows. */
    val holidayMode: Boolean = false,
    /** Shared daily limit in minutes per app category; absent categories have no shared budget. */
    val categoryDailyLimitsMinutes: Map<AppCategory, Int> = emptyMap(),
    /** Continuous screen time in minutes before a forced break starts. */
    val breakUseMinutes: Int = DEFAULT_BREAK_USE_MINUTES,
    /** Duration of each forced break in minutes. */
    val breakDurationMinutes: Int = DEFAULT_BREAK_DURATION_MINUTES,
) {
    init {
        require(breakUseMinutes in MIN_BREAK_USE_MINUTES..MAX_BREAK_USE_MINUTES) {
            "breakUseMinutes out of range: $breakUseMinutes"
        }
        require(breakDurationMinutes in MIN_BREAK_DURATION_MINUTES..MAX_BREAK_DURATION_MINUTES) {
            "breakDurationMinutes out of range: $breakDurationMinutes"
        }
    }

    companion object {
        const val DEFAULT_BREAK_USE_MINUTES = 45
        const val DEFAULT_BREAK_DURATION_MINUTES = 10
        const val MIN_BREAK_USE_MINUTES = 15
        const val MAX_BREAK_USE_MINUTES = 180
        const val MIN_BREAK_DURATION_MINUTES = 5
        const val MAX_BREAK_DURATION_MINUTES = 60

        /** Screen time before a break the parents can choose, across the whole allowed range. */
        val BREAK_USE_OPTIONS_MINUTES: List<Int> = listOf(15, 30, 45, 60, 90, 120, 180)

        /** Break lengths the parents can choose, across the whole allowed range. */
        val BREAK_DURATION_OPTIONS_MINUTES: List<Int> = listOf(5, 10, 15, 20, 30, 45, 60)
    }
}
