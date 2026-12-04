package com.example.internet_freiheit.ui.child

import com.example.internet_freiheit.domain.model.BlockReason
import com.example.internet_freiheit.domain.model.AccessDecision
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CancellationException
import com.example.internet_freiheit.ui.common.UiMessageQueue
import com.example.internet_freiheit.R
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.TaskDayStatus
import com.example.internet_freiheit.domain.model.TaskStreak
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.usecase.AppTodayStatus
import com.example.internet_freiheit.domain.usecase.ChildOverview
import com.example.internet_freiheit.domain.usecase.ConfirmTaskWithPinUseCase
import com.example.internet_freiheit.domain.usecase.GetChildOverviewUseCase
import com.example.internet_freiheit.domain.usecase.ObserveReleasePinConfiguredUseCase
import com.example.internet_freiheit.domain.usecase.ObserveRewardBalanceUseCase
import com.example.internet_freiheit.domain.usecase.ObserveTaskListUseCase
import com.example.internet_freiheit.domain.usecase.ObserveTaskStreakUseCase
import com.example.internet_freiheit.domain.usecase.RedeemRewardUseCase
import com.example.internet_freiheit.domain.usecase.RequestTaskDoneUseCase
import com.example.internet_freiheit.domain.usecase.ObserveSpecialAllowanceEndUseCase
import com.example.internet_freiheit.domain.usecase.ObserveTodayTasksUseCase
import com.example.internet_freiheit.domain.usecase.RedeemSpecialAllowanceUseCase
import com.example.internet_freiheit.ui.auth.lock.PinUnlockController
import com.example.internet_freiheit.ui.auth.lock.PinUnlockControllerFactory
import com.example.internet_freiheit.ui.common.WhileUiSubscribed
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import javax.inject.Inject

data class ChildModeUi(
    val mode: QuickMode,
    /** Wall-clock end of a timed mode. */
    val endsAtMillis: Long?,
    /** End of the automatic schedule, minutes since midnight. */
    val scheduledEndMinuteOfDay: Int?,
)

data class ChildHomeUiState(
    val isLoading: Boolean = true,
    val modes: List<ChildModeUi> = emptyList(),
    /** Bedtime or the device lock blocks every app; per-app lists are not shown then. */
    val isDeviceLocked: Boolean = false,
    val restrictedApps: List<AppTodayStatus> = emptyList(),
    val blockedApps: List<AppTodayStatus> = emptyList(),
    val tasks: List<TaskDayStatus> = emptyList(),
    /** A release PIN exists, so a special allowance can be requested. */
    val canRequestSpecialAllowance: Boolean = false,
    /** Wall-clock end of a running special allowance. */
    val specialAllowanceEndsAtMillis: Long? = null,
    val streak: TaskStreak = TaskStreak(days = 0, bonusMinutesToday = 0),
    /** Earned reward minutes the child can redeem. */
    val rewardBalanceMinutes: Int = 0,
    /** Any task exists at all; otherwise rewards are not shown. */
    val hasTasks: Boolean = false,
    /** The overview could not be loaded; the screen offers to try again. */
    val loadFailed: Boolean = false,
    /** Tasks whose done report is being sent, so a second tap does nothing. */
    val busyTaskIds: Set<Long> = emptySet(),
    val isRedeeming: Boolean = false,
    /** Required tasks that lock games, videos and browsers right now. */
    val openRequiredTasks: Int = 0,
    /** True while an explicit retry of loading the overview is in flight. */
    val isRetrying: Boolean = false,
)

/** A PIN prompt shown on top of the child screen. */
sealed interface ChildPinRequest {
    val controller: PinUnlockController

    data class ConfirmTask(val task: TaskDayStatus, override val controller: PinUnlockController) : ChildPinRequest

    data class SpecialAllowance(val durationMillis: Long, override val controller: PinUnlockController) : ChildPinRequest
}

@HiltViewModel
class ChildHomeViewModel @Inject constructor(
    private val getOverview: GetChildOverviewUseCase,
    observeTodayTasks: ObserveTodayTasksUseCase,
    observeReleasePinConfigured: ObserveReleasePinConfiguredUseCase,
    observeSpecialAllowanceEnd: ObserveSpecialAllowanceEndUseCase,
    observeTaskStreak: ObserveTaskStreakUseCase,
    observeRewardBalance: ObserveRewardBalanceUseCase,
    observeTaskList: ObserveTaskListUseCase,
    private val requestTaskDone: RequestTaskDoneUseCase,
    private val redeemReward: RedeemRewardUseCase,
    private val confirmTaskWithPin: ConfirmTaskWithPinUseCase,
    private val redeemSpecialAllowance: RedeemSpecialAllowanceUseCase,
    private val pinControllerFactory: PinUnlockControllerFactory,
    private val clock: ClockSource,
) : ViewModel() {

    private val refreshRequests = MutableStateFlow(0)
    private var pinScope: CoroutineScope? = null
    private val busyTaskIds = MutableStateFlow<Set<Long>>(emptySet())
    private val isRedeeming = MutableStateFlow(false)
    private val isRetrying = MutableStateFlow(false)

    val messages = UiMessageQueue()

    private val _pinRequest = MutableStateFlow<ChildPinRequest?>(null)
    val pinRequest: StateFlow<ChildPinRequest?> = _pinRequest.asStateFlow()

    private val _isChoosingAllowanceDuration = MutableStateFlow(false)
    val isChoosingAllowanceDuration: StateFlow<Boolean> = _isChoosingAllowanceDuration.asStateFlow()

    /** Reloaded on request and every 30 seconds, only while the screen is visible; null if loading failed. */
    private val overview: Flow<ChildOverview?> = combine(refreshRequests, ticker()) { _, _ -> }.map {
        try {
            getOverview()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Loading the overview failed", e)
            null
        } finally {
            isRetrying.value = false
        }
    }

    private val rewards: Flow<Triple<TaskStreak, Int, Boolean>> = combine(
        observeTaskStreak(),
        observeRewardBalance(),
        observeTaskList(),
    ) { streak, balance, list -> Triple(streak, balance, list.items.isNotEmpty()) }

    private val content: Flow<ChildHomeUiState> = combine(
        overview,
        observeTodayTasks(),
        observeReleasePinConfigured(),
        observeSpecialAllowanceEnd(),
        rewards,
    ) { overview, tasks, releaseConfigured, allowanceEnd, (streak, balance, hasTasks) ->
        if (overview == null) {
            return@combine ChildHomeUiState(isLoading = false, loadFailed = true, tasks = tasks, rewardBalanceMinutes = balance, streak = streak, hasTasks = hasTasks)
        }
        val now = clock.currentTimeMillis()
        val modes = overview.activeModes.map { active ->
            ChildModeUi(
                mode = active.mode,
                endsAtMillis = active.remainingMillis?.let { now + it },
                scheduledEndMinuteOfDay = active.scheduledEndMinuteOfDay,
            )
        }
        val allowanceActive = allowanceEnd != null && allowanceEnd > now
        ChildHomeUiState(
            isLoading = false,
            // A special allowance lifts every mode but punishment.
            modes = if (allowanceActive) modes.filter { it.mode == QuickMode.PUNISHMENT } else modes,
            isDeviceLocked = modes.any { it.mode == QuickMode.PUNISHMENT } || (!allowanceActive && modes.any { it.mode == QuickMode.BEDTIME }),
            restrictedApps = overview.restrictedApps,
            blockedApps = overview.blockedApps,
            openRequiredTasks = overview.blockedApps
                .mapNotNull { ((it.decision as? AccessDecision.Blocked)?.reason as? BlockReason.TasksOpen)?.openCount }
                .maxOrNull() ?: 0,
            tasks = tasks,
            canRequestSpecialAllowance = releaseConfigured && !allowanceActive,
            specialAllowanceEndsAtMillis = allowanceEnd.takeIf { allowanceActive },
            streak = streak,
            rewardBalanceMinutes = balance,
            hasTasks = hasTasks,
        )
    }

    val uiState: StateFlow<ChildHomeUiState> = combine(
        content,
        busyTaskIds,
        isRedeeming,
        isRetrying,
    ) { state, busy, redeeming, retrying ->
        state.copy(busyTaskIds = busy, isRedeeming = redeeming, isRetrying = retrying)
    }.stateIn(viewModelScope, WhileUiSubscribed, ChildHomeUiState())

    fun retry() {
        if (isRetrying.value) return
        isRetrying.value = true
        refreshRequests.value++
    }

    /** The child reports [task] as done; it stays open until a parent confirms it. */
    fun reportTaskDone(task: TaskDayStatus) {
        val id = task.task.id
        if (id in busyTaskIds.value) return
        busyTaskIds.update { it + id }
        viewModelScope.launch {
            try {
                requestTaskDone(id)
                messages.show(R.string.child_task_reported_message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Reporting a task failed", e)
                messages.show(R.string.child_action_failed)
            } finally {
                busyTaskIds.update { it - id }
            }
        }
    }

    /** Redeems earned minutes; every daily limit is raised by them for today. */
    fun redeem(minutes: Int) {
        if (isRedeeming.value) return
        isRedeeming.value = true
        viewModelScope.launch {
            try {
                if (redeemReward(minutes)) {
                    refreshRequests.value++
                    messages.show(R.string.child_reward_redeemed_message, minutes)
                } else {
                    messages.show(R.string.block_reward_failed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Redeeming failed", e)
                messages.show(R.string.child_action_failed)
            } finally {
                isRedeeming.value = false
            }
        }
    }

    /** A parent next to the child confirms [task] right away with the parent PIN. */
    fun requestTaskConfirmation(task: TaskDayStatus) {
        openPin { scope ->
            ChildPinRequest.ConfirmTask(
                task = task,
                controller = pinControllerFactory.createParentConfirmation(scope) { pin -> confirmTaskWithPin(task.task.id, pin) },
            )
        }
    }

    fun startSpecialAllowance() {
        _isChoosingAllowanceDuration.value = true
    }

    fun cancelSpecialAllowance() {
        _isChoosingAllowanceDuration.value = false
    }

    /** Step two: the release PIN for the chosen duration. */
    fun chooseAllowanceDuration(durationMillis: Long) {
        _isChoosingAllowanceDuration.value = false
        openPin { scope ->
            ChildPinRequest.SpecialAllowance(
                durationMillis = durationMillis,
                controller = pinControllerFactory.createRelease(scope) { pin -> redeemSpecialAllowance(pin, durationMillis) },
            )
        }
    }

    /** The PIN was accepted and the action is done. */
    fun onPinAccepted() {
        closePin()
        refreshRequests.value++
    }

    fun closePin() {
        pinScope?.cancel()
        pinScope = null
        _pinRequest.value = null
    }

    override fun onCleared() {
        pinScope?.cancel()
    }

    private fun openPin(create: (CoroutineScope) -> ChildPinRequest) {
        closePin()
        val scope = viewModelScope + SupervisorJob()
        pinScope = scope
        _pinRequest.value = create(scope)
    }

    private fun ticker(): Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            delay(REFRESH_MILLIS)
        }
    }

    private companion object {
        const val TAG = "ChildHome"
        const val REFRESH_MILLIS = 30_000L
    }
}
