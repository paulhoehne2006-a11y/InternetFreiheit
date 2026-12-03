package com.example.internet_freiheit.ui.child

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.usecase.AppTodayStatus
import com.example.internet_freiheit.domain.usecase.GetChildOverviewUseCase
import com.example.internet_freiheit.ui.common.WhileUiSubscribed
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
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
)

@HiltViewModel
class ChildHomeViewModel @Inject constructor(
    getOverview: GetChildOverviewUseCase,
    clock: ClockSource,
) : ViewModel() {

    /** Refreshed while visible only; the flow stops shortly after the screen is left. */
    val uiState: StateFlow<ChildHomeUiState> = flow {
        while (true) {
            val overview = getOverview()
            val now = clock.currentTimeMillis()
            val modes = overview.activeModes.map { active ->
                ChildModeUi(
                    mode = active.mode,
                    endsAtMillis = active.remainingMillis?.let { now + it },
                    scheduledEndMinuteOfDay = active.scheduledEndMinuteOfDay,
                )
            }
            emit(
                ChildHomeUiState(
                    isLoading = false,
                    modes = modes,
                    isDeviceLocked = modes.any { it.mode == QuickMode.BEDTIME || it.mode == QuickMode.PUNISHMENT },
                    restrictedApps = overview.restrictedApps,
                    blockedApps = overview.blockedApps,
                ),
            )
            delay(REFRESH_MILLIS)
        }
    }.stateIn(viewModelScope, WhileUiSubscribed, ChildHomeUiState())

    private companion object {
        const val REFRESH_MILLIS = 30_000L
    }
}
