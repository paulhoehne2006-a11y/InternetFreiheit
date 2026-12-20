package com.example.internet_freiheit.domain

import com.example.internet_freiheit.data.session.ParentSessionRepositoryImpl
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.BreakPolicy
import com.example.internet_freiheit.domain.model.BreakState
import com.example.internet_freiheit.domain.model.ChoreTask
import com.example.internet_freiheit.domain.model.InstalledApp
import com.example.internet_freiheit.domain.model.MonotonicTimer
import com.example.internet_freiheit.domain.model.RemoteConfig
import com.example.internet_freiheit.domain.model.RemoteControlPolicy
import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.model.TamperLogEntry
import com.example.internet_freiheit.domain.model.TaskCompletion
import com.example.internet_freiheit.domain.model.TaskDoneRequest
import com.example.internet_freiheit.domain.model.TaskKind
import com.example.internet_freiheit.domain.model.TaskSchedule
import com.example.internet_freiheit.domain.model.TimeWindow
import com.example.internet_freiheit.domain.repository.InstalledAppRepository
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.domain.repository.TaskRepository
import com.example.internet_freiheit.domain.repository.UsageRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.usecase.GetWeeklyReportUseCase
import com.example.internet_freiheit.domain.usecase.WeeklyAppUsage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

class DomainInvariantsAndWeeklyReportTest {

    private val minute = 60_000L

    private class MutableClock(
        var elapsed: Long = 10_000L,
        var wall: Long = 1_800_000_000_000L,
        var boot: Int = 1,
    ) : ClockSource {
        override fun elapsedRealtime(): Long = elapsed
        override fun currentTimeMillis(): Long = wall
        override fun bootCount(): Int = boot
    }

    // --- TimeWindow invariants ---

    @Test
    fun timeWindowRejectsIdenticalStartAndEnd() {
        assertThrows(IllegalArgumentException::class.java) {
            TimeWindow(startMinuteOfDay = 480, endMinuteOfDay = 480)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TimeWindow.of(startHour = 9, startMinute = 30, endHour = 9, endMinute = 30)
        }
    }

    @Test
    fun timeWindowOfRejectsInvalidHoursAndMinutesAndAcceptsMidnightEnd() {
        assertThrows(IllegalArgumentException::class.java) { TimeWindow.of(8, 0, 25, 0) }
        assertThrows(IllegalArgumentException::class.java) { TimeWindow.of(25, 0, 23, 0) }
        assertThrows(IllegalArgumentException::class.java) { TimeWindow.of(12, 60, 14, 0) }
        assertThrows(IllegalArgumentException::class.java) { TimeWindow.of(10, 0, 12, 60) }
        assertThrows(IllegalArgumentException::class.java) { TimeWindow.of(8, 0, 24, 1) }

        val untilMidnight = TimeWindow.of(18, 0, 24, 0)
        assertEquals(18 * 60, untilMidnight.startMinuteOfDay)
        assertEquals(TimeWindow.MINUTES_PER_DAY, untilMidnight.endMinuteOfDay)
        assertFalse(untilMidnight.crossesMidnight)
        assertTrue(untilMidnight.contains(23 * 60 + 59))
        assertFalse(untilMidnight.contains(17 * 60 + 59))
    }

    // --- MonotonicTimer invariants & overflow safety ---

    @Test
    fun monotonicTimerRejectsInvalidInvariants() {
        assertThrows(IllegalArgumentException::class.java) {
            MonotonicTimer(
                durationMillis = 10_000L,
                consumedMillis = 10_001L,
                anchorElapsedRealtime = 0L,
                anchorBootCount = 1,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            MonotonicTimer(
                durationMillis = 10_000L,
                consumedMillis = 0L,
                anchorElapsedRealtime = -1L,
                anchorBootCount = 1,
            )
        }
    }

    @Test
    fun monotonicTimerCheckpointDoesNotOverflowNearLongMaxValue() {
        val timerNearMaxDuration = MonotonicTimer(
            durationMillis = Long.MAX_VALUE - 10L,
            consumedMillis = Long.MAX_VALUE - 1_000L,
            anchorElapsedRealtime = 100L,
            anchorBootCount = 1,
        )
        val checkpointed = timerNearMaxDuration.checkpoint(
            nowElapsedRealtime = Long.MAX_VALUE,
            bootCount = 1,
        )
        assertEquals(timerNearMaxDuration.durationMillis, checkpointed.consumedMillis)
        assertEquals(0L, checkpointed.remainingMillis(Long.MAX_VALUE, bootCount = 1))
        assertTrue(checkpointed.isExpired(Long.MAX_VALUE, bootCount = 1))

        val timerNearMaxElapsed = MonotonicTimer(
            durationMillis = 60_000L,
            consumedMillis = 0L,
            anchorElapsedRealtime = Long.MAX_VALUE - 500L,
            anchorBootCount = 2,
        )
        val advanced = timerNearMaxElapsed.checkpoint(
            nowElapsedRealtime = Long.MAX_VALUE,
            bootCount = 2,
        )
        assertEquals(500L, advanced.consumedMillis)
        assertEquals(59_500L, advanced.remainingMillis(Long.MAX_VALUE, bootCount = 2))
    }

    // --- Configurable BreakPolicy ---

    @Test
    fun breakPolicySupportsCustomUseAndBreakDurationsIncludingShouldResetSession() {
        // 30 min use / 5 min break
        val use30 = 30 * minute
        val break5 = 5 * minute
        assertEquals(BreakState(0L, 1 * minute), BreakPolicy.state(0L, 29 * minute, use30, break5))
        assertEquals(BreakState(5 * minute, null), BreakPolicy.state(0L, 30 * minute, use30, break5))
        assertEquals(BreakState(0L, 30 * minute), BreakPolicy.state(0L, 35 * minute, use30, break5))

        // 60 min use / 15 min break
        val use60 = 60 * minute
        val break15 = 15 * minute
        assertEquals(BreakState(0L, 1 * minute), BreakPolicy.state(0L, 59 * minute, use60, break15))
        assertEquals(BreakState(15 * minute, null), BreakPolicy.state(0L, 60 * minute, use60, break15))
        assertEquals(BreakState(0L, 60 * minute), BreakPolicy.state(0L, 75 * minute, use60, break15))

        // Screen off during use phase: 5 min resets, 4 min does not.
        assertFalse(
            BreakPolicy.shouldResetSession(
                sessionStartElapsed = 0L,
                screenOffElapsed = 20 * minute,
                nowElapsed = 24 * minute,
                useMillis = use60,
                breakMillis = break15,
            ),
        )
        assertTrue(
            BreakPolicy.shouldResetSession(
                sessionStartElapsed = 0L,
                screenOffElapsed = 20 * minute,
                nowElapsed = 25 * minute,
                useMillis = use60,
                breakMillis = break15,
            ),
        )

        // Screen off at start of 15-min break: 5 min off cannot cut short the 15-min break.
        assertFalse(
            BreakPolicy.shouldResetSession(
                sessionStartElapsed = 0L,
                screenOffElapsed = 60 * minute,
                nowElapsed = 65 * minute,
                useMillis = use60,
                breakMillis = break15,
            ),
        )
        assertFalse(
            BreakPolicy.shouldResetSession(
                sessionStartElapsed = 0L,
                screenOffElapsed = 60 * minute,
                nowElapsed = 74 * minute,
                useMillis = use60,
                breakMillis = break15,
            ),
        )
        assertTrue(
            BreakPolicy.shouldResetSession(
                sessionStartElapsed = 0L,
                screenOffElapsed = 60 * minute,
                nowElapsed = 75 * minute,
                useMillis = use60,
                breakMillis = break15,
            ),
        )
    }

    // --- RemoteControlPolicy.normalizeServerUrl & RemoteConfig.publishUrl ---

    @Test
    fun remoteControlPolicyNormalizesValidHttpsServerUrlsAndRejectsUnsafeOnes() {
        assertEquals("https://ntfy.example.org", RemoteControlPolicy.normalizeServerUrl("https://ntfy.example.org/"))
        assertEquals(
            "https://ntfy.example.org:8443/custom",
            RemoteControlPolicy.normalizeServerUrl("  HTTPS://NTFY.Example.ORG:8443/custom///  "),
        )

        assertNull(RemoteControlPolicy.normalizeServerUrl("http://ntfy.example.org"))
        assertNull(RemoteControlPolicy.normalizeServerUrl("https://user:pass@ntfy.example.org"))
        assertNull(RemoteControlPolicy.normalizeServerUrl("https://ntfy.example.org?token=1"))
        assertNull(RemoteControlPolicy.normalizeServerUrl("https://ntfy.example.org#section"))
        assertNull(RemoteControlPolicy.normalizeServerUrl(""))
        assertNull(RemoteControlPolicy.normalizeServerUrl("   "))

        val customConfig = RemoteConfig(
            topic = "family-123",
            secret = "top-secret",
            serverUrl = "https://ntfy.example.org/",
        )
        assertEquals("https://ntfy.example.org/family-123", customConfig.publishUrl)

        val defaultConfig = RemoteConfig(topic = "family-123", secret = "top-secret")
        assertEquals("https://ntfy.sh/family-123", defaultConfig.publishUrl)
    }

    // --- ParentSessionRepositoryImpl monotonic allowance non-shortening ---

    @Test
    fun parentSessionDoesNotShortenRunningDeviceOrAppAllowance() {
        val clock = MutableClock(elapsed = 100_000L)
        val session = ParentSessionRepositoryImpl(clock)

        // Device allowance: 60 min followed by 15 min keeps 60 min.
        session.grantDeviceAllowance(60 * minute)
        assertEquals(60 * minute, session.deviceAllowanceRemainingMillis())

        clock.elapsed += 5 * minute
        session.grantDeviceAllowance(15 * minute)
        assertEquals(55 * minute, session.deviceAllowanceRemainingMillis())

        // Extending beyond current end works.
        session.grantDeviceAllowance(90 * minute)
        assertEquals(90 * minute, session.deviceAllowanceRemainingMillis())

        // App allowance: 60 min followed by 15 min keeps 60 min.
        val pkg = "com.example.game"
        session.grantAppAllowance(pkg, 60 * minute)
        assertEquals(60 * minute, session.appAllowanceRemainingMillis(pkg))

        clock.elapsed += 10 * minute
        session.grantAppAllowance(pkg, 15 * minute)
        assertEquals(50 * minute, session.appAllowanceRemainingMillis(pkg))

        session.grantAppAllowance(pkg, 70 * minute)
        assertEquals(70 * minute, session.appAllowanceRemainingMillis(pkg))
    }

    // --- WeeklyReportUseCase ---

    @Test
    fun weeklyReportCountsDueTasksRespectingCreatedAtAndRetainsUninstalledAppUsage() = runTest {
        val zone = ZoneId.systemDefault()
        // 2026-12-04 (Friday); 7-day window is 2026-11-28 (Sat) .. 2026-12-04 (Fri).
        val today = LocalDate.of(2026, 12, 4)
        val nowWall = today.atTime(15, 0).atZone(zone).toInstant().toEpochMilli()
        val clock = MutableClock(wall = nowWall)

        val beforeWindowMillis = today.minusDays(14).atStartOfDay(zone).toInstant().toEpochMilli()
        val twoDaysAgoMillis = today.minusDays(2).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val yesterdayMillis = today.minusDays(1).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()

        val allDays = DayOfWeek.entries.toSet()
        val allTasks = listOf(
            // Due on all 7 days in window.
            ChoreTask(
                id = 1L,
                title = "Zimmer aufräumen",
                kind = TaskKind.REQUIRED,
                bonusMinutes = 0,
                schedule = TaskSchedule.Weekly(allDays),
                createdAtMillis = beforeWindowMillis,
            ),
            // Created 2 days ago -> only due on today-2, today-1, today (3 occurrences).
            ChoreTask(
                id = 2L,
                title = "Lesen",
                kind = TaskKind.BONUS,
                bonusMinutes = 15,
                schedule = TaskSchedule.Weekly(allDays),
                createdAtMillis = twoDaysAgoMillis,
            ),
            // Mondays only -> 1 occurrence in [Nov 28 .. Dec 4] (Nov 30).
            ChoreTask(
                id = 3L,
                title = "Sporttasche packen",
                kind = TaskKind.REQUIRED,
                bonusMinutes = 0,
                schedule = TaskSchedule.Weekly(setOf(DayOfWeek.MONDAY)),
                createdAtMillis = beforeWindowMillis,
            ),
            // One-off yesterday -> 1 occurrence.
            ChoreTask(
                id = 4L,
                title = "Mathe üben",
                kind = TaskKind.REQUIRED,
                bonusMinutes = 0,
                schedule = TaskSchedule.Once(today.minusDays(1)),
                createdAtMillis = yesterdayMillis,
            ),
            // One-off outside window -> 0 occurrences.
            ChoreTask(
                id = 5L,
                title = "Alte Aufgabe",
                kind = TaskKind.REQUIRED,
                bonusMinutes = 0,
                schedule = TaskSchedule.Once(today.minusDays(10)),
                createdAtMillis = beforeWindowMillis,
            ),
        )

        val launchableApps = listOf(
            InstalledApp(
                packageName = "com.example.game",
                label = "Space Game",
                isSystemApp = false,
                inferredCategory = AppCategory.GAME,
                isEssential = false,
                isDefaultWhitelisted = false,
            ),
            InstalledApp(
                packageName = "com.android.phone",
                label = "Telefon",
                isSystemApp = true,
                inferredCategory = AppCategory.COMMUNICATION,
                isEssential = true,
                isDefaultWhitelisted = true,
            ),
        )

        // Installed, but without a launcher entry: the home screen and this app itself.
        val installedNotLaunchable = listOf(
            InstalledApp(
                packageName = "com.google.android.apps.nexuslauncher",
                label = "Pixel Launcher",
                isSystemApp = true,
                inferredCategory = AppCategory.SYSTEM,
                isEssential = true,
                isDefaultWhitelisted = true,
            ),
            InstalledApp(
                packageName = "de.internetfreiheit.app",
                label = "InternetFreiheit",
                isSystemApp = false,
                inferredCategory = AppCategory.OTHER,
                isEssential = false,
                isDefaultWhitelisted = false,
            ),
        )

        val usageRepo = object : UsageRepository {
            override fun hasUsageAccess(): Boolean = true
            override suspend fun usageTodayMillis(): Map<String, Long> = emptyMap()
            override suspend fun usageBetweenMillis(startMillis: Long, endMillis: Long): Map<String, Long> = mapOf(
                "com.example.game" to 30 * minute,
                // Uninstalled app (absent from launchableApps) must stay in totalMillis and topApps.
                "com.example.uninstalled" to 45 * minute,
                // Essential app must be excluded.
                "com.android.phone" to 20 * minute,
                // Home screen and this app are no screen time the child chose: excluded like in the dashboard.
                "com.google.android.apps.nexuslauncher" to 300 * minute,
                "de.internetfreiheit.app" to 25 * minute,
            )
            override suspend fun currentForegroundPackage(): String? = null
        }

        val installedAppRepo = object : InstalledAppRepository {
            override suspend fun getLaunchableApps(forceRefresh: Boolean): List<InstalledApp> = launchableApps
            override suspend fun getApp(packageName: String): InstalledApp? =
                (launchableApps + installedNotLaunchable).firstOrNull { it.packageName == packageName }
        }

        val taskRepo = object : TaskRepository {
            override fun observeTasks(): Flow<List<ChoreTask>> = flowOf(allTasks)
            override suspend fun getTasks(): List<ChoreTask> = allTasks
            override fun observeCompletions(): Flow<List<TaskCompletion>> = flowOf(emptyList())
            override suspend fun getCompletions(date: LocalDate): List<TaskCompletion> = emptyList()
            override suspend fun save(task: ChoreTask) = Unit
            override suspend fun delete(taskId: Long) = Unit
            override suspend fun confirm(completion: TaskCompletion) = Unit
            override suspend fun undoConfirmation(taskId: Long, date: LocalDate) = Unit
            override suspend fun getCompletionsSince(from: LocalDate): List<TaskCompletion> = listOf(
                TaskCompletion(1L, today.minusDays(1), yesterdayMillis),
                TaskCompletion(1L, today, nowWall),
            )
            override fun observeDoneRequests(): Flow<List<TaskDoneRequest>> = flowOf(emptyList())
            override suspend fun requestDone(request: TaskDoneRequest) = Unit
            override suspend fun withdrawDoneRequest(taskId: Long, date: LocalDate) = Unit
            override suspend fun deleteHistoryBefore(cutoff: LocalDate, today: LocalDate) = Unit
        }

        val tamperRepo = object : TamperLogRepository {
            override fun observeRecent(limit: Int): Flow<List<TamperLogEntry>> = flowOf(emptyList())
            override suspend fun log(type: TamperEventType, details: String?) = Unit
            override suspend fun entriesSince(fromMillis: Long): List<TamperLogEntry> = listOf(
                TamperLogEntry(1L, TamperEventType.WRONG_PIN, nowWall - minute, 1_000L, 1, null),
                TamperLogEntry(2L, TamperEventType.DEVICE_REBOOT, nowWall - minute, 2_000L, 1, null),
                TamperLogEntry(3L, TamperEventType.SPECIAL_ALLOWANCE_GRANTED, nowWall - minute, 3_000L, 1, "15 min"),
            )
            override suspend fun clear() = Unit
        }

        val useCase = GetWeeklyReportUseCase(
            usage = usageRepo,
            installedApps = installedAppRepo,
            tasks = taskRepo,
            tamperLog = tamperRepo,
            clock = clock,
        )

        val report = useCase()

        assertTrue(report.hasUsageAccess)
        assertEquals(75 * minute, report.totalMillis)
        assertEquals(
            listOf(
                WeeklyAppUsage("com.example.uninstalled", "com.example.uninstalled", 45 * minute),
                WeeklyAppUsage("com.example.game", "Space Game", 30 * minute),
            ),
            report.topApps,
        )
        // 7 (task 1) + 3 (task 2 created 2 days ago) + 1 (task 3 Monday) + 1 (task 4 yesterday) = 12
        assertEquals(12, report.dueTasks)
        assertEquals(2, report.confirmedTasks)
        assertEquals(1, report.tamperAttempts)
        assertEquals(1, report.specialAllowances)
    }
}
