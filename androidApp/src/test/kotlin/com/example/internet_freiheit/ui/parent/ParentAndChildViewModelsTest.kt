package com.example.internet_freiheit.ui.parent

import androidx.lifecycle.SavedStateHandle
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.AccessMode
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.AppRule
import com.example.internet_freiheit.domain.model.AuthenticatorSetup
import com.example.internet_freiheit.domain.model.BreakState
import com.example.internet_freiheit.domain.model.ChoreTask
import com.example.internet_freiheit.domain.model.InstalledApp
import com.example.internet_freiheit.domain.model.PinVerificationResult
import com.example.internet_freiheit.domain.model.ProtectionSettings
import com.example.internet_freiheit.domain.model.ProtectionStatus
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.QuickModeState
import com.example.internet_freiheit.domain.model.RecoveryCode
import com.example.internet_freiheit.domain.model.ReleaseMethod
import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.model.TamperLogEntry
import com.example.internet_freiheit.domain.model.TaskCompletion
import com.example.internet_freiheit.domain.model.TaskDayStatus
import com.example.internet_freiheit.domain.model.TaskDoneRequest
import com.example.internet_freiheit.domain.model.TaskKind
import com.example.internet_freiheit.domain.model.TaskSchedule
import com.example.internet_freiheit.domain.repository.AppRuleRepository
import com.example.internet_freiheit.domain.repository.BreakRepository
import com.example.internet_freiheit.domain.repository.ClockIntegrityRepository
import com.example.internet_freiheit.domain.repository.EnforcementController
import com.example.internet_freiheit.domain.repository.InstalledAppRepository
import com.example.internet_freiheit.domain.repository.ParentAuthRepository
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.domain.repository.ProtectionSettingsRepository
import com.example.internet_freiheit.domain.repository.ProtectionStatusRepository
import com.example.internet_freiheit.domain.repository.QuickModeRepository
import com.example.internet_freiheit.domain.repository.RewardRepository
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.domain.repository.TaskRepository
import com.example.internet_freiheit.domain.repository.TransactionRunner
import com.example.internet_freiheit.domain.repository.UsageRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.usecase.ActivateQuickModeUseCase
import com.example.internet_freiheit.domain.usecase.AllowSystemScreenVisitUseCase
import com.example.internet_freiheit.domain.usecase.ConfirmTaskWithPinUseCase
import com.example.internet_freiheit.domain.usecase.CreateReleaseAuthenticatorUseCase
import com.example.internet_freiheit.domain.usecase.DeactivateQuickModeUseCase
import com.example.internet_freiheit.domain.usecase.DeleteTaskUseCase
import com.example.internet_freiheit.domain.usecase.EnableReleaseAuthenticatorUseCase
import com.example.internet_freiheit.domain.usecase.EndScheduledModeTodayUseCase
import com.example.internet_freiheit.domain.usecase.EndSpecialAllowanceUseCase
import com.example.internet_freiheit.domain.usecase.ExtendQuickModeUseCase
import com.example.internet_freiheit.domain.usecase.GetChildOverviewUseCase
import com.example.internet_freiheit.domain.usecase.GetEffectiveRulesUseCase
import com.example.internet_freiheit.domain.usecase.GetPinLockoutUseCase
import com.example.internet_freiheit.domain.usecase.GetReleasePinLockoutUseCase
import com.example.internet_freiheit.domain.usecase.GetTaskEffectUseCase
import com.example.internet_freiheit.domain.usecase.GetWeeklyReportUseCase
import com.example.internet_freiheit.domain.usecase.ObserveReleaseMethodUseCase
import com.example.internet_freiheit.domain.usecase.ObserveReleasePinConfiguredUseCase
import com.example.internet_freiheit.domain.usecase.ObserveRewardBalanceUseCase
import com.example.internet_freiheit.domain.usecase.ObserveSpecialAllowanceEndUseCase
import com.example.internet_freiheit.domain.usecase.ObserveTaskListUseCase
import com.example.internet_freiheit.domain.usecase.ObserveTaskStreakUseCase
import com.example.internet_freiheit.domain.usecase.ObserveTodayTasksUseCase
import com.example.internet_freiheit.domain.usecase.RedeemRewardUseCase
import com.example.internet_freiheit.domain.usecase.RedeemSpecialAllowanceUseCase
import com.example.internet_freiheit.domain.usecase.RemoveReleasePinUseCase
import com.example.internet_freiheit.domain.usecase.RequestTaskDoneUseCase
import com.example.internet_freiheit.domain.usecase.SaveTaskUseCase
import com.example.internet_freiheit.domain.usecase.SetReleasePinUseCase
import com.example.internet_freiheit.domain.usecase.SetTaskDoneTodayUseCase
import com.example.internet_freiheit.domain.usecase.UpdateQuickModeScheduleUseCase
import com.example.internet_freiheit.domain.usecase.VerifyParentPinUseCase
import com.example.internet_freiheit.domain.usecase.VerifyRecoveryCodeUseCase
import com.example.internet_freiheit.ui.auth.lock.PinUnlockControllerFactory
import com.example.internet_freiheit.ui.child.ChildHomeViewModel
import com.example.internet_freiheit.ui.parent.apps.AppDetailViewModel
import com.example.internet_freiheit.ui.parent.apps.AppListUiState
import com.example.internet_freiheit.ui.parent.apps.AppListViewModel
import com.example.internet_freiheit.ui.parent.apps.AppSort
import com.example.internet_freiheit.ui.parent.apps.AppStatus
import com.example.internet_freiheit.ui.parent.dashboard.DashboardViewModel
import com.example.internet_freiheit.ui.parent.protection.ProtectionViewModel
import com.example.internet_freiheit.ui.parent.tasks.TasksViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ParentAndChildViewModelsTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val minute = 60_000L
    private val baseDate: LocalDate = LocalDate.of(2026, 12, 4)
    private val baseWallMillis: Long = baseDate.atTime(14, 0)
        .atZone(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()

    // --- Fakes ---

    private class FakeClock(
        var elapsed: Long = 100_000L,
        var wall: Long,
        var boot: Int = 1,
    ) : ClockSource {
        override fun elapsedRealtime(): Long = elapsed
        override fun currentTimeMillis(): Long = wall
        override fun bootCount(): Int = boot
    }

    private class FakeEnforcementController : EnforcementController {
        var refreshCount = 0
        override fun refresh() {
            refreshCount++
        }
    }

    private class FakeProtectionSettingsRepository(
        initial: ProtectionSettings = ProtectionSettings(),
    ) : ProtectionSettingsRepository {
        private val state = MutableStateFlow(initial)
        override val settings: Flow<ProtectionSettings> = state.asStateFlow()

        val current: ProtectionSettings
            get() = state.value

        override suspend fun update(transform: (ProtectionSettings) -> ProtectionSettings) {
            state.update(transform)
        }

        override suspend fun setHolidayMode(enabled: Boolean) {
            state.update { it.copy(holidayMode = enabled) }
        }

        override suspend fun setCategoryDailyLimit(category: AppCategory, minutes: Int?) {
            state.update { current ->
                val updated = current.categoryDailyLimitsMinutes.toMutableMap()
                if (minutes == null || minutes <= 0) updated.remove(category) else updated[category] = minutes
                current.copy(categoryDailyLimitsMinutes = updated)
            }
        }
    }

    private class FakeQuickModeRepository : QuickModeRepository {
        private val state = MutableStateFlow(
            QuickMode.entries.associateWith { QuickModeState.default(it) },
        )

        override fun observeStates(): Flow<List<QuickModeState>> =
            state.map { map -> QuickMode.entries.map { map.getValue(it) } }

        override suspend fun getState(mode: QuickMode): QuickModeState = state.value.getValue(mode)

        override suspend fun saveState(state: QuickModeState) {
            this.state.update { it + (state.mode to state) }
        }

        override suspend fun updateState(
            mode: QuickMode,
            transform: (QuickModeState) -> QuickModeState,
        ): QuickModeState {
            var saved = QuickModeState.default(mode)
            state.update { current ->
                saved = transform(current.getValue(mode))
                current + (mode to saved)
            }
            return saved
        }
    }

    private class FakeAppRuleRepository(
        initial: List<AppRule> = emptyList(),
    ) : AppRuleRepository {
        private val rules = MutableStateFlow(initial.associateBy { it.packageName })
        var failUpsert: Exception? = null

        override fun observeRules(): Flow<List<AppRule>> = rules.map { it.values.toList() }

        override fun observeRule(packageName: String): Flow<AppRule?> = rules.map { it[packageName] }

        override suspend fun getRule(packageName: String): AppRule? = rules.value[packageName]

        override suspend fun upsertRule(rule: AppRule) {
            failUpsert?.let { throw it }
            rules.update { it + (rule.packageName to rule) }
        }

        override suspend fun upsertRules(rules: List<AppRule>) {
            failUpsert?.let { throw it }
            this.rules.update { current -> current + rules.associateBy { it.packageName } }
        }

        override suspend fun deleteRule(packageName: String) {
            rules.update { it - packageName }
        }
    }

    private class FakeInstalledAppRepository(
        var apps: List<InstalledApp> = emptyList(),
    ) : InstalledAppRepository {
        var failGetLaunchable: Exception? = null
        var launchableGate: CompletableDeferred<Unit>? = null

        override suspend fun getLaunchableApps(forceRefresh: Boolean): List<InstalledApp> {
            launchableGate?.await()
            failGetLaunchable?.let { throw it }
            return apps
        }

        override suspend fun getApp(packageName: String): InstalledApp? =
            apps.firstOrNull { it.packageName == packageName }
    }

    private class FakeUsageRepository(
        var accessGranted: Boolean = true,
        var todayUsage: Map<String, Long> = emptyMap(),
    ) : UsageRepository {
        override fun hasUsageAccess(): Boolean = accessGranted
        override suspend fun usageTodayMillis(): Map<String, Long> = todayUsage
        override suspend fun usageBetweenMillis(startMillis: Long, endMillis: Long): Map<String, Long> = todayUsage
        override suspend fun currentForegroundPackage(): String? = null
    }

    private class FakeProtectionStatusRepository(
        var status: ProtectionStatus = ProtectionStatus(
            accessibilityServiceEnabled = true,
            usageAccessGranted = true,
            deviceAdminActive = true,
            overlayPermissionGranted = true,
            notificationsGranted = true,
            batteryOptimizationIgnored = true,
            vpnPermissionGranted = true,
        ),
    ) : ProtectionStatusRepository {
        override fun currentStatus(): ProtectionStatus = status
        override suspend fun fetchStatus(): ProtectionStatus = status
    }

    private class FakeClockIntegrityRepository : ClockIntegrityRepository {
        private val _clockChanged = MutableStateFlow(false)
        override val clockChanged: StateFlow<Boolean> = _clockChanged.asStateFlow()
        override fun markChanged() {
            _clockChanged.value = true
        }
        override fun clear() {
            _clockChanged.value = false
        }
    }

    private class FakeParentSessionRepository : ParentSessionRepository {
        private val _isUnlocked = MutableStateFlow(true)
        override val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()
        override fun unlock() { _isUnlocked.value = true }
        override fun lock() { _isUnlocked.value = false }
        override fun allowLeavingApp(durationMillis: Long) = Unit
        override fun onAppLeft() = Unit
        override fun grantSettingsAccess(durationMillis: Long) = Unit
        override fun revokeSettingsAccess() = Unit
        override fun hasSettingsAccess(): Boolean = false
        override fun grantAppAllowance(packageName: String, durationMillis: Long) = Unit
        override fun endAppAllowances() = Unit
        override fun appAllowanceRemainingMillis(packageName: String): Long = 0L
        private val _deviceAllowanceEndsAt = MutableStateFlow<Long?>(null)
        override val deviceAllowanceEndsAt: StateFlow<Long?> = _deviceAllowanceEndsAt.asStateFlow()
        override fun grantDeviceAllowance(durationMillis: Long) = Unit
        override fun endDeviceAllowance() { _deviceAllowanceEndsAt.value = null }
        override fun deviceAllowanceRemainingMillis(): Long = 0L
    }

    private class FakeTaskRepository(
        initialTasks: List<ChoreTask> = emptyList(),
    ) : TaskRepository {
        private val tasks = MutableStateFlow(initialTasks)
        private val completions = MutableStateFlow<List<TaskCompletion>>(emptyList())
        private val requests = MutableStateFlow<List<TaskDoneRequest>>(emptyList())

        var undoCalls = 0
        var requestDoneCalls = 0
        var requestDoneGate: CompletableDeferred<Unit>? = null

        /** Number of upcoming observeTasks() subscriptions that fail, to test error states. */
        var failingObservations = 0

        override fun observeTasks(): Flow<List<ChoreTask>> {
            if (failingObservations > 0) {
                failingObservations--
                return kotlinx.coroutines.flow.flow { throw java.io.IOException("database unavailable") }
            }
            return tasks.asStateFlow()
        }
        override suspend fun getTasks(): List<ChoreTask> = tasks.value
        override fun observeCompletions(): Flow<List<TaskCompletion>> = completions.asStateFlow()
        override suspend fun getCompletions(date: LocalDate): List<TaskCompletion> =
            completions.value.filter { it.date == date }
        override suspend fun save(task: ChoreTask) {
            tasks.update { list -> list.filterNot { it.id == task.id } + task }
        }
        override suspend fun delete(taskId: Long) {
            tasks.update { list -> list.filterNot { it.id == taskId } }
            completions.update { list -> list.filterNot { it.taskId == taskId } }
            requests.update { list -> list.filterNot { it.taskId == taskId } }
        }
        override suspend fun confirm(completion: TaskCompletion) {
            completions.update { list ->
                list.filterNot { it.taskId == completion.taskId && it.date == completion.date } + completion
            }
        }
        override suspend fun undoConfirmation(taskId: Long, date: LocalDate) {
            undoCalls++
            completions.update { list -> list.filterNot { it.taskId == taskId && it.date == date } }
        }
        override suspend fun getCompletionsSince(from: LocalDate): List<TaskCompletion> =
            completions.value.filter { !it.date.isBefore(from) }
        override fun observeDoneRequests(): Flow<List<TaskDoneRequest>> = requests.asStateFlow()
        override suspend fun requestDone(request: TaskDoneRequest) {
            requestDoneCalls++
            requestDoneGate?.await()
            requests.update { list ->
                list.filterNot { it.taskId == request.taskId && it.date == request.date } + request
            }
        }
        override suspend fun withdrawDoneRequest(taskId: Long, date: LocalDate) {
            requests.update { list -> list.filterNot { it.taskId == taskId && it.date == date } }
        }
        override suspend fun deleteHistoryBefore(cutoff: LocalDate, today: LocalDate) = Unit
    }

    private class FakeRewardRepository(initialBalance: Int = 30) : RewardRepository {
        private val balanceFlow = MutableStateFlow(initialBalance)
        private val redeemedByDay = MutableStateFlow<Map<LocalDate, Int>>(emptyMap())

        var redeemCalls = 0
        var redeemGate: CompletableDeferred<Unit>? = null

        override fun observeBalance(): Flow<Int> = balanceFlow.asStateFlow()
        override suspend fun balance(): Int = balanceFlow.value
        override suspend fun earn(taskId: Long, date: LocalDate, minutes: Int, atMillis: Long) {
            balanceFlow.update { it + minutes }
        }
        override suspend fun revokeEarned(taskId: Long, date: LocalDate, atMillis: Long) = Unit
        override suspend fun redeem(minutes: Int, date: LocalDate, atMillis: Long): Boolean {
            redeemCalls++
            redeemGate?.await()
            if (balanceFlow.value < minutes) return false
            balanceFlow.update { it - minutes }
            redeemedByDay.update { it + (date to ((it[date] ?: 0) + minutes)) }
            return true
        }
        override suspend fun redeemedOn(date: LocalDate): Int = redeemedByDay.value[date] ?: 0
        override fun observeRedeemedOn(date: LocalDate): Flow<Int> = redeemedByDay.map { it[date] ?: 0 }
        override suspend fun compactBefore(cutoffEpochDay: Long) = Unit
    }

    private class FakeTamperLogRepository : TamperLogRepository {
        override fun observeRecent(limit: Int): Flow<List<TamperLogEntry>> = MutableStateFlow(emptyList())
        override suspend fun log(type: TamperEventType, details: String?) = Unit
        override suspend fun entriesSince(fromMillis: Long): List<TamperLogEntry> = emptyList()
        override suspend fun clear() = Unit
    }

    private class FakeBreakRepository : BreakRepository {
        override fun stateIn(aheadMillis: Long): BreakState = BreakState.NONE
    }

    private class FakeParentAuthRepository : ParentAuthRepository {
        private val releaseMethodFlow = MutableStateFlow(ReleaseMethod.NONE)
        override fun observePinConfigured(): Flow<Boolean> = MutableStateFlow(true)
        override suspend fun lockoutRemainingMillis(): Long = 0L
        override suspend fun isPinDisabled(): Boolean = false
        override suspend fun setupInitialPin(pin: String): RecoveryCode = RecoveryCode("12345678")
        override suspend fun verifyPin(pin: String): PinVerificationResult = PinVerificationResult.Success
        override suspend fun verifyRecoveryCode(code: String): PinVerificationResult = PinVerificationResult.Success
        override suspend fun authorizePinChange(currentPin: String): PinVerificationResult = PinVerificationResult.Success
        override suspend fun completePinReset(newPin: String): RecoveryCode = RecoveryCode("87654321")
        override fun observeReleaseMethod(): Flow<ReleaseMethod> = releaseMethodFlow.asStateFlow()
        override suspend fun setReleasePin(pin: String): Boolean = true
        override fun createReleaseAuthenticator(): AuthenticatorSetup = AuthenticatorSetup("AAAA", "otpauth://totp/test")
        override suspend fun enableReleaseAuthenticator(setup: AuthenticatorSetup, code: String): Boolean = true
        override suspend fun removeRelease() { releaseMethodFlow.value = ReleaseMethod.NONE }
        override suspend fun verifyReleasePin(pin: String): PinVerificationResult = PinVerificationResult.Success
        override suspend fun releaseLockoutRemainingMillis(): Long = 0L
        override suspend fun isReleaseDisabled(): Boolean = false
    }

    private val immediateTransaction = object : TransactionRunner {
        override suspend fun <T> run(block: suspend () -> T): T = block()
    }

    // --- 1. DashboardViewModel ---

    @Test
    fun dashboardSetHolidayModeUpdatesStateAndRefreshesEnforcement() = runTest(mainDispatcherRule.dispatcher) {
        val clock = FakeClock(wall = baseWallMillis)
        val settings = FakeProtectionSettingsRepository()
        val quickModes = FakeQuickModeRepository()
        val rules = FakeAppRuleRepository()
        val statusRepo = FakeProtectionStatusRepository()
        val usageRepo = FakeUsageRepository()
        val installedApps = FakeInstalledAppRepository()
        val enforcement = FakeEnforcementController()
        val session = FakeParentSessionRepository()
        val tasks = FakeTaskRepository()
        val tamperLog = FakeTamperLogRepository()
        val clockIntegrity = FakeClockIntegrityRepository()

        val vm = DashboardViewModel(
            quickModeRepository = quickModes,
            settingsRepository = settings,
            ruleRepository = rules,
            protectionStatusRepository = statusRepo,
            usageRepository = usageRepo,
            installedApps = installedApps,
            activateQuickMode = ActivateQuickModeUseCase(quickModes, session, clock),
            deactivateQuickMode = DeactivateQuickModeUseCase(quickModes, clock),
            extendQuickMode = ExtendQuickModeUseCase(quickModes, clock),
            endScheduledModeToday = EndScheduledModeTodayUseCase(quickModes, clock),
            updateSchedule = UpdateQuickModeScheduleUseCase(quickModes, clock),
            enforcement = enforcement,
            endSpecialAllowance = EndSpecialAllowanceUseCase(session, enforcement),
            observeSpecialAllowanceEnd = ObserveSpecialAllowanceEndUseCase(session, clock),
            observeTodayTasks = ObserveTodayTasksUseCase(tasks, clock),
            getWeeklyReport = GetWeeklyReportUseCase(usageRepo, installedApps, tasks, tamperLog, clock),
            clock = clock,
            clockIntegrity = clockIntegrity,
        )

        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()
        assertFalse(vm.uiState.value.holidayMode)

        vm.setHolidayMode(true)
        runCurrent()

        assertTrue(vm.uiState.value.holidayMode)
        assertTrue(settings.current.holidayMode)
        assertEquals(1, enforcement.refreshCount)
    }

    @Test
    fun dashboardUndoStartModeStopsOnlyWhenTokenIsUnchanged() = runTest(mainDispatcherRule.dispatcher) {
        val clock = FakeClock(wall = baseWallMillis)
        val settings = FakeProtectionSettingsRepository()
        val quickModes = FakeQuickModeRepository()
        val rules = FakeAppRuleRepository()
        val statusRepo = FakeProtectionStatusRepository()
        val usageRepo = FakeUsageRepository()
        val installedApps = FakeInstalledAppRepository()
        val enforcement = FakeEnforcementController()
        val session = FakeParentSessionRepository()
        val tasks = FakeTaskRepository()
        val tamperLog = FakeTamperLogRepository()
        val clockIntegrity = FakeClockIntegrityRepository()

        val vm = DashboardViewModel(
            quickModeRepository = quickModes,
            settingsRepository = settings,
            ruleRepository = rules,
            protectionStatusRepository = statusRepo,
            usageRepository = usageRepo,
            installedApps = installedApps,
            activateQuickMode = ActivateQuickModeUseCase(quickModes, session, clock),
            deactivateQuickMode = DeactivateQuickModeUseCase(quickModes, clock),
            extendQuickMode = ExtendQuickModeUseCase(quickModes, clock),
            endScheduledModeToday = EndScheduledModeTodayUseCase(quickModes, clock),
            updateSchedule = UpdateQuickModeScheduleUseCase(quickModes, clock),
            enforcement = enforcement,
            endSpecialAllowance = EndSpecialAllowanceUseCase(session, enforcement),
            observeSpecialAllowanceEnd = ObserveSpecialAllowanceEndUseCase(session, clock),
            observeTodayTasks = ObserveTodayTasksUseCase(tasks, clock),
            getWeeklyReport = GetWeeklyReportUseCase(usageRepo, installedApps, tasks, tamperLog, clock),
            clock = clock,
            clockIntegrity = clockIntegrity,
        )

        // Case 1: Undo immediately while token is unchanged -> stops LEARNING mode.
        vm.startMode(QuickMode.LEARNING, 30 * minute)
        runCurrent()
        assertTrue(quickModes.getState(QuickMode.LEARNING).isActive)
        val firstUndo = vm.messages.current.value?.onAction
        assertNotNull(firstUndo)

        firstUndo!!.invoke()
        runCurrent()
        assertFalse(quickModes.getState(QuickMode.LEARNING).isActive)

        // Case 2: Start again, capture Undo callback, then extend the mode -> stale Undo is ignored!
        clock.wall += 5_000L
        vm.startMode(QuickMode.LEARNING, 30 * minute)
        runCurrent()
        assertTrue(quickModes.getState(QuickMode.LEARNING).isActive)
        val staleUndoAfterExtend = vm.messages.current.value?.onAction
        assertNotNull(staleUndoAfterExtend)

        clock.wall += 5_000L
        vm.extendMode(QuickMode.LEARNING, 15 * minute)
        runCurrent()
        val refreshCountAfterExtend = enforcement.refreshCount

        staleUndoAfterExtend!!.invoke()
        runCurrent()
        assertTrue(quickModes.getState(QuickMode.LEARNING).isActive)
        assertEquals(refreshCountAfterExtend, enforcement.refreshCount)

        // Case 3: Restart the mode -> stale Undo from previous start is also ignored!
        clock.wall += 5_000L
        vm.startMode(QuickMode.LEARNING, 60 * minute)
        runCurrent()
        val staleUndoBeforeRestart = vm.messages.current.value?.onAction
        assertNotNull(staleUndoBeforeRestart)

        clock.wall += 5_000L
        vm.startMode(QuickMode.LEARNING, 45 * minute)
        runCurrent()
        val refreshCountAfterRestart = enforcement.refreshCount

        staleUndoBeforeRestart!!.invoke()
        runCurrent()
        assertTrue(quickModes.getState(QuickMode.LEARNING).isActive)
        assertEquals(refreshCountAfterRestart, enforcement.refreshCount)
    }

    // --- 2. AppListViewModel ---

    @Test
    fun appListSortingCategoryFilterMultiSelectAndBulkBlock() = runTest(mainDispatcherRule.dispatcher) {
        val clock = FakeClock(wall = baseWallMillis)
        val zeta = InstalledApp("com.example.zeta", "Zeta Game", false, AppCategory.GAME, false, false)
        val alpha = InstalledApp("com.example.alpha", "Alpha Video", false, AppCategory.ENTERTAINMENT, false, false)
        val beta = InstalledApp("com.example.beta", "Beta Learn", false, AppCategory.LEARNING, false, false)
        val essential = InstalledApp("com.android.launcher", "Launcher", true, AppCategory.SYSTEM, true, true)

        val initialRules = listOf(
            AppRule.default(zeta.packageName, AppCategory.GAME, baseWallMillis).copy(accessMode = AccessMode.BLOCKED),
            AppRule.default(alpha.packageName, AppCategory.ENTERTAINMENT, baseWallMillis).copy(dailyLimitMinutes = 60),
            AppRule.default(beta.packageName, AppCategory.LEARNING, baseWallMillis),
        )

        val installedApps = FakeInstalledAppRepository(listOf(zeta, alpha, beta, essential))
        val ruleRepo = FakeAppRuleRepository(initialRules)
        val usageRepo = FakeUsageRepository(
            todayUsage = mapOf(
                alpha.packageName to 45 * minute,
                beta.packageName to 15 * minute,
                essential.packageName to 10 * minute,
                zeta.packageName to 5 * minute,
            ),
        )
        val enforcement = FakeEnforcementController()

        val vm = AppListViewModel(
            installedApps = installedApps,
            ruleRepository = ruleRepo,
            usageRepository = usageRepo,
            enforcement = enforcement,
            clock = clock,
            computeDispatcher = mainDispatcherRule.dispatcher,
        )

        // Everything runs on the test scheduler: no real threads, no waiting in real time.
        fun awaitState(predicate: (AppListUiState) -> Boolean): AppListUiState {
            advanceUntilIdle()
            val state = vm.uiState.value
            assertTrue("unexpected state: $state", predicate(state))
            return state
        }

        backgroundScope.launch { vm.uiState.collect {} }
        vm.refresh(forceRefresh = true)
        runCurrent()

        // Default sort: NAME
        val byName = awaitState { !it.isLoading && it.items.size == 4 }
        assertEquals(
            listOf("com.example.alpha", "com.example.beta", "com.android.launcher", "com.example.zeta"),
            byName.items.map { it.packageName },
        )

        // Sort by USAGE_TODAY descending
        vm.onSortChange(AppSort.USAGE_TODAY)
        val byUsage = awaitState { it.sort == AppSort.USAGE_TODAY && it.items.firstOrNull()?.packageName == "com.example.alpha" }
        assertEquals(
            listOf("com.example.alpha", "com.example.beta", "com.android.launcher", "com.example.zeta"),
            byUsage.items.map { it.packageName },
        )

        // Sort by STATUS (BLOCKED -> LIMITED -> ALLOWED -> ESSENTIAL)
        vm.onSortChange(AppSort.STATUS)
        val byStatus = awaitState { it.sort == AppSort.STATUS && it.items.firstOrNull()?.status == AppStatus.BLOCKED }
        assertEquals(
            listOf("com.example.zeta", "com.example.alpha", "com.example.beta", "com.android.launcher"),
            byStatus.items.map { it.packageName },
        )

        // Category filter
        vm.onCategoryChange(AppCategory.GAME)
        val onlyGames = awaitState { it.selectedCategory == AppCategory.GAME && it.items.size == 1 }
        assertEquals(listOf("com.example.zeta"), onlyGames.items.map { it.packageName })

        vm.onCategoryChange(null)
        awaitState { it.selectedCategory == null && it.items.size == 4 }

        // Multi-select ignores essential apps; bulkBlock updates selected rules and refreshes enforcement.
        vm.toggleSelection(essential.packageName)
        vm.toggleSelection(alpha.packageName)
        vm.toggleSelection(beta.packageName)
        val withSelection = awaitState { it.selectedPackages == setOf(alpha.packageName, beta.packageName) }
        assertFalse(essential.packageName in withSelection.selectedPackages)

        vm.bulkBlock()
        runCurrent()

        assertEquals(AccessMode.BLOCKED, ruleRepo.getRule(alpha.packageName)?.accessMode)
        assertEquals(AccessMode.BLOCKED, ruleRepo.getRule(beta.packageName)?.accessMode)
        assertEquals(1, enforcement.refreshCount)
        assertEquals(emptySet<String>(), vm.uiState.value.selectedPackages)
        assertEquals(R.string.apps_bulk_blocked_message, vm.messages.current.value?.textRes)
    }

    // --- 3. TasksViewModel ---

    @Test
    fun tasksUndoDoneForDeletedTaskDoesNotCrash() = runTest(mainDispatcherRule.dispatcher) {
        val clock = FakeClock(wall = baseWallMillis)
        val task = ChoreTask(
            id = 7L,
            title = "Hausaufgaben",
            kind = TaskKind.REQUIRED,
            bonusMinutes = 0,
            schedule = TaskSchedule.Weekly(DayOfWeek.entries.toSet()),
            createdAtMillis = baseWallMillis - 24 * 60 * minute,
        )
        val taskRepo = FakeTaskRepository(listOf(task))
        val rewards = FakeRewardRepository()
        val enforcement = FakeEnforcementController()

        val vm = TasksViewModel(
            observeTaskList = ObserveTaskListUseCase(taskRepo, clock),
            taskRepository = taskRepo,
            saveTask = SaveTaskUseCase(taskRepo),
            deleteTask = DeleteTaskUseCase(taskRepo),
            setTaskDoneToday = SetTaskDoneTodayUseCase(taskRepo, rewards, immediateTransaction, clock, enforcement),
            enforcement = enforcement,
            clock = clock,
        )

        // Confirm task -> captures Undo action
        vm.setDoneToday(task.id, done = true)
        runCurrent()
        val confirmMessage = vm.messages.current.value
        assertEquals(R.string.task_confirmed_message, confirmMessage?.textRes)
        val undoAction = confirmMessage?.onAction
        assertNotNull(undoAction)

        // Delete the task before user taps Undo
        vm.delete(task.id)
        runCurrent()
        assertTrue(taskRepo.getTasks().isEmpty())

        // Triggering Undo on the deleted task must return cleanly without crashing or showing error.
        undoAction!!.invoke()
        runCurrent()

        assertEquals(0, taskRepo.undoCalls)
        assertEquals(R.string.task_deleted_message, vm.messages.current.value?.textRes)
    }

    @Test
    fun tasksShowLoadErrorAndRecoverOnRetry() = runTest(mainDispatcherRule.dispatcher) {
        val clock = FakeClock(wall = baseWallMillis)
        val taskRepo = FakeTaskRepository().apply { failingObservations = 1 }
        val rewards = FakeRewardRepository()
        val enforcement = FakeEnforcementController()
        val vm = TasksViewModel(
            observeTaskList = ObserveTaskListUseCase(taskRepo, clock),
            taskRepository = taskRepo,
            saveTask = SaveTaskUseCase(taskRepo),
            deleteTask = DeleteTaskUseCase(taskRepo),
            setTaskDoneToday = SetTaskDoneTodayUseCase(taskRepo, rewards, immediateTransaction, clock, enforcement),
            enforcement = enforcement,
            clock = clock,
        )
        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()

        // A failed load must end the spinner and offer a retry instead.
        assertTrue(vm.uiState.value.loadFailed)
        assertFalse(vm.uiState.value.isLoading)

        vm.retry()
        runCurrent()
        assertFalse(vm.uiState.value.loadFailed)
        assertFalse(vm.uiState.value.isLoading)
    }

    // --- 4. ProtectionViewModel ---

    @Test
    fun protectionSetCategoryDailyLimitAndBreakPolicyPersistAndSendFeedback() = runTest(mainDispatcherRule.dispatcher) {
        val settings = FakeProtectionSettingsRepository()
        val enforcement = FakeEnforcementController()
        val auth = FakeParentAuthRepository()
        val session = FakeParentSessionRepository()

        val vm = ProtectionViewModel(
            statusRepository = FakeProtectionStatusRepository(),
            allowSystemScreenVisit = AllowSystemScreenVisitUseCase(session),
            enforcement = enforcement,
            observeReleaseMethod = ObserveReleaseMethodUseCase(auth),
            setReleasePin = SetReleasePinUseCase(auth),
            removeReleasePin = RemoveReleasePinUseCase(auth),
            createReleaseAuthenticator = CreateReleaseAuthenticatorUseCase(auth),
            enableReleaseAuthenticator = EnableReleaseAuthenticatorUseCase(auth, enforcement),
            settingsRepository = settings,
        )

        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()
        assertEquals(45, vm.uiState.value.breakUseMinutes)
        assertEquals(10, vm.uiState.value.breakDurationMinutes)

        // Category daily limit: set & feedback
        vm.setCategoryDailyLimit(AppCategory.GAME, 45)
        runCurrent()

        assertEquals(mapOf(AppCategory.GAME to 45), settings.current.categoryDailyLimitsMinutes)
        assertEquals(mapOf(AppCategory.GAME to 45), vm.uiState.value.categoryDailyLimitsMinutes)
        assertEquals(1, enforcement.refreshCount)
        assertEquals(R.string.protection_category_budget_saved, vm.messages.current.value?.textRes)
        assertEquals(listOf(45), vm.messages.current.value?.args)

        // Category daily limit: clear & feedback
        vm.setCategoryDailyLimit(AppCategory.GAME, null)
        runCurrent()

        assertEquals(emptyMap<AppCategory, Int>(), settings.current.categoryDailyLimitsMinutes)
        assertEquals(2, enforcement.refreshCount)
        assertEquals(R.string.protection_category_budget_cleared, vm.messages.current.value?.textRes)

        // Break policy: set & feedback
        vm.setBreakPolicy(useMinutes = 30, breakMinutes = 5)
        runCurrent()

        assertEquals(30, settings.current.breakUseMinutes)
        assertEquals(5, settings.current.breakDurationMinutes)
        assertEquals(30, vm.uiState.value.breakUseMinutes)
        assertEquals(5, vm.uiState.value.breakDurationMinutes)
        assertEquals(3, enforcement.refreshCount)
        assertEquals(R.string.protection_break_policy_saved, vm.messages.current.value?.textRes)
        assertEquals(listOf(30, 5), vm.messages.current.value?.args)

        // Break policy: invalid bounds report failure message without mutating stored values
        vm.setBreakPolicy(useMinutes = 5, breakMinutes = 5)
        runCurrent()

        assertEquals(30, settings.current.breakUseMinutes)
        assertEquals(5, settings.current.breakDurationMinutes)
        assertEquals(R.string.action_failed_message, vm.messages.current.value?.textRes)
    }

    // --- 5. AppDetailViewModel ---

    @Test
    fun appDetailUpdateRuleUpdatesStateAndReportsDbErrorsViaMessages() = runTest(mainDispatcherRule.dispatcher) {
        val clock = FakeClock(wall = baseWallMillis)
        val pkg = "com.example.game"
        val app = InstalledApp(pkg, "Game", false, AppCategory.GAME, false, false)
        val installedApps = FakeInstalledAppRepository(listOf(app))
        val ruleRepo = FakeAppRuleRepository(listOf(AppRule.default(pkg, AppCategory.GAME, baseWallMillis)))
        val usageRepo = FakeUsageRepository(todayUsage = mapOf(pkg to 12 * minute))
        val enforcement = FakeEnforcementController()
        val settings = FakeProtectionSettingsRepository()

        val vm = AppDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("packageName" to pkg)),
            installedApps = installedApps,
            ruleRepository = ruleRepo,
            usageRepository = usageRepo,
            enforcement = enforcement,
            protectionSettings = settings,
            clock = clock,
        )
        runCurrent()

        assertFalse(vm.uiState.value.isLoading)
        assertEquals(AccessMode.ALLOWED, vm.uiState.value.rule?.accessMode)

        // Successful rule update
        vm.setDailyLimit(30)
        runCurrent()
        assertEquals(30, vm.uiState.value.rule?.dailyLimitMinutes)
        assertEquals(30, ruleRepo.getRule(pkg)?.dailyLimitMinutes)
        assertEquals(1, enforcement.refreshCount)
        assertNull(vm.messages.value)

        // Simulated DB error on upsert -> restores previous rule and emits failure message
        ruleRepo.failUpsert = IllegalStateException("Disk full")
        vm.setAccessMode(AccessMode.BLOCKED)
        runCurrent()

        assertEquals(AccessMode.ALLOWED, vm.uiState.value.rule?.accessMode)
        assertEquals(R.string.action_failed_message, vm.messages.value?.textRes)
    }

    // --- 6. ChildHomeViewModel ---

    @Test
    fun childHomeTracksBusyFlagsForRequestDoneAndRedeemAndRecoversAfterRetry() = runTest(mainDispatcherRule.dispatcher) {
        val clock = FakeClock(wall = baseWallMillis)
        val task = ChoreTask(
            id = 42L,
            title = "Tisch decken",
            kind = TaskKind.BONUS,
            bonusMinutes = 15,
            schedule = TaskSchedule.Weekly(DayOfWeek.entries.toSet()),
            createdAtMillis = baseWallMillis - 24 * 60 * minute,
        )
        val taskRepo = FakeTaskRepository(listOf(task))
        val rewards = FakeRewardRepository(initialBalance = 30)
        val installedApps = FakeInstalledAppRepository(
            listOf(InstalledApp("com.example.game", "Game", false, AppCategory.GAME, false, false)),
        )
        val rules = FakeAppRuleRepository()
        val quickModes = FakeQuickModeRepository()
        val usage = FakeUsageRepository()
        val session = FakeParentSessionRepository()
        val breaks = FakeBreakRepository()
        val clockIntegrity = FakeClockIntegrityRepository()
        val settings = FakeProtectionSettingsRepository()
        val auth = FakeParentAuthRepository()
        val tamperLog = FakeTamperLogRepository()
        val enforcement = FakeEnforcementController()

        // Fail first overview load to test error state + retry recovery.
        installedApps.failGetLaunchable = IllegalStateException("PackageManager busy")

        val getEffectiveRules = GetEffectiveRulesUseCase(installedApps, rules, clock)
        val getTaskEffect = GetTaskEffectUseCase(taskRepo, rewards, clock)
        val setTaskDoneToday = SetTaskDoneTodayUseCase(taskRepo, rewards, immediateTransaction, clock, enforcement)
        val pinFactory = PinUnlockControllerFactory(
            verifyParentPin = VerifyParentPinUseCase(auth, session),
            verifyRecoveryCode = VerifyRecoveryCodeUseCase(auth),
            getPinLockout = GetPinLockoutUseCase(auth),
            getReleasePinLockout = GetReleasePinLockoutUseCase(auth),
            observeReleaseMethod = ObserveReleaseMethodUseCase(auth),
            clock = clock,
        )

        val vm = ChildHomeViewModel(
            getOverview = GetChildOverviewUseCase(
                installedApps = installedApps,
                getEffectiveRules = getEffectiveRules,
                quickModes = quickModes,
                usage = usage,
                session = session,
                getTaskEffect = getTaskEffect,
                breaks = breaks,
                clock = clock,
                clockIntegrity = clockIntegrity,
                settings = settings,
            ),
            observeTodayTasks = ObserveTodayTasksUseCase(taskRepo, clock),
            observeReleasePinConfigured = ObserveReleasePinConfiguredUseCase(auth),
            observeSpecialAllowanceEnd = ObserveSpecialAllowanceEndUseCase(session, clock),
            observeTaskStreak = ObserveTaskStreakUseCase(taskRepo, clock),
            observeRewardBalance = ObserveRewardBalanceUseCase(rewards),
            observeTaskList = ObserveTaskListUseCase(taskRepo, clock),
            requestTaskDone = RequestTaskDoneUseCase(taskRepo, clock),
            redeemReward = RedeemRewardUseCase(rewards, clock, enforcement),
            confirmTaskWithPin = ConfirmTaskWithPinUseCase(auth, setTaskDoneToday, enforcement),
            redeemSpecialAllowance = RedeemSpecialAllowanceUseCase(auth, session, tamperLog, enforcement),
            pinControllerFactory = pinFactory,
            clock = clock,
        )

        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()

        // Error state after failed initial load
        assertFalse(vm.uiState.value.isLoading)
        assertTrue(vm.uiState.value.loadFailed)
        assertFalse(vm.uiState.value.isRetrying)

        // Retry shows isRetrying while loading and recovers cleanly once complete
        installedApps.failGetLaunchable = null
        val retryGate = CompletableDeferred<Unit>()
        installedApps.launchableGate = retryGate

        vm.retry()
        runCurrent()
        assertTrue(vm.uiState.value.isRetrying)

        retryGate.complete(Unit)
        installedApps.launchableGate = null
        runCurrent()
        assertFalse(vm.uiState.value.isRetrying)
        assertFalse(vm.uiState.value.loadFailed)

        // requestDone busy flag prevents duplicate calls while in flight
        val taskGate = CompletableDeferred<Unit>()
        taskRepo.requestDoneGate = taskGate
        val dayStatus = TaskDayStatus(task = task, isDone = false, isRequested = false)

        vm.reportTaskDone(dayStatus)
        vm.reportTaskDone(dayStatus) // second tap while busy must be ignored
        runCurrent()
        assertTrue(task.id in vm.uiState.value.busyTaskIds)
        assertEquals(1, taskRepo.requestDoneCalls)

        taskGate.complete(Unit)
        runCurrent()
        assertFalse(task.id in vm.uiState.value.busyTaskIds)
        assertEquals(R.string.child_task_reported_message, vm.messages.current.value?.textRes)

        // redeem busy flag prevents duplicate calls while in flight
        val redeemGate = CompletableDeferred<Unit>()
        rewards.redeemGate = redeemGate

        vm.redeem(15)
        vm.redeem(15) // second tap while redeeming must be ignored
        runCurrent()
        assertTrue(vm.uiState.value.isRedeeming)
        assertEquals(1, rewards.redeemCalls)

        redeemGate.complete(Unit)
        runCurrent()
        assertFalse(vm.uiState.value.isRedeeming)
        assertEquals(15, rewards.balance())
        assertEquals(R.string.child_reward_redeemed_message, vm.messages.current.value?.textRes)
    }
}
