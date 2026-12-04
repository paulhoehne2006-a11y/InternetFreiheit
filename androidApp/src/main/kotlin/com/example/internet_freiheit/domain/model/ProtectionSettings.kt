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
)
