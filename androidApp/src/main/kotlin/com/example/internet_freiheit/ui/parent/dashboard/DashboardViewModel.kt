package com.example.internet_freiheit.ui.parent.dashboard

import com.example.internet_freiheit.domain.usecase.EndScheduledModeTodayUseCase
import com.example.internet_freiheit.domain.usecase.ExtendQuickModeUseCase
import com.example.internet_freiheit.ui.common.UiMessageQueue
import com.example.internet_freiheit.R
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.internet_freiheit.domain.engine.QuickModeEvaluator
import com.example.internet_freiheit.domain.model.EvaluationTime
import com.example.internet_freiheit.domain.model.ProtectionStatus
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.QuickModeState
import com.example.internet_freiheit.domain.model.TimeWindow
import com.example.internet_freiheit.domain.repository.AppRuleRepository
import com.example.internet_freiheit.domain.repository.ClockIntegrityRepository
import com.example.internet_freiheit.domain.repository.EnforcementController
import com.example.internet_freiheit.domain.repository.InstalledAppRepository
import com.example.internet_freiheit.domain.repository.ProtectionSettingsRepository
import com.example.internet_freiheit.domain.repository.ProtectionStatusRepository
import com.example.internet_freiheit.domain.repository.QuickModeRepository
import com.example.internet_freiheit.domain.repository.UsageRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.time.evaluationTime
import com.example.internet_freiheit.domain.usecase.ActivateQuickModeUseCase
import com.example.internet_freiheit.domain.usecase.DeactivateQuickModeUseCase
import com.example.internet_freiheit.domain.usecase.EndSpecialAllowanceUseCase
import com.example.internet_freiheit.domain.usecase.ObserveSpecialAllowanceEndUseCase
import com.example.internet_freiheit.domain.usecase.GetWeeklyReportUseCase
import com.example.internet_freiheit.domain.usecase.ObserveTodayTasksUseCase
import com.example.internet_freiheit.domain.usecase.WeeklyReport
import com.example.internet_freiheit.domain.usecase.UpdateQuickModeScheduleUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import com.example.internet_freiheit.ui.common.WhileUiSubscribed
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class QuickModeUi(
    val mode: QuickMode,
    val isActive: Boolean,
    val isManuallyActive: Boolean,
    /** Active because of its schedule; can be ended for tonight without changing the schedule. */
    val isScheduledActive: Boolean = false,
    val remainingMillis: Long?,
    val scheduledEndMinuteOfDay: Int?,
    val schedule: TimeWindow?,
    val isScheduleEnabled: Boolean,
)

data class UsageItemUi(
    val packageName: String,
    val label: String,
    val usedMillis: Long,
    val limitMinutes: Int?,
)

data class UsageSnapshot(
    val hasAccess: Boolean = false,
    val totalMillis: Long = 0L,
    val topApps: List<UsageItemUi> = emptyList(),
)

/** Problems shown at the top of the overview, most important first. */
sealed interface DashboardWarning {
    data class ProtectionMissing(val missingCount: Int) : DashboardWarning

    /** "Block connections without VPN" cuts every app off the network. */
    data object VpnLockdown : DashboardWarning

    /** Internet rules exist, but the VPN permission is missing, so they have no effect. */
    data object VpnMissing : DashboardWarning
}

/** Today's tasks and a running special allowance. */
data class DashboardToday(
    /** Wall-clock end of a running special allowance. */
    val specialAllowanceEndsAtMillis: Long? = null,
    val tasksDue: Int = 0,
    val tasksDone: Int = 0,
    /** Reported as done by the child and waiting for the parent's confirmation. */
    val tasksWaiting: Int = 0,
)

data class DashboardUiState(
    /** The clock was set by hand; apps stay locked until the parent confirms the time. */
    val clockChanged: Boolean = false,
    val today: DashboardToday = DashboardToday(),
    val quickModes: List<QuickModeUi> = emptyList(),
    val blockAllInternet: Boolean = false,
    val internetBlockedAppCount: Int = 0,
    val protectionStatus: ProtectionStatus? = null,
    val warnings: List<DashboardWarning> = emptyList(),
    /** null while loading. */
    val usage: UsageSnapshot? = null,
    /** null while loading. */
    val weeklyReport: WeeklyReport? = null,
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    quickModeRepository: QuickModeRepository,
    private val settingsRepository: ProtectionSettingsRepository,
    private val ruleRepository: AppRuleRepository,
    private val protectionStatusRepository: ProtectionStatusRepository,
    private val usageRepository: UsageRepository,
    private val installedApps: InstalledAppRepository,
    private val activateQuickMode: ActivateQuickModeUseCase,
    private val deactivateQuickMode: DeactivateQuickModeUseCase,
    private val extendQuickMode: ExtendQuickModeUseCase,
    private val endScheduledModeToday: EndScheduledModeTodayUseCase,
    private val updateSchedule: UpdateQuickModeScheduleUseCase,
    private val enforcement: EnforcementController,
    private val endSpecialAllowance: EndSpecialAllowanceUseCase,
    observeSpecialAllowanceEnd: ObserveSpecialAllowanceEndUseCase,
    observeTodayTasks: ObserveTodayTasksUseCase,
    private val getWeeklyReport: GetWeeklyReportUseCase,
    private val clock: ClockSource,
    private val clockIntegrity: ClockIntegrityRepository,
) : ViewModel() {

    private val protectionStatus = MutableStateFlow<ProtectionStatus?>(null)

    val messages = UiMessageQueue()
    private val usageRefreshRequests = MutableStateFlow(0)

    /** Remaining times are shown in whole minutes, so a 10-second tick is precise enough. */
    private val quickModesUi = combine(quickModeRepository.observeStates(), ticker(MODE_TICK_MILLIS)) { states, _ ->
        val time = clock.evaluationTime()
        states.map { it.toUi(time) }
    }

    /** Reloaded on request and once a minute, only while the overview is visible. */
    private val usage: Flow<UsageSnapshot?> = combine(usageRefreshRequests, ticker(USAGE_REFRESH_MILLIS)) { _, _ -> }
        .map<Unit, UsageSnapshot?> { loadUsage() }
        .onStart { emit(null) }

    /** Seven days of usage events are expensive to read: only on request and every 15 minutes. */
    private val weeklyReport: Flow<WeeklyReport?> = combine(usageRefreshRequests, ticker(WEEKLY_REFRESH_MILLIS)) { _, _ -> }
        .map<Unit, WeeklyReport?> { getWeeklyReport() }
        .onStart { emit(null) }

    private val today: Flow<DashboardToday> = combine(
        observeSpecialAllowanceEnd(),
        observeTodayTasks(),
        ticker(MODE_TICK_MILLIS),
    ) { allowanceEnd, tasks, _ ->
        DashboardToday(
            specialAllowanceEndsAtMillis = allowanceEnd?.takeIf { it > clock.currentTimeMillis() },
            tasksDue = tasks.size,
            tasksDone = tasks.count { it.isDone },
            tasksWaiting = tasks.count { it.isRequested && !it.isDone },
        )
    }

    val uiState: StateFlow<DashboardUiState> = combine(
        combine(quickModesUi, today, clockIntegrity.clockChanged, ::Triple),
        settingsRepository.settings,
        ruleRepository.observeRules(),
        protectionStatus,
        combine(usage, weeklyReport, ::Pair),
    ) { (modes, today, clockChanged), settings, rules, status, (usageSnapshot, weekly) ->
        val internetBlockedAppCount = rules.count { it.internetBlocked && !it.alwaysAllowed }
        DashboardUiState(
            clockChanged = clockChanged,
            today = today,
            quickModes = modes,
            blockAllInternet = settings.blockAllInternet,
            internetBlockedAppCount = internetBlockedAppCount,
            protectionStatus = status,
            warnings = warningsFor(status, hasInternetRules = settings.blockAllInternet || internetBlockedAppCount > 0),
            usage = usageSnapshot,
            weeklyReport = weekly,
        )
    }.stateIn(viewModelScope, WhileUiSubscribed, DashboardUiState())

    fun refresh() {
        protectionStatus.value = protectionStatusRepository.currentStatus()
        usageRefreshRequests.value++
    }

    fun endAllowance() = endSpecialAllowance()

    /** The parent checked the device time; apps follow their normal rules again. */
    fun confirmClock() = clockIntegrity.clear()

    fun startMode(mode: QuickMode, durationMillis: Long?) {
        viewModelScope.launch {
            activateQuickMode(mode, durationMillis)
            enforcement.refresh()
            messages.show(R.string.mode_started_message, actionRes = R.string.action_undo, onAction = { stopMode(mode, announce = false) })
        }
    }

    fun stopMode(mode: QuickMode) = stopMode(mode, announce = true)

    private fun stopMode(mode: QuickMode, announce: Boolean) {
        viewModelScope.launch {
            deactivateQuickMode(mode)
            enforcement.refresh()
            if (announce) messages.show(R.string.mode_stopped_message)
        }
    }

    /** Adds time to a running mode in one step, so it never ends in between. */
    fun extendMode(mode: QuickMode, extraMillis: Long) {
        viewModelScope.launch {
            if (extendQuickMode(mode, extraMillis)) {
                enforcement.refresh()
                messages.show(R.string.mode_extended_message, (extraMillis / MINUTE_MILLIS).toInt())
            }
        }
    }

    /** Ends tonight's scheduled bedtime; the schedule applies again next time. */
    fun endModeToday(mode: QuickMode) {
        viewModelScope.launch {
            endScheduledModeToday(mode)
            enforcement.refresh()
            messages.show(R.string.mode_ended_today_message)
        }
    }

    fun setSchedule(mode: QuickMode, enabled: Boolean, window: TimeWindow) {
        viewModelScope.launch {
            updateSchedule(mode, enabled, window)
            enforcement.refresh()
        }
    }

    fun setBlockAllInternet(blocked: Boolean) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(blockAllInternet = blocked) }
            enforcement.refresh()
            messages.show(if (blocked) R.string.internet_blocked_message else R.string.internet_unblocked_message)
        }
    }

    private suspend fun loadUsage(): UsageSnapshot {
        if (!usageRepository.hasUsageAccess()) return UsageSnapshot(hasAccess = false)
        val totals = usageRepository.usageTodayMillis()
        val launchable = installedApps.getLaunchableApps().associateBy { it.packageName }
        val relevant = totals.filterKeys { it in launchable && launchable[it]?.isEssential == false }
        val top = relevant.entries
            .sortedByDescending { it.value }
            .take(TOP_APPS)
            .map { (pkg, millis) ->
                UsageItemUi(
                    packageName = pkg,
                    label = launchable[pkg]?.label ?: pkg,
                    usedMillis = millis,
                    limitMinutes = ruleRepository.getRule(pkg)?.dailyLimitFor(clock.evaluationTime().isWeekend),
                )
            }
        return UsageSnapshot(hasAccess = true, totalMillis = relevant.values.sum(), topApps = top)
    }

    private fun warningsFor(status: ProtectionStatus?, hasInternetRules: Boolean): List<DashboardWarning> {
        if (status == null) return emptyList()
        return buildList {
            if (status.vpnLockdownEnabled) add(DashboardWarning.VpnLockdown)
            if (hasInternetRules && !status.vpnPermissionGranted) add(DashboardWarning.VpnMissing)
            if (!status.isComplete) add(DashboardWarning.ProtectionMissing(status.missingCount))
        }
    }

    private fun ticker(periodMillis: Long): Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            delay(periodMillis)
        }
    }

    private fun QuickModeState.toUi(time: EvaluationTime): QuickModeUi {
        val active = QuickModeEvaluator.evaluate(this, time)
        return QuickModeUi(
            mode = mode,
            isActive = active != null,
            isManuallyActive = active != null && active.scheduledEndMinuteOfDay == null,
            isScheduledActive = active != null && active.scheduledEndMinuteOfDay != null,
            remainingMillis = active?.remainingMillis,
            scheduledEndMinuteOfDay = active?.scheduledEndMinuteOfDay,
            schedule = schedule,
            isScheduleEnabled = isScheduleEnabled,
        )
    }

    private companion object {
        const val MINUTE_MILLIS = 60_000L
        const val MODE_TICK_MILLIS = 10_000L
        const val USAGE_REFRESH_MILLIS = 60_000L
        const val WEEKLY_REFRESH_MILLIS = 15 * 60_000L
        const val TOP_APPS = 6
    }
}
