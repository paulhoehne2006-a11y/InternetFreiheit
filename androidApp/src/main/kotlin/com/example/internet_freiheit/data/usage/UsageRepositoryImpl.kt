package com.example.internet_freiheit.data.usage

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import com.example.internet_freiheit.di.IoDispatcher
import com.example.internet_freiheit.domain.repository.UsageRepository
import com.example.internet_freiheit.domain.time.ClockSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Pure value representation of an Android [UsageEvents.Event] for deterministic JVM testing. */
internal data class UsageEventRecord(
    val packageName: String,
    val className: String?,
    val eventType: Int,
    val timeStamp: Long,
)

/**
 * Foreground time per package in `[start, end]`. Sessions are built per activity from resume/pause
 * events; they end at pause/stop, device shutdown, screen off or keyguard shown. Intervals of one
 * package are merged so split-screen activities count once.
 */
internal fun computeForegroundTotals(
    events: List<UsageEventRecord>,
    start: Long,
    end: Long,
    initiallyOpenPackage: String? = null,
): Map<String, Long> = computeForegroundTotals(
    events = events,
    start = start,
    end = end,
    initiallyOpenKeys = initiallyOpenPackage?.takeIf { it.isNotEmpty() }?.let { setOf(it) }.orEmpty(),
)

internal fun computeForegroundTotals(
    events: List<UsageEventRecord>,
    start: Long,
    end: Long,
    initiallyOpenKeys: Set<String>,
): Map<String, Long> {
    if (end <= start) return emptyMap()
    val resumedAt = HashMap<String, Long>()
    initiallyOpenKeys.forEach { resumedAt[it] = start }
    val seenKeys = HashSet<String>()
    val intervals = HashMap<String, MutableList<LongArray>>()

    fun add(packageName: String, from: Long, to: Long) {
        val clippedFrom = maxOf(from, start)
        val clippedTo = minOf(to, end)
        if (clippedTo > clippedFrom) {
            intervals.getOrPut(packageName) { ArrayList() } += longArrayOf(clippedFrom, clippedTo)
        }
    }

    fun closeAll(at: Long) {
        resumedAt.forEach { (openKey, since) -> add(openKey.substringBefore('/'), since, at) }
        resumedAt.clear()
    }

    for (event in events) {
        when (event.eventType) {
            UsageEvents.Event.ACTIVITY_RESUMED -> {
                val pkg = event.packageName.takeIf { it.isNotEmpty() } ?: continue
                // If this package was seeded as a bare package name (no className), fold its prefix interval.
                resumedAt.remove(pkg)?.let { since -> add(pkg, since, event.timeStamp) }
                val key = "$pkg/${event.className}"
                resumedAt[key] = event.timeStamp
                seenKeys += key
            }
            UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                val pkg = event.packageName.takeIf { it.isNotEmpty() } ?: continue
                val key = "$pkg/${event.className}"
                // A pause without a resume in range: the app was already open at the start of the range.
                val since = resumedAt.remove(key)
                    ?: resumedAt.remove(pkg)
                    ?: if (key !in seenKeys) start else null
                if (since != null) add(pkg, since, event.timeStamp)
                seenKeys += key
            }
            UsageEvents.Event.DEVICE_SHUTDOWN,
            UsageEvents.Event.SCREEN_NON_INTERACTIVE,
            UsageEvents.Event.KEYGUARD_SHOWN,
            -> closeAll(event.timeStamp)
        }
    }
    closeAll(end)
    return intervals.mapValues { (_, list) -> mergedIntervalLength(list) }.filterValues { it > 0L }
}

/** Total length of [intervals] `(from, to)` with overlaps counted once. */
private fun mergedIntervalLength(intervals: MutableList<LongArray>): Long {
    intervals.sortBy { it[0] }
    var total = 0L
    var curFrom = intervals[0][0]
    var curTo = intervals[0][1]
    for (i in 1 until intervals.size) {
        val (from, to) = intervals[i]
        if (from <= curTo) {
            curTo = maxOf(curTo, to)
        } else {
            total += curTo - curFrom
            curFrom = from
            curTo = to
        }
    }
    return total + (curTo - curFrom)
}

@Singleton
class UsageRepositoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val clock: ClockSource,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : UsageRepository {

    private val usageStatsManager = context.getSystemService(UsageStatsManager::class.java)
    private val appOps = context.getSystemService(AppOpsManager::class.java)
    private val mutex = Mutex()
    private var cachedTotals: Map<String, Long> = emptyMap()
    private var cachedAtElapsed: Long = Long.MIN_VALUE
    private var cachedDayStart: Long = Long.MIN_VALUE
    @Volatile
    private var lookbackCache: LookbackResult? = null
    private val foregroundMutex = Mutex()
    private val foregroundTracker = ForegroundTracker()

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
            val totals = withContext(ioDispatcher) { foregroundTotals(dayStart, nowWall) }
            cachedTotals = totals
            cachedAtElapsed = nowElapsed
            cachedDayStart = dayStart
            totals
        }
    }

    override suspend fun usageBetweenMillis(startMillis: Long, endMillis: Long): Map<String, Long> {
        if (!hasUsageAccess()) return emptyMap()
        return withContext(ioDispatcher) { foregroundTotals(startMillis, endMillis) }
    }

    override suspend fun currentForegroundPackage(): String? {
        if (!hasUsageAccess()) return null
        return foregroundMutex.withLock {
            withContext(ioDispatcher) {
                val end = clock.currentTimeMillis()
                val events = usageStatsManager.queryEvents(foregroundTracker.windowStart(end), end)
                    ?: return@withContext foregroundTracker.currentPackage
                val event = UsageEvents.Event()
                while (events.hasNextEvent()) {
                    events.getNextEvent(event)
                    val pkg = event.packageName ?: continue
                    when (event.eventType) {
                        UsageEvents.Event.ACTIVITY_RESUMED -> foregroundTracker.onResumed(pkg, event.className)
                        UsageEvents.Event.ACTIVITY_PAUSED -> foregroundTracker.onPaused(pkg, event.className)
                    }
                }
                foregroundTracker.completed(end)
                foregroundTracker.currentPackage
            }
        }
    }

    /**
     * Foreground time per package in [start, end]. Sessions are built per activity from resume/pause
     * events; they end at the pause, at device shutdown and when the screen turns off or the
     * keyguard appears (some devices never report a pause then, which would count phantom time).
     * Intervals of one package are merged, so two activities visible at once (split screen) count once.
     */
    private fun foregroundTotals(start: Long, end: Long): Map<String, Long> {
        val events = usageStatsManager.queryEvents(start, end) ?: return emptyMap()
        val records = ArrayList<UsageEventRecord>()
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            records += UsageEventRecord(
                packageName = event.packageName.orEmpty(),
                className = event.className,
                eventType = event.eventType,
                timeStamp = event.timeStamp,
            )
        }
        return computeForegroundTotals(
            events = records,
            start = start,
            end = end,
            initiallyOpenKeys = openAtStart(start),
        )
    }

    /**
     * Activity keys that were in front at [start]: replays the events of a short lookback before it.
     * Without this, an app opened before midnight and still running would not count after it.
     * Cached per [start], as the result of a past instant never changes.
     */
    private fun openAtStart(start: Long): Set<String> {
        lookbackCache?.let { if (it.start == start) return it.open }
        val open = HashSet<String>()
        val events = usageStatsManager.queryEvents(start - START_LOOKBACK_MILLIS, start)
        if (events != null) {
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                when (event.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> event.packageName?.let { open += "$it/${event.className}" }
                    UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED ->
                        event.packageName?.let { open -= "$it/${event.className}" }
                    UsageEvents.Event.DEVICE_SHUTDOWN,
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                    UsageEvents.Event.KEYGUARD_SHOWN,
                    -> open.clear()
                }
            }
        }
        lookbackCache = LookbackResult(start, open)
        return open
    }

    private class LookbackResult(val start: Long, val open: Set<String>)

    private fun startOfDay(wallMillis: Long): Long {
        val zone = ZoneId.systemDefault()
        return Instant.ofEpochMilli(wallMillis).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
    }

    private companion object {
        const val CACHE_TTL_MILLIS = 2_000L

        /** How far before the start of a range to look for apps that were already open. */
        const val START_LOOKBACK_MILLIS = 6 * 60 * 60_000L
    }
}
