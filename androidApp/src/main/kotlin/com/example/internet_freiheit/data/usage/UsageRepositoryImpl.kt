package com.example.internet_freiheit.data.usage

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import com.example.internet_freiheit.domain.repository.UsageRepository
import com.example.internet_freiheit.domain.time.ClockSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UsageRepositoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val clock: ClockSource,
) : UsageRepository {

    private val usageStatsManager = context.getSystemService(UsageStatsManager::class.java)
    private val appOps = context.getSystemService(AppOpsManager::class.java)
    private val mutex = Mutex()
    private var cachedTotals: Map<String, Long> = emptyMap()
    private var cachedAtElapsed: Long = Long.MIN_VALUE
    private var cachedDayStart: Long = Long.MIN_VALUE

    override fun hasUsageAccess(): Boolean {
        val mode = appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    override suspend fun usageTodayMillis(): Map<String, Long> {
        if (!hasUsageAccess()) return emptyMap()
        return mutex.withLock {
            val nowElapsed = clock.elapsedRealtime()
            val nowWall = clock.currentTimeMillis()
            val dayStart = startOfDay(nowWall)
            if (dayStart == cachedDayStart && nowElapsed - cachedAtElapsed < CACHE_TTL_MILLIS) return@withLock cachedTotals
            val totals = withContext(Dispatchers.IO) { foregroundTotals(dayStart, nowWall) }
            cachedTotals = totals
            cachedAtElapsed = nowElapsed
            cachedDayStart = dayStart
            totals
        }
    }

    override suspend fun usageBetweenMillis(startMillis: Long, endMillis: Long): Map<String, Long> {
        if (!hasUsageAccess()) return emptyMap()
        return withContext(Dispatchers.IO) { foregroundTotals(startMillis, endMillis) }
    }

    override suspend fun currentForegroundPackage(): String? {
        if (!hasUsageAccess()) return null
        return withContext(Dispatchers.IO) {
            val end = clock.currentTimeMillis()
            val events = usageStatsManager.queryEvents(end - FOREGROUND_LOOKBACK_MILLIS, end) ?: return@withContext null
            val event = UsageEvents.Event()
            var currentKey: String? = null
            var currentPackage: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                val key = "${event.packageName}/${event.className}"
                when (event.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> {
                        currentKey = key
                        currentPackage = event.packageName
                    }
                    UsageEvents.Event.ACTIVITY_PAUSED -> if (key == currentKey) {
                        currentKey = null
                        currentPackage = null
                    }
                }
            }
            currentPackage
        }
    }

    private fun foregroundTotals(start: Long, end: Long): Map<String, Long> {
        val events = usageStatsManager.queryEvents(start, end) ?: return emptyMap()
        val event = UsageEvents.Event()
        val resumedAt = HashMap<String, Long>()
        val seenKeys = HashSet<String>()
        val totals = HashMap<String, Long>()

        fun add(packageName: String, millis: Long) {
            if (millis > 0L) totals[packageName] = (totals[packageName] ?: 0L) + millis
        }

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            val key = "$pkg/${event.className}"
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> resumedAt[key] = event.timeStamp
                UsageEvents.Event.ACTIVITY_PAUSED -> {
                    val since = resumedAt.remove(key) ?: if (key !in seenKeys) start else null
                    if (since != null) add(pkg, event.timeStamp - since)
                }
                UsageEvents.Event.DEVICE_SHUTDOWN -> {
                    resumedAt.forEach { (openKey, since) -> add(openKey.substringBefore('/'), event.timeStamp - since) }
                    resumedAt.clear()
                }
            }
            seenKeys += key
        }
        resumedAt.forEach { (openKey, since) -> add(openKey.substringBefore('/'), end - since) }
        return totals
    }

    private fun startOfDay(wallMillis: Long): Long {
        val zone = ZoneId.systemDefault()
        return Instant.ofEpochMilli(wallMillis).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
    }

    private companion object {
        const val CACHE_TTL_MILLIS = 15_000L
        const val FOREGROUND_LOOKBACK_MILLIS = 30 * 60 * 1_000L
    }
}
