package com.example.internet_freiheit.ui.parent.protection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.internet_freiheit.domain.model.ProtectionStatus
import com.example.internet_freiheit.domain.repository.EnforcementController
import com.example.internet_freiheit.domain.repository.ProtectionStatusRepository
import com.example.internet_freiheit.domain.security.PinPolicy
import com.example.internet_freiheit.domain.usecase.AllowSystemScreenVisitUseCase
import com.example.internet_freiheit.domain.usecase.ObserveReleasePinConfiguredUseCase
import com.example.internet_freiheit.domain.usecase.RemoveReleasePinUseCase
import com.example.internet_freiheit.domain.usecase.SetReleasePinUseCase
import com.example.internet_freiheit.ui.common.WhileUiSubscribed
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProtectionViewModel @Inject constructor(
    private val statusRepository: ProtectionStatusRepository,
    private val allowSystemScreenVisit: AllowSystemScreenVisitUseCase,
    private val enforcement: EnforcementController,
    observeReleasePinConfigured: ObserveReleasePinConfiguredUseCase,
    private val setReleasePin: SetReleasePinUseCase,
    private val removeReleasePin: RemoveReleasePinUseCase,
) : ViewModel() {

    val isReleasePinConfigured: StateFlow<Boolean> =
        observeReleasePinConfigured().stateIn(viewModelScope, WhileUiSubscribed, false)

    private val _releasePinDialog = MutableStateFlow<ReleasePinDialogState?>(null)
    val releasePinDialog: StateFlow<ReleasePinDialogState?> = _releasePinDialog.asStateFlow()

    fun openReleasePinDialog() {
        _releasePinDialog.value = ReleasePinDialogState()
    }

    fun closeReleasePinDialog() {
        _releasePinDialog.value = null
    }

    fun saveReleasePin(pin: String, repeated: String) {
        val dialog = _releasePinDialog.value ?: return
        if (dialog.isSaving) return
        when {
            !PinPolicy.isValidPin(pin) -> return
            pin != repeated -> {
                _releasePinDialog.value = dialog.copy(error = ReleasePinError.MISMATCH)
                return
            }
        }
        _releasePinDialog.value = dialog.copy(isSaving = true, error = null)
        viewModelScope.launch {
            _releasePinDialog.value = if (setReleasePin(pin)) {
                null
            } else {
                dialog.copy(isSaving = false, error = ReleasePinError.SAME_AS_PARENT_PIN)
            }
        }
    }

    fun removeReleasePin() {
        viewModelScope.launch { removeReleasePin.invoke() }
    }

    private val _status = MutableStateFlow<ProtectionStatus?>(null)
    private var refreshJob: Job? = null
    val status: StateFlow<ProtectionStatus?> = _status.asStateFlow()

    fun refresh() {
        _status.value = statusRepository.currentStatus()
        enforcement.refresh()
        // The VPN service reports its lockdown state asynchronously after being (re)started.
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            delay(VPN_STATE_SETTLE_MILLIS)
            _status.value = statusRepository.currentStatus()
        }
    }

    fun onOpeningSystemScreen() = allowSystemScreenVisit()

    private companion object {
        const val VPN_STATE_SETTLE_MILLIS = 1_500L
    }
}

enum class ReleasePinError { MISMATCH, SAME_AS_PARENT_PIN }

data class ReleasePinDialogState(
    val isSaving: Boolean = false,
    val error: ReleasePinError? = null,
)
