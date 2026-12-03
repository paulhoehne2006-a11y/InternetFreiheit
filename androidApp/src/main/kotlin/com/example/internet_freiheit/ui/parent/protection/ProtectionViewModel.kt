package com.example.internet_freiheit.ui.parent.protection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.internet_freiheit.domain.model.AuthenticatorSetup
import com.example.internet_freiheit.domain.model.ProtectionStatus
import com.example.internet_freiheit.domain.model.ReleaseMethod
import com.example.internet_freiheit.domain.repository.EnforcementController
import com.example.internet_freiheit.domain.repository.ProtectionSettingsRepository
import com.example.internet_freiheit.domain.repository.ProtectionStatusRepository
import com.example.internet_freiheit.domain.security.PinPolicy
import com.example.internet_freiheit.domain.usecase.AllowSystemScreenVisitUseCase
import com.example.internet_freiheit.domain.usecase.CreateReleaseAuthenticatorUseCase
import com.example.internet_freiheit.domain.usecase.EnableReleaseAuthenticatorUseCase
import com.example.internet_freiheit.domain.usecase.ObserveReleaseMethodUseCase
import com.example.internet_freiheit.domain.usecase.RemoveReleasePinUseCase
import com.example.internet_freiheit.domain.usecase.SetReleasePinUseCase
import com.example.internet_freiheit.ui.common.WhileUiSubscribed
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProtectionViewModel @Inject constructor(
    private val statusRepository: ProtectionStatusRepository,
    private val allowSystemScreenVisit: AllowSystemScreenVisitUseCase,
    private val enforcement: EnforcementController,
    observeReleaseMethod: ObserveReleaseMethodUseCase,
    private val setReleasePin: SetReleasePinUseCase,
    private val removeReleasePin: RemoveReleasePinUseCase,
    private val createReleaseAuthenticator: CreateReleaseAuthenticatorUseCase,
    private val enableReleaseAuthenticator: EnableReleaseAuthenticatorUseCase,
    private val settingsRepository: ProtectionSettingsRepository,
) : ViewModel() {

    val breakReminderEnabled: StateFlow<Boolean> =
        settingsRepository.settings.map { it.breakReminderEnabled }.stateIn(viewModelScope, WhileUiSubscribed, false)

    fun setBreakReminder(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(breakReminderEnabled = enabled) }
            enforcement.refresh()
        }
    }

    val releaseMethod: StateFlow<ReleaseMethod> =
        observeReleaseMethod().stateIn(viewModelScope, WhileUiSubscribed, ReleaseMethod.NONE)

    private val _authenticatorDialog = MutableStateFlow<AuthenticatorSetupDialogState?>(null)
    val authenticatorDialog: StateFlow<AuthenticatorSetupDialogState?> = _authenticatorDialog.asStateFlow()

    fun openAuthenticatorSetup() {
        val setup = createReleaseAuthenticator()
        _authenticatorDialog.value = AuthenticatorSetupDialogState(key = setup.key, formattedKey = setup.formattedKey, uri = setup.uri)
    }

    fun closeAuthenticatorSetup() {
        _authenticatorDialog.value = null
    }

    fun confirmAuthenticator(code: String) {
        val dialog = _authenticatorDialog.value ?: return
        if (dialog.isSaving) return
        _authenticatorDialog.value = dialog.copy(isSaving = true, wrongCode = false)
        viewModelScope.launch {
            val enabled = enableReleaseAuthenticator(AuthenticatorSetup(key = dialog.key, uri = dialog.uri), code)
            _authenticatorDialog.value = if (enabled) null else dialog.copy(isSaving = false, wrongCode = true)
        }
    }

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
            PinPolicy.isTrivialPin(pin) -> {
                _releasePinDialog.value = dialog.copy(error = ReleasePinError.TOO_SIMPLE)
                return
            }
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

enum class ReleasePinError { MISMATCH, SAME_AS_PARENT_PIN, TOO_SIMPLE }

data class ReleasePinDialogState(
    val isSaving: Boolean = false,
    val error: ReleasePinError? = null,
)
