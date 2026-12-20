package com.example.internet_freiheit.domain.usecase

import com.example.internet_freiheit.domain.model.ChoreTask
import com.example.internet_freiheit.domain.model.InstalledApp
import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.repository.InstalledAppRepository
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.domain.repository.TaskRepository
import com.example.internet_freiheit.domain.repository.UsageRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.time.today
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class WeeklyAppUsage(
    val packageName: String,
    val label: String,
    val usedMillis: Long,
)

/** The last seven days including today. */
data class WeeklyReport(
    val hasUsageAccess: Boolean,
    val totalMillis: Long,
    val topApps: List<WeeklyAppUsage>,
    val confirmedTasks: Int,
    /** Wrong PINs, blocked settings, disabled protection and similar attempts. */
    val tamperAttempts: Int,
    val specialAllowances: Int,
    /** Total number of task occurrences due across the 7-day window. */
    val dueTasks: Int = 0,
)

class GetWeeklyReportUseCase @Inject constructor(
    private val usage: UsageRepository,
    private val installedApps: InstalledAppRepository,
    private val tasks: TaskRepository,
    private val tamperLog: TamperLogRepository,
    private val clock: ClockSource,
) {
    suspend operator fun invoke(): WeeklyReport {
        val zone = ZoneId.systemDefault()
        val today = clock.today()
        val firstDay = today.minusDays(DAYS - 1)
        val start = firstDay.atStartOfDay(zone).toInstant().toEpochMilli()
        val launchable = installedApps.getLaunchableApps().associateBy { it.packageName }
        val totals = usage.usageBetweenMillis(start, clock.currentTimeMillis())
            .filterKeys { pkg -> countsAsScreenTime(pkg, launchable) }
        val entries = tamperLog.entriesSince(start)
        val dueTasks = countDueTasks(tasks.getTasks(), firstDay, today, zone)
        return WeeklyReport(
            hasUsageAccess = usage.hasUsageAccess(),
            totalMillis = totals.values.sum(),
            topApps = totals.entries
                .sortedByDescending { it.value }
                .take(TOP_APPS)
                .map { (pkg, millis) -> WeeklyAppUsage(pkg, launchable[pkg]?.label ?: pkg, millis) },
            confirmedTasks = tasks.getCompletionsSince(firstDay).size,
            tamperAttempts = entries.count { it.type !in NOT_TAMPERING },
            specialAllowances = entries.count { it.type == TamperEventType.SPECIAL_ALLOWANCE_GRANTED },
            dueTasks = dueTasks,
        )
    }

    /**
     * Same apps as the dashboard (launchable, not essential), plus apps uninstalled during the week so
     * their time is not lost. Installed packages without a launcher entry (home screen, system UI,
     * this app) are no screen time the child chose and stay out.
     */
    private suspend fun countsAsScreenTime(packageName: String, launchable: Map<String, InstalledApp>): Boolean {
        val app = launchable[packageName] ?: return installedApps.getApp(packageName) == null
        return !app.isEssential
    }

    private fun countDueTasks(
        allTasks: List<ChoreTask>,
        firstDay: LocalDate,
        today: LocalDate,
        zone: ZoneId,
    ): Int {
        val createdByTask = allTasks.map { task ->
            task to Instant.ofEpochMilli(task.createdAtMillis).atZone(zone).toLocalDate()
        }
        var due = 0
        var day = firstDay
        while (!day.isAfter(today)) {
            due += createdByTask.count { (task, createdOn) ->
                task.isDueOn(day) && !createdOn.isAfter(day)
            }
            day = day.plusDays(1)
        }
        return due
    }

    private companion object {
        const val DAYS = 7L
        const val TOP_APPS = 5

        /** Logged for the record, but no attempt to get around the rules. */
        val NOT_TAMPERING = setOf(
            TamperEventType.DEVICE_REBOOT,
            TamperEventType.SPECIAL_ALLOWANCE_GRANTED,
            TamperEventType.RECOVERY_CODE_USED,
            TamperEventType.REMOTE_COMMAND,
        )
    }
}
