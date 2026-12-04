package com.example.internet_freiheit.domain.usecase

import com.example.internet_freiheit.domain.engine.AccessContext
import com.example.internet_freiheit.domain.engine.AccessPolicyEngine
import com.example.internet_freiheit.domain.engine.DefaultRules
import com.example.internet_freiheit.domain.engine.InternetPolicyEngine
import com.example.internet_freiheit.domain.model.AccessDecision
import com.example.internet_freiheit.domain.model.AppRule
import com.example.internet_freiheit.domain.model.InstalledApp
import com.example.internet_freiheit.domain.model.InternetPolicy
import com.example.internet_freiheit.domain.repository.AppRuleRepository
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
import java.time.Duration
import java.time.ZoneId
import javax.inject.Inject

data class AppAccessResult(
    val packageName: String,
    val app: InstalledApp?,
    val decision: AccessDecision,
    /** Earliest time until [decision] can change by itself, see [AccessPolicyEngine.nextChangeInMillis]. */
    val recheckInMillis: Long,
)

class EvaluateAppAccessUseCase @Inject constructor(
    private val installedApps: InstalledAppRepository,
    private val rules: AppRuleRepository,
    private val quickModes: QuickModeRepository,
    private val usage: UsageRepository,
    private val session: ParentSessionRepository,
    private val getTaskEffect: GetTaskEffectUseCase,
    private val breaks: BreakRepository,
    private val clock: ClockSource,
    private val clockIntegrity: ClockIntegrityRepository,
    private val settings: ProtectionSettingsRepository,
    private val getEffectiveRules: GetEffectiveRulesUseCase,
) {
    suspend operator fun invoke(packageName: String): AppAccessResult {
        val (app, context) = buildContext(packageName)
        return AppAccessResult(
            packageName = packageName,
            app = app,
            decision = AccessPolicyEngine.evaluate(context),
            recheckInMillis = AccessPolicyEngine.nextChangeInMillis(context),
        )
    }

    /**
     * The decision [aheadMillis] from now, assuming the app stays in use the whole time. Used to
     * warn the child shortly before an app gets locked.
     */
    suspend fun preview(packageName: String, aheadMillis: Long): AccessDecision {
        val (_, now) = buildContext(packageName)
        val time = now.time
        // Calendar maths on a zoned time keeps DST changes right.
        val nowZoned = time.dateTime.atZone(ZoneId.systemDefault())
        val laterZoned = nowZoned.plus(Duration.ofMillis(aheadMillis))
        val laterDateTime = laterZoned.toLocalDateTime()
        val crossesMidnight = laterDateTime.toLocalDate() != nowZoned.toLocalDate()
        val afterMidnightMillis = if (crossesMidnight) {
            // A new day starts counting from zero: only the time after midnight counts.
            Duration.between(laterZoned.toLocalDate().atStartOfDay(laterZoned.zone), laterZoned)
                .toMillis()
                .coerceIn(0L, aheadMillis)
        } else {
            0L
        }
        val usedLater = if (crossesMidnight) afterMidnightMillis else now.usedTodayMillis + aheadMillis
        val categoryUsedLater = if (now.categoryDailyLimitMinutes != null) {
            if (crossesMidnight) afterMidnightMillis else now.categoryUsedTodayMillis + aheadMillis
        } else {
            0L
        }
        val later = now.copy(
            time = time.copy(elapsedRealtime = time.elapsedRealtime + aheadMillis, dateTime = laterDateTime),
            usedTodayMillis = usedLater,
            categoryUsedTodayMillis = categoryUsedLater,
            allowanceRemainingMillis = (now.allowanceRemainingMillis - aheadMillis).coerceAtLeast(0L),
            deviceAllowanceRemainingMillis = (now.deviceAllowanceRemainingMillis - aheadMillis).coerceAtLeast(0L),
            breakState = breaks.stateIn(aheadMillis),
            // Required tasks and bonus minutes depend on the target day and minute (windows, new day).
            tasks = getTaskEffect.at(laterDateTime),
        )
        return AccessPolicyEngine.evaluate(later)
    }

    private suspend fun buildContext(packageName: String): Pair<InstalledApp?, AccessContext> {
        val app = installedApps.getApp(packageName)
        val rule = rules.getRule(packageName) ?: DefaultRules.forApp(packageName, app, clock.currentTimeMillis())
        val currentSettings = settings.settings.first()
        val categoryLimit = currentSettings.categoryDailyLimitsMinutes[rule.category]
        val usageMap = if (rule.hasDailyLimit || categoryLimit != null) usage.usageTodayMillis() else emptyMap()
        val usedToday = if (rule.hasDailyLimit) usageMap[packageName] ?: 0L else 0L
        val categoryUsedToday = if (categoryLimit != null) {
            val essentialPackages = installedApps.getLaunchableApps()
                .filter { it.isEssential }
                .mapTo(mutableSetOf()) { it.packageName }
            val effectiveRules = getEffectiveRules()
            usageMap.entries.sumOf { (pkg, millis) ->
                val effectiveCategory = effectiveRules[pkg]?.category
                    ?: if (pkg == packageName && app?.isEssential != true) rule.category else null
                if (pkg !in essentialPackages && effectiveCategory == rule.category) millis else 0L
            }
        } else {
            0L
        }
        return app to AccessContext(
            rule = rule,
            isEssential = app?.isEssential == true,
            allowanceRemainingMillis = session.appAllowanceRemainingMillis(packageName),
            usedTodayMillis = usedToday,
            quickModes = quickModes.observeStates().first(),
            time = clock.evaluationTime(),
            tasks = getTaskEffect(),
            deviceAllowanceRemainingMillis = session.deviceAllowanceRemainingMillis(),
            breakState = breaks.currentState(),
            clockChanged = clockIntegrity.clockChanged.value,
            holidayMode = currentSettings.holidayMode,
            categoryDailyLimitMinutes = categoryLimit,
            categoryUsedTodayMillis = categoryUsedToday,
        )
    }
}

/** Stored rules merged with default rules for all launchable apps, keyed by package. */
class GetEffectiveRulesUseCase @Inject constructor(
    private val installedApps: InstalledAppRepository,
    private val rules: AppRuleRepository,
    private val clock: ClockSource,
) {
    suspend operator fun invoke(): Map<String, AppRule> {
        val now = clock.currentTimeMillis()
        val stored = rules.observeRules().first().associateBy { it.packageName }
        val defaults = installedApps.getLaunchableApps()
            .filterNot { it.packageName in stored }
            .associate { it.packageName to DefaultRules.forApp(it.packageName, it, now) }
        return defaults + stored
    }
}

class ComputeInternetPolicyUseCase @Inject constructor(
    private val getEffectiveRules: GetEffectiveRulesUseCase,
    private val settings: ProtectionSettingsRepository,
    private val installedApps: InstalledAppRepository,
) {
    /** Internet locks are explicit locks of the parent, so a special allowance does not lift them. */
    suspend operator fun invoke(): InternetPolicy {
        val essentialPackages = installedApps.getLaunchableApps()
            .filter { it.isEssential }
            .mapTo(mutableSetOf()) { it.packageName }
        return InternetPolicyEngine.compute(
            blockAllInternet = settings.settings.first().blockAllInternet,
            rules = getEffectiveRules().values,
            essentialPackages = essentialPackages,
        )
    }
}
