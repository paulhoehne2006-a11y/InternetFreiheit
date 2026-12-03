package com.example.internet_freiheit.domain.repository

interface UsageRepository {
    fun hasUsageAccess(): Boolean

    /** Foreground time per package since local midnight. */
    suspend fun usageTodayMillis(): Map<String, Long>

    /** Foreground time per package between two wall-clock times. */
    suspend fun usageBetweenMillis(startMillis: Long, endMillis: Long): Map<String, Long>

    /** Package of the app currently in the foreground according to usage events. */
    suspend fun currentForegroundPackage(): String?
}
