package com.example.internet_freiheit.domain.usecase

import com.example.internet_freiheit.domain.model.AuthenticatorSetup
import com.example.internet_freiheit.domain.model.PinVerificationResult
import com.example.internet_freiheit.domain.model.ReleaseMethod
import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.repository.EnforcementController
import com.example.internet_freiheit.domain.repository.ParentAuthRepository
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.domain.security.PinPolicy
import com.example.internet_freiheit.domain.time.ClockSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** True while a release PIN or authenticator is set up, i.e. the child can redeem a special allowance. */
class ObserveReleasePinConfiguredUseCase @Inject constructor(
    private val auth: ParentAuthRepository,
) {
    operator fun invoke(): Flow<Boolean> = auth.observeReleaseMethod().map { it != ReleaseMethod.NONE }.distinctUntilChanged()
}

class ObserveReleaseMethodUseCase @Inject constructor(
    private val auth: ParentAuthRepository,
) {
    operator fun invoke(): Flow<ReleaseMethod> = auth.observeReleaseMethod()
}

/** A fresh authenticator secret to show as QR code; nothing is stored yet. */
class CreateReleaseAuthenticatorUseCase @Inject constructor(
    private val auth: ParentAuthRepository,
) {
    operator fun invoke(): AuthenticatorSetup = auth.createReleaseAuthenticator()
}

/** Activates [AuthenticatorSetup] once the parent typed a matching code; false if the code is wrong. */
class EnableReleaseAuthenticatorUseCase @Inject constructor(
    private val auth: ParentAuthRepository,
    private val enforcement: EnforcementController,
) {
    suspend operator fun invoke(setup: AuthenticatorSetup, code: String): Boolean =
        auth.enableReleaseAuthenticator(setup, code.filter(Char::isDigit)).also { if (it) enforcement.refresh() }
}

class SetReleasePinUseCase @Inject constructor(
    private val auth: ParentAuthRepository,
) {
    /** Returns false if [pin] equals the parent PIN; nothing is changed then. */
    suspend operator fun invoke(pin: String): Boolean {
        require(PinPolicy.isAcceptableNewPin(pin)) { "PIN must consist of ${PinPolicy.PIN_LENGTH} digits and not be trivial" }
        return auth.setReleasePin(pin)
    }
}

class RemoveReleasePinUseCase @Inject constructor(
    private val auth: ParentAuthRepository,
) {
    suspend operator fun invoke() = auth.removeRelease()
}

class GetReleasePinLockoutUseCase @Inject constructor(
    private val auth: ParentAuthRepository,
) {
    suspend operator fun invoke(): Long = auth.releaseLockoutRemainingMillis()

    suspend fun isDisabled(): Boolean = auth.isReleaseDisabled()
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

/** Wall-clock end of the running special allowance; null while none is active. */
class ObserveSpecialAllowanceEndUseCase @Inject constructor(
    private val session: ParentSessionRepository,
    private val clock: ClockSource,
) {
    operator fun invoke(): Flow<Long?> = session.deviceAllowanceEndsAt.map { endsAtElapsed ->
        endsAtElapsed?.let { clock.currentTimeMillis() + (it - clock.elapsedRealtime()) }
    }
}
