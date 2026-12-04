package com.example.internet_freiheit.domain.usecase

import com.example.internet_freiheit.domain.model.PinVerificationResult
import com.example.internet_freiheit.domain.model.RecoveryCode
import com.example.internet_freiheit.domain.repository.ParentAuthRepository
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.domain.security.PinPolicy
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ObservePinConfiguredUseCase @Inject constructor(
    private val repository: ParentAuthRepository,
) {
    operator fun invoke(): Flow<Boolean> = repository.observePinConfigured()
}

class GetPinLockoutUseCase @Inject constructor(
    private val repository: ParentAuthRepository,
) {
    suspend operator fun invoke(): Long = repository.lockoutRemainingMillis()

    suspend fun isDisabled(): Boolean = repository.isPinDisabled()
}

class SetupParentPinUseCase @Inject constructor(
    private val repository: ParentAuthRepository,
    private val session: ParentSessionRepository,
) {
    suspend operator fun invoke(pin: String): RecoveryCode {
        require(PinPolicy.isAcceptableNewPin(pin)) { "PIN must consist of ${PinPolicy.PIN_LENGTH} digits and not be trivial" }
        return repository.setupInitialPin(pin).also { session.unlock() }
    }
}

/** Verifies the parent PIN and opens the parent session on success. */
class VerifyParentPinUseCase @Inject constructor(
    private val repository: ParentAuthRepository,
    private val session: ParentSessionRepository,
) {
    suspend operator fun invoke(pin: String): PinVerificationResult =
        repository.verifyPin(pin).also { if (it == PinVerificationResult.Success) session.unlock() }
}

class VerifyRecoveryCodeUseCase @Inject constructor(
    private val repository: ParentAuthRepository,
) {
    suspend operator fun invoke(code: String): PinVerificationResult = repository.verifyRecoveryCode(code)
}

class AuthorizePinChangeUseCase @Inject constructor(
    private val repository: ParentAuthRepository,
) {
    suspend operator fun invoke(currentPin: String): PinVerificationResult = repository.authorizePinChange(currentPin)
}

class CompletePinResetUseCase @Inject constructor(
    private val repository: ParentAuthRepository,
    private val session: ParentSessionRepository,
) {
    suspend operator fun invoke(newPin: String): RecoveryCode {
        require(PinPolicy.isAcceptableNewPin(newPin)) { "PIN must consist of ${PinPolicy.PIN_LENGTH} digits and not be trivial" }
        return repository.completePinReset(newPin).also { session.unlock() }
    }
}
