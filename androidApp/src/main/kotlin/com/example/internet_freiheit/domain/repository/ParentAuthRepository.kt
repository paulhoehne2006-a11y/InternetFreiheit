package com.example.internet_freiheit.domain.repository

import com.example.internet_freiheit.domain.model.AuthenticatorSetup
import com.example.internet_freiheit.domain.model.PinVerificationResult
import com.example.internet_freiheit.domain.model.RecoveryCode
import com.example.internet_freiheit.domain.model.ReleaseMethod
import kotlinx.coroutines.flow.Flow

interface ParentAuthRepository {
    fun observePinConfigured(): Flow<Boolean>

    /** Remaining lockout in milliseconds, 0 if none is active. */
    suspend fun lockoutRemainingMillis(): Long

    /** The parent PIN is disabled after too many wrong attempts; only the recovery code opens. */
    suspend fun isPinDisabled(): Boolean

    /** Stores the first parent PIN and returns the newly generated recovery code. Fails if a PIN exists. */
    suspend fun setupInitialPin(pin: String): RecoveryCode

    suspend fun verifyPin(pin: String): PinVerificationResult

    /** On success, authorizes a single [completePinReset] for a short time. */
    suspend fun verifyRecoveryCode(code: String): PinVerificationResult

    /** Verifies the current PIN; on success authorizes a single [completePinReset] for a short time. */
    suspend fun authorizePinChange(currentPin: String): PinVerificationResult

    /** Replaces the PIN after a successful authorization and returns a fresh recovery code. */
    suspend fun completePinReset(newPin: String): RecoveryCode

    fun observeReleaseMethod(): Flow<ReleaseMethod>

    /** Sets or replaces the release PIN (dropping an authenticator); returns false if it equals the parent PIN. */
    suspend fun setReleasePin(pin: String): Boolean

    /** A new, not yet stored authenticator secret. */
    fun createReleaseAuthenticator(): AuthenticatorSetup

    /**
     * Stores [setup] as release method (dropping a release PIN) once [code] proves the authenticator
     * app was set up correctly; returns false if the code is wrong.
     */
    suspend fun enableReleaseAuthenticator(setup: AuthenticatorSetup, code: String): Boolean

    /** Removes the release PIN and the authenticator. */
    suspend fun removeRelease()

    /** Checks a release PIN or authenticator code, whichever is configured. */
    suspend fun verifyReleasePin(pin: String): PinVerificationResult

    /** Remaining lockout of the release PIN in milliseconds, 0 if none is active. */
    suspend fun releaseLockoutRemainingMillis(): Long

    /** The release PIN or code is disabled after too many wrong attempts, until the parents log in. */
    suspend fun isReleaseDisabled(): Boolean
}
