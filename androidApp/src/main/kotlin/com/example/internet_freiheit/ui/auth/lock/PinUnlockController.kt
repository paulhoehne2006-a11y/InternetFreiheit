package com.example.internet_freiheit.ui.auth.lock

import com.example.internet_freiheit.domain.model.PinVerificationResult
import com.example.internet_freiheit.domain.model.RecoveryCode
import com.example.internet_freiheit.domain.model.ReleaseMethod
import com.example.internet_freiheit.domain.security.PinPolicy
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.usecase.GetPinLockoutUseCase
import com.example.internet_freiheit.domain.usecase.GetReleasePinLockoutUseCase
import com.example.internet_freiheit.domain.usecase.ObserveReleaseMethodUseCase
import com.example.internet_freiheit.domain.usecase.VerifyParentPinUseCase
import com.example.internet_freiheit.domain.usecase.VerifyRecoveryCodeUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class LockInputMode(val length: Int) {
    PIN(PinPolicy.PIN_LENGTH),
    RECOVERY_CODE(RecoveryCode.LENGTH),

    /** Code from the parents' authenticator app, used in place of the release PIN. */
    AUTHENTICATOR(PinPolicy.AUTHENTICATOR_CODE_LENGTH),
}

sealed interface LockFeedback {
    data class WrongSecret(val attemptsBeforeLockout: Int) : LockFeedback

    data object VerificationFailed : LockFeedback

    /** The asked-for PIN is disabled after too many wrong attempts. */
    data object SecretDisabled : LockFeedback
}

/** Which secret is asked for; decides the texts of the PIN screen. */
enum class PinPurpose {
    /** Parent PIN (or recovery code) to open the parent area. */
    PARENT_AREA,

    /** Parent PIN that confirms a single action on the child's screen. */
    PARENT_CONFIRM,

    /** Release PIN for a remote special allowance. */
    RELEASE,
}

data class PinLockUiState(
    val purpose: PinPurpose = PinPurpose.PARENT_AREA,
    val mode: LockInputMode = LockInputMode.PIN,
    val enteredDigits: Int = 0,
    val isVerifying: Boolean = false,
    val feedback: LockFeedback? = null,
    val lockoutRemainingMillis: Long = 0L,
    val errorEventId: Long = 0L,
    val isUnlocked: Boolean = false,
    val isRecoveryVerified: Boolean = false,
    /** False until the input mode and lockout are known, so no early digit is checked in the wrong mode. */
    val isReady: Boolean = false,
    /** The PIN (or release code) is disabled; only the recovery code, if offered, still works. */
    val isSecretDisabled: Boolean = false,
) {
    val isLockedOut: Boolean
        get() = lockoutRemainingMillis > 0L

    val isInputDisabled: Boolean
        get() = isSecretDisabled && mode != LockInputMode.RECOVERY_CODE

    val acceptsInput: Boolean
        get() = isReady && !isVerifying && !isLockedOut && !isUnlocked && !isRecoveryVerified && !isInputDisabled
}

/**
 * PIN / recovery code entry logic, independent of a ViewModel so it can also run inside the guard's
 * lock overlay window. All work runs in [scope]; cancel it to dispose the controller.
 *
 * @param verifyPin checks the PIN and performs the protected action on success.
 * @param verifyRecoveryCode null if the recovery code cannot be used here.
 * @param resolveMode decides the input mode before the first input, e.g. PIN or authenticator code.
 * @param isDisabled whether the PIN is disabled after too many wrong attempts.
 */
class PinUnlockController(
    private val scope: CoroutineScope,
    purpose: PinPurpose,
    private val verifyPin: suspend (String) -> PinVerificationResult,
    private val verifyRecoveryCode: (suspend (String) -> PinVerificationResult)?,
    private val getLockout: suspend () -> Long,
    private val clock: ClockSource,
    resolveMode: (suspend () -> LockInputMode)? = null,
    isDisabled: suspend () -> Boolean = { false },
) {
    private val _uiState = MutableStateFlow(PinLockUiState(purpose = purpose))
    val uiState: StateFlow<PinLockUiState> = _uiState.asStateFlow()

    private var input: String = ""
    private var countdownJob: Job? = null

    init {
        scope.launch {
            resolveMode?.let { resolve ->
                val mode = resolve()
                input = ""
                _uiState.update { it.copy(mode = mode, enteredDigits = 0) }
            }
            if (isDisabled()) onSecretDisabled()
            val remaining = getLockout()
            if (remaining > 0L) startLockoutCountdown(remaining)
            _uiState.update { it.copy(isReady = true) }
        }
    }

    fun onDigit(digit: Char) {
        val state = _uiState.value
        if (!state.acceptsInput || input.length >= state.mode.length) return
        input += digit
        _uiState.update { it.copy(enteredDigits = input.length, feedback = null) }
        if (input.length == state.mode.length) verify(state.mode)
    }

    fun onBackspace() {
        if (!_uiState.value.acceptsInput || input.isEmpty()) return
        input = input.dropLast(1)
        _uiState.update { it.copy(enteredDigits = input.length) }
    }

    fun onToggleMode() {
        if (_uiState.value.isVerifying || verifyRecoveryCode == null) return
        input = ""
        _uiState.update {
            it.copy(
                mode = if (it.mode == LockInputMode.PIN) LockInputMode.RECOVERY_CODE else LockInputMode.PIN,
                enteredDigits = 0,
                feedback = if (it.isSecretDisabled) LockFeedback.SecretDisabled else null,
            )
        }
    }

    private fun verify(mode: LockInputMode) {
        val secret = input
        _uiState.update { it.copy(isVerifying = true) }
        scope.launch {
            val result = try {
                when (mode) {
                    LockInputMode.PIN, LockInputMode.AUTHENTICATOR -> verifyPin(secret)
                    LockInputMode.RECOVERY_CODE -> verifyRecoveryCode?.invoke(secret)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            input = ""
            when (result) {
                PinVerificationResult.Success -> _uiState.update {
                    it.copy(
                        isVerifying = false,
                        enteredDigits = 0,
                        isUnlocked = mode != LockInputMode.RECOVERY_CODE,
                        isRecoveryVerified = mode == LockInputMode.RECOVERY_CODE,
                    )
                }
                is PinVerificationResult.Invalid -> failWith(LockFeedback.WrongSecret(result.attemptsBeforeLockout))
                is PinVerificationResult.LockedOut -> {
                    failWith(feedback = null)
                    startLockoutCountdown(result.remainingMillis)
                }
                PinVerificationResult.Disabled -> {
                    failWith(feedback = null)
                    onSecretDisabled()
                }
                null -> failWith(LockFeedback.VerificationFailed)
            }
        }
    }

    /** Switches straight to the recovery code where it is offered. */
    private fun onSecretDisabled() {
        input = ""
        _uiState.update {
            it.copy(
                isSecretDisabled = true,
                mode = if (verifyRecoveryCode != null) LockInputMode.RECOVERY_CODE else it.mode,
                enteredDigits = 0,
                feedback = LockFeedback.SecretDisabled,
            )
        }
    }

    private fun failWith(feedback: LockFeedback?) {
        _uiState.update {
            it.copy(
                isVerifying = false,
                enteredDigits = 0,
                feedback = feedback,
                errorEventId = it.errorEventId + 1,
            )
        }
    }

    private fun startLockoutCountdown(remainingMillis: Long) {
        countdownJob?.cancel()
        val endsAt = clock.elapsedRealtime() + remainingMillis
        countdownJob = scope.launch {
            while (true) {
                val left = (endsAt - clock.elapsedRealtime()).coerceAtLeast(0L)
                _uiState.update { it.copy(lockoutRemainingMillis = left) }
                if (left == 0L) break
                delay(COUNTDOWN_TICK_MILLIS)
            }
        }
    }

    private companion object {
        const val COUNTDOWN_TICK_MILLIS = 250L
    }
}

class PinUnlockControllerFactory @Inject constructor(
    private val verifyParentPin: VerifyParentPinUseCase,
    private val verifyRecoveryCode: VerifyRecoveryCodeUseCase,
    private val getPinLockout: GetPinLockoutUseCase,
    private val getReleasePinLockout: GetReleasePinLockoutUseCase,
    private val observeReleaseMethod: ObserveReleaseMethodUseCase,
    private val clock: ClockSource,
) {
    /** Parent PIN (or recovery code) that opens the parent session. */
    fun create(scope: CoroutineScope): PinUnlockController = PinUnlockController(
        scope = scope,
        purpose = PinPurpose.PARENT_AREA,
        verifyPin = { verifyParentPin(it) },
        verifyRecoveryCode = { verifyRecoveryCode(it) },
        getLockout = { getPinLockout() },
        clock = clock,
        isDisabled = { getPinLockout.isDisabled() },
    )

    /** Parent PIN that authorizes a single [action] without opening the parent session. */
    fun createParentConfirmation(scope: CoroutineScope, action: suspend (pin: String) -> PinVerificationResult) =
        PinUnlockController(
            scope = scope,
            purpose = PinPurpose.PARENT_CONFIRM,
            verifyPin = action,
            verifyRecoveryCode = null,
            getLockout = { getPinLockout() },
            clock = clock,
            isDisabled = { getPinLockout.isDisabled() },
        )

    /** Release PIN or authenticator code, whichever is set up, that authorizes a single [action]. */
    fun createRelease(scope: CoroutineScope, action: suspend (pin: String) -> PinVerificationResult) = PinUnlockController(
        scope = scope,
        purpose = PinPurpose.RELEASE,
        verifyPin = action,
        verifyRecoveryCode = null,
        getLockout = { getReleasePinLockout() },
        clock = clock,
        resolveMode = {
            if (observeReleaseMethod().first() == ReleaseMethod.AUTHENTICATOR) LockInputMode.AUTHENTICATOR else LockInputMode.PIN
        },
        isDisabled = { getReleasePinLockout.isDisabled() },
    )
}
