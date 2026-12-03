package com.example.internet_freiheit.domain.usecase

import com.example.internet_freiheit.domain.model.PinVerificationResult
import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.repository.EnforcementController
import com.example.internet_freiheit.domain.repository.ParentAuthRepository
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.domain.security.PinPolicy
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ObserveReleasePinConfiguredUseCase @Inject constructor(
    private val auth: ParentAuthRepository,
) {
    operator fun invoke(): Flow<Boolean> = auth.observeReleasePinConfigured()
}

class SetReleasePinUseCase @Inject constructor(
    private val auth: ParentAuthRepository,
) {
    suspend operator fun invoke(pin: String) {
        require(PinPolicy.isValidPin(pin)) { "PIN must consist of ${PinPolicy.PIN_LENGTH} digits" }
        auth.setReleasePin(pin)
    }
}

class RemoveReleasePinUseCase @Inject constructor(
    private val auth: ParentAuthRepository,
) {
    suspend operator fun invoke() = auth.removeReleasePin()
}

class GetReleasePinLockoutUseCase @Inject constructor(
    private val auth: ParentAuthRepository,
) {
    suspend operator fun invoke(): Long = auth.releaseLockoutRemainingMillis()
}

/**
 * Redeems the release PIN a parent passed on remotely: pauses every app and internet lock for
 * [durationMillis] and records it in the log.
 */
class RedeemSpecialAllowanceUseCase @Inject constructor(
    private val auth: ParentAuthRepository,
    private val session: ParentSessionRepository,
    private val tamperLog: TamperLogRepository,
    private val enforcement: EnforcementController,
) {
    suspend operator fun invoke(pin: String, durationMillis: Long): PinVerificationResult {
        require(durationMillis in ALLOWED_DURATIONS) { "Unsupported duration: $durationMillis" }
        val result = auth.verifyReleasePin(pin)
        if (result == PinVerificationResult.Success) {
            session.grantDeviceAllowance(durationMillis)
            tamperLog.log(TamperEventType.SPECIAL_ALLOWANCE_GRANTED, "${durationMillis / MINUTE} min")
            enforcement.refresh()
        }
        return result
    }

    companion object {
        private const val MINUTE = 60_000L
        val ALLOWED_DURATIONS: List<Long> = listOf(15 * MINUTE, 30 * MINUTE, 60 * MINUTE)
    }
}

/** A parent ends a running special allowance early. */
class EndSpecialAllowanceUseCase @Inject constructor(
    private val session: ParentSessionRepository,
    private val enforcement: EnforcementController,
) {
    operator fun invoke() {
        session.endDeviceAllowance()
        enforcement.refresh()
    }
}
