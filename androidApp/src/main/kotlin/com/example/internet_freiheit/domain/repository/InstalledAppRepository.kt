package com.example.internet_freiheit.domain.repository

import com.example.internet_freiheit.domain.model.InstalledApp

interface InstalledAppRepository {
    /** Apps with a launcher entry, sorted by label. */
    suspend fun getLaunchableApps(forceRefresh: Boolean = false): List<InstalledApp>

    /** Any installed package (also without launcher entry), or null if not installed. */
    suspend fun getApp(packageName: String): InstalledApp?
}
