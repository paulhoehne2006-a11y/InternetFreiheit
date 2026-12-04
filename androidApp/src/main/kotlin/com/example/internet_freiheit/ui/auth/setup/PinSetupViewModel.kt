package com.example.internet_freiheit.ui.auth.setup

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.internet_freiheit.domain.model.PinVerificationResult
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.domain.security.PinPolicy
import com.example.internet_freiheit.domain.usecase.AuthorizePinChangeUseCase
import com.example.internet_freiheit.domain.usecase.CompletePinResetUseCase
import com.example.internet_freiheit.domain.usecase.SetupParentPinUseCase
import com.example.internet_freiheit.ui.navigation.AppRoute
import com.example.internet_freiheit.ui.navigation.PinSetupMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class PinSetupStep { CURRENT, ENTER, CONFIRM, RECOVERY_CODE }

sealed interface PinSetupError {
    data object Mismatch : PinSetupError

    data object SaveFailed : PinSetupError

    /** Easily guessed PIN such as 1111 or 1234. */
    data object TooSimple : PinSetupError

    data class WrongCurrentPin(val attemptsBeforeLockout: Int) : PinSetupError

    data class LockedOut(val remainingMillis: Long) : PinSetupError

    /** The current PIN is disabled after too many wrong attempts; a reset needs the recovery code. */
    data object PinDisabled : PinSetupError

    /** The 10-minute window after entering the current PIN or recovery code ran out. */
    data object AuthorizationExpired : PinSetupError
}

data class PinSetupUiState(
    val mode: PinSetupMode,
    val step: PinSetupStep,
    val enteredDigits: Int = 0,
    val isBusy: Boolean = false,
    val error: PinSetupError? = null,
    val errorEventId: Long = 0L,
    val recoveryCode: String? = null,
    val recoveryCodeAcknowledged: Boolean = false,
    val isCompleted: Boolean = false,
    val isAborted: Boolean = false,
) {
    val isResetExpired: Boolean
        get() = mode == PinSetupMode.RESET && error == PinSetupError.AuthorizationExpired

    val acceptsInput: Boolean
        get() = !isBusy && step != PinSetupStep.RECOVERY_CODE && !isResetExpired
}

@HiltViewModel
class PinSetupViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val setupParentPin: SetupParentPinUseCase,
    private val authorizePinChange: AuthorizePinChangeUseCase,
    private val completePinReset: CompletePinResetUseCase,
    private val session: ParentSessionRepository,
) : ViewModel() {

    private val mode: PinSetupMode = savedStateHandle.toRoute<AppRoute.PinSetup>().setupMode

    private val _uiState: MutableStateFlow<PinSetupUiState>
    val uiState: StateFlow<PinSetupUiState>

    private var firstPin: String = ""
    private var input: String = ""

    init {
        val restoredCode = savedStateHandle.get<String>(KEY_RECOVERY_CODE)
        val restoredStep = savedStateHandle.get<String>(KEY_STEP)
            ?.let { runCatching { PinSetupStep.valueOf(it) }.getOrNull() }
        val showingRestoredCode = restoredStep == PinSetupStep.RECOVERY_CODE && restoredCode != null
        val initialStep = when {
            showingRestoredCode -> PinSetupStep.RECOVERY_CODE
            mode == PinSetupMode.CHANGE -> PinSetupStep.CURRENT
            else -> PinSetupStep.ENTER
        }
        if (showingRestoredCode) {
            session.allowLeavingApp(RECOVERY_LEAVE_GRACE_MILLIS)
        }
        _uiState = MutableStateFlow(
            PinSetupUiState(
                mode = mode,
                step = initialStep,
                recoveryCode = if (showingRestoredCode) restoredCode else null,
            ),
        )
        uiState = _uiState.asStateFlow()
    }

    fun onDigit(digit: Char) {
        if (!_uiState.value.acceptsInput || input.length >= PinPolicy.PIN_LENGTH) return
        input += digit
        _uiState.update { it.copy(enteredDigits = input.length, error = null) }
        if (input.length == PinPolicy.PIN_LENGTH) onPinCompleted()
    }

    fun onBackspace() {
        if (!_uiState.value.acceptsInput || input.isEmpty()) return
        input = input.dropLast(1)
        _uiState.update { it.copy(enteredDigits = input.length) }
    }

    fun onRecoveryCodeAcknowledgedChange(acknowledged: Boolean) {
        _uiState.update { it.copy(recoveryCodeAcknowledged = acknowledged) }
    }

    /** Refreshes the leave-app grace window while the parent switches apps to save the recovery code. */
    fun onAllowLeavingForRecoveryCode() {
        if (_uiState.value.step == PinSetupStep.RECOVERY_CODE && !_uiState.value.isCompleted) {
            session.allowLeavingApp(RECOVERY_LEAVE_GRACE_MILLIS)
        }
    }

    fun onFinish() {
        if (_uiState.value.recoveryCodeAcknowledged) {
            savedStateHandle.remove<String>(KEY_STEP)
            savedStateHandle.remove<String>(KEY_RECOVERY_CODE)
            // End the recovery-code leave grace window once the code has been confirmed.
            session.allowLeavingApp(-1L)
            _uiState.update { it.copy(isCompleted = true, recoveryCode = null) }
        }
    }

    fun onCancel() {
        val state = _uiState.value
        val canLeave = mode == PinSetupMode.CHANGE || state.error == PinSetupError.AuthorizationExpired
        if (canLeave && state.step != PinSetupStep.RECOVERY_CODE) {
            _uiState.update { it.copy(isAborted = true) }
        }
    }

    private fun onPinCompleted() {
        when (_uiState.value.step) {
            PinSetupStep.CURRENT -> verifyCurrentPin(input)
            PinSetupStep.ENTER -> if (PinPolicy.isTrivialPin(input)) {
                restartWithError(PinSetupError.TooSimple)
            } else {
                firstPin = input
                input = ""
                _uiState.update { it.copy(step = PinSetupStep.CONFIRM, enteredDigits = 0) }
            }
            PinSetupStep.CONFIRM -> if (input == firstPin) save(input) else restartWithError(PinSetupError.Mismatch)
            PinSetupStep.RECOVERY_CODE -> Unit
        }
    }

    private fun verifyCurrentPin(pin: String) {
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val result = authorizePinChange(pin)
            input = ""
            when (result) {
                PinVerificationResult.Success -> _uiState.update {
                    it.copy(isBusy = false, step = PinSetupStep.ENTER, enteredDigits = 0)
                }
                is PinVerificationResult.Invalid -> failCurrent(PinSetupError.WrongCurrentPin(result.attemptsBeforeLockout))
                is PinVerificationResult.LockedOut -> failCurrent(PinSetupError.LockedOut(result.remainingMillis))
                PinVerificationResult.Disabled -> failCurrent(PinSetupError.PinDisabled)
            }
        }
    }

    private fun failCurrent(error: PinSetupError) {
        _uiState.update {
            it.copy(isBusy = false, enteredDigits = 0, error = error, errorEventId = it.errorEventId + 1)
        }
    }

    private fun save(pin: String) {
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            try {
                val recoveryCode = if (mode == PinSetupMode.INITIAL) setupParentPin(pin) else completePinReset(pin)
                firstPin = ""
                input = ""
                savedStateHandle[KEY_STEP] = PinSetupStep.RECOVERY_CODE.name
                savedStateHandle[KEY_RECOVERY_CODE] = recoveryCode.formatted
                session.allowLeavingApp(RECOVERY_LEAVE_GRACE_MILLIS)
                _uiState.update {
                    it.copy(
                        step = PinSetupStep.RECOVERY_CODE,
                        enteredDigits = 0,
                        isBusy = false,
                        recoveryCode = recoveryCode.formatted,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalStateException) {
                when (mode) {
                    // A PIN exists already (e.g. set up in another window): nothing left to do here.
                    PinSetupMode.INITIAL -> _uiState.update { it.copy(isBusy = false, isAborted = true) }
                    // The authorization ran out: ask for the current PIN again instead of leaving silently.
                    PinSetupMode.CHANGE -> {
                        restartWithError(PinSetupError.AuthorizationExpired)
                        _uiState.update { it.copy(isBusy = false, step = PinSetupStep.CURRENT) }
                    }
                    // The recovery code has to be entered again; the screen offers to start over.
                    PinSetupMode.RESET -> {
                        restartWithError(PinSetupError.AuthorizationExpired)
                        _uiState.update { it.copy(isBusy = false) }
                    }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isBusy = false) }
                restartWithError(PinSetupError.SaveFailed)
            }
        }
    }

    private fun restartWithError(error: PinSetupError) {
        firstPin = ""
        input = ""
        _uiState.update {
            it.copy(
                step = PinSetupStep.ENTER,
                enteredDigits = 0,
                error = error,
                errorEventId = it.errorEventId + 1,
            )
        }
    }

    private companion object {
        const val KEY_STEP = "pin_setup_step"
        const val KEY_RECOVERY_CODE = "pin_setup_recovery_code"
        const val RECOVERY_LEAVE_GRACE_MILLIS = 5 * 60_000L
    }
}
