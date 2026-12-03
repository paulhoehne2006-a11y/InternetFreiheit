package com.example.internet_freiheit.domain.model

/** Parent-configured global protection options. */
data class ProtectionSettings(
    val blockAllInternet: Boolean = false,
    /** The first-run setup assistant was finished. */
    val setupCompleted: Boolean = false,
    /** Distracting apps pause for a while after long continuous screen time. */
    val breakReminderEnabled: Boolean = false,
)
