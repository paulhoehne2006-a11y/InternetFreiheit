package com.example.internet_freiheit.domain.repository

interface UsageRepository {
    fun hasUsageAccess(): Boolean

    /** Foreground time per package since local midnight. */
    suspend fun usageTodayMillis(): Map<String, Long>

    /** Package of the app currently in the foreground according to usage events. */
    suspend fun currentForegroundPackage(): String?
}
