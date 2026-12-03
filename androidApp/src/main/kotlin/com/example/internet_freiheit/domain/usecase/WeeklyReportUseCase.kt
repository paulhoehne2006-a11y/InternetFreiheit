package com.example.internet_freiheit.domain.usecase

import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.repository.InstalledAppRepository
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.domain.repository.TaskRepository
import com.example.internet_freiheit.domain.repository.UsageRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.time.today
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
)

class GetWeeklyReportUseCase @Inject constructor(
    private val usage: UsageRepository,
    private val installedApps: InstalledAppRepository,
    private val tasks: TaskRepository,
    private val tamperLog: TamperLogRepository,
    private val clock: ClockSource,
) {
    suspend operator fun invoke(): WeeklyReport {
        val firstDay = clock.today().minusDays(DAYS - 1)
        val start = firstDay.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val launchable = installedApps.getLaunchableApps().associateBy { it.packageName }
        val totals = usage.usageBetweenMillis(start, clock.currentTimeMillis())
            .filterKeys { launchable[it]?.isEssential == false }
        val entries = tamperLog.entriesSince(start)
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
        )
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
