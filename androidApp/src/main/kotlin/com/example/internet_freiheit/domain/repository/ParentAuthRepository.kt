package com.example.internet_freiheit.domain.repository

import com.example.internet_freiheit.domain.model.PinVerificationResult
import com.example.internet_freiheit.domain.model.RecoveryCode
import kotlinx.coroutines.flow.Flow

interface ParentAuthRepository {
    fun observePinConfigured(): Flow<Boolean>

    /** Remaining lockout in milliseconds, 0 if none is active. */
    suspend fun lockoutRemainingMillis(): Long

    /** Stores the first parent PIN and returns the newly generated recovery code. Fails if a PIN exists. */
    suspend fun setupInitialPin(pin: String): RecoveryCode

    suspend fun verifyPin(pin: String): PinVerificationResult

    /** On success, authorizes a single [completePinReset] for a short time. */
    suspend fun verifyRecoveryCode(code: String): PinVerificationResult

    /** Verifies the current PIN; on success authorizes a single [completePinReset] for a short time. */
    suspend fun authorizePinChange(currentPin: String): PinVerificationResult

    /** Replaces the PIN after a successful authorization and returns a fresh recovery code. */
    suspend fun completePinReset(newPin: String): RecoveryCode

    fun observeReleasePinConfigured(): Flow<Boolean>

    /** Sets or replaces the release PIN; returns false if it equals the parent PIN. */
    suspend fun setReleasePin(pin: String): Boolean

    suspend fun removeReleasePin()

    suspend fun verifyReleasePin(pin: String): PinVerificationResult

    /** Remaining lockout of the release PIN in milliseconds, 0 if none is active. */
    suspend fun releaseLockoutRemainingMillis(): Long
}
