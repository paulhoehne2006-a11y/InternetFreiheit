package com.example.internet_freiheit.ui.parent.protection

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.AuthenticatorSetup
import com.example.internet_freiheit.domain.model.ProtectionSettings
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
import com.example.internet_freiheit.ui.common.UiMessageQueue
import com.example.internet_freiheit.ui.common.WhileUiSubscribed
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProtectionUiState(
    val status: ProtectionStatus? = null,
    val releaseMethod: ReleaseMethod = ReleaseMethod.NONE,
    val breakReminderEnabled: Boolean = false,
    val holidayMode: Boolean = false,
    val categoryDailyLimitsMinutes: Map<AppCategory, Int> = emptyMap(),
    val breakUseMinutes: Int = ProtectionSettings.DEFAULT_BREAK_USE_MINUTES,
    val breakDurationMinutes: Int = ProtectionSettings.DEFAULT_BREAK_DURATION_MINUTES,
)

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

    val messages = UiMessageQueue()

    private val _status = MutableStateFlow<ProtectionStatus?>(null)
    private var refreshJob: Job? = null
    val status: StateFlow<ProtectionStatus?> = _status.asStateFlow()

    val breakReminderEnabled: StateFlow<Boolean> =
        settingsRepository.settings.map { it.breakReminderEnabled }.stateIn(viewModelScope, WhileUiSubscribed, false)

    val categoryDailyLimitsMinutes: StateFlow<Map<AppCategory, Int>> =
        settingsRepository.settings.map { it.categoryDailyLimitsMinutes }.stateIn(viewModelScope, WhileUiSubscribed, emptyMap())

    val releaseMethod: StateFlow<ReleaseMethod> =
        observeReleaseMethod().stateIn(viewModelScope, WhileUiSubscribed, ReleaseMethod.NONE)

    val uiState: StateFlow<ProtectionUiState> = combine(
        _status,
        releaseMethod,
        settingsRepository.settings,
    ) { currentStatus, method, settings ->
        ProtectionUiState(
            status = currentStatus,
            releaseMethod = method,
            breakReminderEnabled = settings.breakReminderEnabled,
            holidayMode = settings.holidayMode,
            categoryDailyLimitsMinutes = settings.categoryDailyLimitsMinutes,
            breakUseMinutes = settings.breakUseMinutes,
            breakDurationMinutes = settings.breakDurationMinutes,
        )
    }.stateIn(viewModelScope, WhileUiSubscribed, ProtectionUiState())

    fun setBreakReminder(enabled: Boolean) {
        viewModelScope.launch {
            try {
                settingsRepository.update { it.copy(breakReminderEnabled = enabled) }
                enforcement.refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Updating break reminder failed", e)
                messages.show(R.string.action_failed_message)
            }
        }
    }

    fun setBreakPolicy(useMinutes: Int, breakMinutes: Int) {
        viewModelScope.launch {
            try {
                settingsRepository.setBreakPolicy(useMinutes, breakMinutes)
                enforcement.refresh()
                messages.show(R.string.protection_break_policy_saved, useMinutes, breakMinutes)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Updating break policy ($useMinutes / $breakMinutes) failed", e)
                messages.show(R.string.action_failed_message)
            }
        }
    }

    fun setCategoryDailyLimit(category: AppCategory, minutes: Int?) {
        viewModelScope.launch {
            try {
                settingsRepository.setCategoryDailyLimit(category, minutes)
                enforcement.refresh()
                if (minutes != null && minutes > 0) {
                    messages.show(R.string.protection_category_budget_saved, minutes)
                } else {
                    messages.show(R.string.protection_category_budget_cleared)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Updating category daily limit for $category failed", e)
                messages.show(R.string.action_failed_message)
            }
        }
    }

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
            try {
                val enabled = enableReleaseAuthenticator(AuthenticatorSetup(key = dialog.key, uri = dialog.uri), code)
                _authenticatorDialog.value = if (enabled) null else dialog.copy(isSaving = false, wrongCode = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Enabling release authenticator failed", e)
                _authenticatorDialog.value = dialog.copy(isSaving = false)
                messages.show(R.string.action_failed_message)
            }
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
            try {
                _releasePinDialog.value = if (setReleasePin(pin)) {
                    null
                } else {
                    dialog.copy(isSaving = false, error = ReleasePinError.SAME_AS_PARENT_PIN)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Saving release PIN failed", e)
                _releasePinDialog.value = dialog.copy(isSaving = false)
                messages.show(R.string.action_failed_message)
            }
        }
    }

    fun removeReleasePin() {
        viewModelScope.launch {
            try {
                removeReleasePin.invoke()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Removing release PIN failed", e)
                messages.show(R.string.action_failed_message)
            }
        }
    }

    fun refresh() {
        enforcement.refresh()
        // The VPN service reports its lockdown state asynchronously after being (re)started.
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _status.value = statusRepository.fetchStatus()
            delay(VPN_STATE_SETTLE_MILLIS)
            _status.value = statusRepository.fetchStatus()
        }
    }

    fun onOpeningSystemScreen() = allowSystemScreenVisit()

    private companion object {
        const val TAG = "Protection"
        const val VPN_STATE_SETTLE_MILLIS = 1_500L
    }
}

enum class ReleasePinError { MISMATCH, SAME_AS_PARENT_PIN, TOO_SIMPLE }

data class ReleasePinDialogState(
    val isSaving: Boolean = false,
    val error: ReleasePinError? = null,
)
