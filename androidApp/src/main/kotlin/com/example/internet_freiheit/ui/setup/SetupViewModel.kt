package com.example.internet_freiheit.ui.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.internet_freiheit.data.system.GuardStateStore
import com.example.internet_freiheit.domain.model.ProtectionStatus
import com.example.internet_freiheit.domain.repository.EnforcementController
import com.example.internet_freiheit.domain.repository.ProtectionSettingsRepository
import com.example.internet_freiheit.domain.repository.ProtectionStatusRepository
import com.example.internet_freiheit.domain.usecase.AllowSystemScreenVisitUseCase
import com.example.internet_freiheit.domain.usecase.ObservePinConfiguredUseCase
import com.example.internet_freiheit.ui.permissions.ProtectionItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SetupUiState(
    val isLoading: Boolean = true,
    val step: SetupStep = SetupStep.Welcome,
    val status: ProtectionStatus? = null,
    /** Optional items that are still missing; listed on the summary. */
    val missingOptional: List<ProtectionItem> = emptyList(),
    val isCompleted: Boolean = false,
    /** Stored PIN or settings were unreadable and reset; explained on the welcome step. */
    val protectedDataWasReset: Boolean = false,
) {
    /** 1-based number of the current step. */
    val stepNumber: Int
        get() = SetupFlow.stepNumber(step)

    val canGoBack: Boolean
        get() = SetupFlow.previous(step) != null

    val canFinish: Boolean
        get() = status != null && SetupFlow.canFinish(status)
}

@HiltViewModel
class SetupViewModel @Inject constructor(
    private val observePinConfigured: ObservePinConfiguredUseCase,
    private val statusRepository: ProtectionStatusRepository,
    private val settingsRepository: ProtectionSettingsRepository,
    private val allowSystemScreenVisit: AllowSystemScreenVisitUseCase,
    private val enforcement: EnforcementController,
    private val guardState: GuardStateStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SetupUiState())
    val uiState: StateFlow<SetupUiState> = _uiState.asStateFlow()
    private var refreshJob: Job? = null

    init {
        viewModelScope.launch {
            val status = statusRepository.fetchStatus()
            _uiState.value = SetupUiState(
                isLoading = false,
                step = SetupFlow.initialStep(observePinConfigured().first(), status),
                status = status,
                missingOptional = SetupFlow.missingOptional(status),
                protectedDataWasReset = guardState.protectedDataResetNotice,
            )
        }
    }

    /** Re-reads the permissions, e.g. after returning from a system screen. */
    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val status = statusRepository.fetchStatus()
            _uiState.update { it.copy(status = status, missingOptional = SetupFlow.missingOptional(status)) }
        }
    }

    fun onOpeningSystemScreen() = allowSystemScreenVisit()

    /** Moves on; a required permission must be granted first. */
    fun next() {
        _uiState.update { state ->
            val status = state.status ?: return@update state
            SetupFlow.next(state.step, status)?.let { state.copy(step = it) } ?: state
        }
    }

    fun back() {
        _uiState.update { state -> SetupFlow.previous(state.step)?.let { state.copy(step = it) } ?: state }
    }

    fun finish() {
        if (!_uiState.value.canFinish) return
        viewModelScope.launch {
            settingsRepository.update { it.copy(setupCompleted = true) }
            guardState.protectedDataResetNotice = false
            enforcement.refresh()
            _uiState.update { it.copy(isCompleted = true) }
        }
    }
}
