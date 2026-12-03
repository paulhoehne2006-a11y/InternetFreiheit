package com.example.internet_freiheit.domain.model

/** Parent-configured global protection options. */
data class ProtectionSettings(
    val blockAllInternet: Boolean = false,
    /** The first-run setup assistant was finished. */
    val setupCompleted: Boolean = false,
)
