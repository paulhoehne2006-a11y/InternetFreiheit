package com.example.internet_freiheit.domain.usecase

import com.example.internet_freiheit.domain.engine.AccessContext
import com.example.internet_freiheit.domain.engine.AccessPolicyEngine
import com.example.internet_freiheit.domain.engine.ActiveQuickMode
import com.example.internet_freiheit.domain.engine.QuickModeEvaluator
import com.example.internet_freiheit.domain.model.AccessDecision
import com.example.internet_freiheit.domain.model.AccessMode
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.AppRule
import com.example.internet_freiheit.domain.model.BreakState
import com.example.internet_freiheit.domain.model.EvaluationTime
import com.example.internet_freiheit.domain.model.InstalledApp
import com.example.internet_freiheit.domain.model.QuickModeState
import com.example.internet_freiheit.domain.model.TaskEffect
import com.example.internet_freiheit.domain.model.TimeWindow
import com.example.internet_freiheit.domain.repository.BreakRepository
import com.example.internet_freiheit.domain.repository.ClockIntegrityRepository
import com.example.internet_freiheit.domain.repository.InstalledAppRepository
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.domain.repository.ProtectionSettingsRepository
import com.example.internet_freiheit.domain.repository.QuickModeRepository
import com.example.internet_freiheit.domain.repository.UsageRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.time.evaluationTime
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** How one app can be used today, as shown to the child. */
data class AppTodayStatus(
    val packageName: String,
    val label: String,
    val decision: AccessDecision,
    /** Usage time left today if the app has a daily limit. */
    val remainingTodayMillis: Long?,
    /** Today's allowed window if the app is restricted to one. */
    val todayWindow: TimeWindow?,
)

/** What the child may do right now. */
data class ChildOverview(
    val activeModes: List<ActiveQuickMode>,
    /** Usable now, but with a daily limit or time window; least time left first. */
    val restrictedApps: List<AppTodayStatus>,
    /** Not usable right now, by label. */
    val blockedApps: List<AppTodayStatus>,
    val holidayMode: Boolean = false,
)

/** Pure computation of [ChildOverview], separated from the data sources for testing. */
object ChildOverviewCalculator {

    fun calculate(
        apps: List<InstalledApp>,
        rules: Map<String, AppRule>,
        usageToday: Map<String, Long>,
        allowanceRemaining: (String) -> Long,
        quickModes: List<QuickModeState>,
        time: EvaluationTime,
        tasks: TaskEffect = TaskEffect.NONE,
        deviceAllowanceRemaining: Long = 0L,
        breakState: BreakState = BreakState.NONE,
        clockChanged: Boolean = false,
        holidayMode: Boolean = false,
        categoryDailyLimitsMinutes: Map<AppCategory, Int> = emptyMap(),
    ): ChildOverview {
        val isWeekendToday = holidayMode || time.isWeekend
        val categoryUsage: Map<AppCategory, Long> = if (categoryDailyLimitsMinutes.isEmpty()) {
            emptyMap()
        } else {
            buildMap {
                apps.filterNot { it.isEssential }.forEach { app ->
                    val category = rules[app.packageName]?.category ?: return@forEach
                    val used = usageToday[app.packageName] ?: 0L
                    if (used > 0L) {
                        put(category, (get(category) ?: 0L) + used)
                    }
                }
            }
        }
        val statuses = apps
            .filterNot { it.isEssential }
            .mapNotNull { app ->
                val rule = rules[app.packageName] ?: return@mapNotNull null
                if (rule.alwaysAllowed) return@mapNotNull null
                val used = usageToday[app.packageName] ?: 0L
                val categoryLimit = categoryDailyLimitsMinutes[rule.category]
                val categoryUsed = if (categoryLimit != null) categoryUsage[rule.category] ?: 0L else 0L
                val context = AccessContext(
                    rule = rule,
                    isEssential = false,
                    allowanceRemainingMillis = allowanceRemaining(app.packageName),
                    usedTodayMillis = used,
                    quickModes = quickModes,
                    time = time,
                    tasks = tasks,
                    deviceAllowanceRemainingMillis = deviceAllowanceRemaining,
                    breakState = breakState,
                    clockChanged = clockChanged,
                    holidayMode = holidayMode,
                    categoryDailyLimitMinutes = categoryLimit,
                    categoryUsedTodayMillis = categoryUsed,
                )
                val appLimit = AccessPolicyEngine.effectiveDailyLimitMinutes(rule.dailyLimitFor(isWeekendToday), tasks)
                val appRemaining = appLimit?.let { (it * MILLIS_PER_MINUTE - used).coerceAtLeast(0L) }
                val effectiveCatLimit = AccessPolicyEngine.effectiveDailyLimitMinutes(categoryLimit, tasks)
                val catRemaining = effectiveCatLimit?.let { (it * MILLIS_PER_MINUTE - categoryUsed).coerceAtLeast(0L) }
                val remaining = listOfNotNull(appRemaining, catRemaining).minOrNull()
                AppTodayStatus(
                    packageName = app.packageName,
                    label = app.label,
                    decision = AccessPolicyEngine.evaluate(context),
                    remainingTodayMillis = remaining,
                    todayWindow = if (rule.accessMode == AccessMode.TIME_WINDOW) {
                        if (isWeekendToday) rule.weekendWindow else rule.weekdayWindow
                    } else {
                        null
                    },
                )
            }
        val (blocked, allowed) = statuses.partition { it.decision is AccessDecision.Blocked }
        return ChildOverview(
            activeModes = QuickModeEvaluator.activeModes(quickModes, time).values.sortedBy { it.mode.ordinal },
            restrictedApps = allowed
                .filter { it.remainingTodayMillis != null || it.todayWindow != null }
                .sortedWith(compareBy({ it.remainingTodayMillis ?: Long.MAX_VALUE }, { it.label.lowercase() })),
            blockedApps = blocked.sortedBy { it.label.lowercase() },
            holidayMode = holidayMode,
        )
    }

    private const val MILLIS_PER_MINUTE = 60_000L
}

class GetChildOverviewUseCase @Inject constructor(
    private val installedApps: InstalledAppRepository,
    private val getEffectiveRules: GetEffectiveRulesUseCase,
    private val quickModes: QuickModeRepository,
    private val usage: UsageRepository,
    private val session: ParentSessionRepository,
    private val getTaskEffect: GetTaskEffectUseCase,
    private val breaks: BreakRepository,
    private val clock: ClockSource,
    private val clockIntegrity: ClockIntegrityRepository,
    private val settings: ProtectionSettingsRepository,
) {
    suspend operator fun invoke(): ChildOverview {
        val currentSettings = settings.settings.first()
        return ChildOverviewCalculator.calculate(
            apps = installedApps.getLaunchableApps(),
            rules = getEffectiveRules(),
            usageToday = usage.usageTodayMillis(),
            allowanceRemaining = session::appAllowanceRemainingMillis,
            quickModes = quickModes.observeStates().first(),
            time = clock.evaluationTime(),
            tasks = getTaskEffect(),
            deviceAllowanceRemaining = session.deviceAllowanceRemainingMillis(),
            breakState = breaks.currentState(),
            clockChanged = clockIntegrity.clockChanged.value,
            holidayMode = currentSettings.holidayMode,
            categoryDailyLimitsMinutes = currentSettings.categoryDailyLimitsMinutes,
        )
    }
}
