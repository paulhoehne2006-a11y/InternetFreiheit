package com.example.internet_freiheit.data.repository

import androidx.datastore.core.DataStore
import com.example.internet_freiheit.data.security.PinHasher
import com.example.internet_freiheit.data.security.SecurityState
import com.example.internet_freiheit.data.security.StoredLockout
import com.example.internet_freiheit.domain.model.MonotonicTimer
import com.example.internet_freiheit.domain.model.PinVerificationResult
import com.example.internet_freiheit.domain.model.RecoveryCode
import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.repository.ParentAuthRepository
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.domain.security.LockoutPolicy
import com.example.internet_freiheit.domain.time.ClockSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ParentAuthRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<SecurityState>,
    private val pinHasher: PinHasher,
    private val clock: ClockSource,
    private val tamperLog: TamperLogRepository,
) : ParentAuthRepository {

    private val mutex = Mutex()

    /** elapsedRealtime until which a PIN reset is authorized; in memory only, so a restart revokes it. */
    private var pinResetAuthorizedUntil: Long? = null

    override fun observePinConfigured(): Flow<Boolean> =
        dataStore.data.map { it.isPinConfigured }.distinctUntilChanged()

    override fun observeReleasePinConfigured(): Flow<Boolean> =
        dataStore.data.map { it.isReleasePinConfigured }.distinctUntilChanged()

    override suspend fun lockoutRemainingMillis(): Long = remainingLockout(SecretKind.PIN)

    override suspend fun releaseLockoutRemainingMillis(): Long = remainingLockout(SecretKind.RELEASE_PIN)

    private suspend fun remainingLockout(kind: SecretKind): Long = mutex.withLock {
        val state = dataStore.updateData { normalizeLockout(it, kind) }
        kind.lockout(state).timer()?.remainingMillis(clock.elapsedRealtime(), clock.bootCount()) ?: 0L
    }

    override suspend fun setReleasePin(pin: String): Boolean {
        return mutex.withLock {
            val current = dataStore.data.first()
            val parentHash = current.pinHash?.fromBase64()
            val parentSalt = current.pinSalt?.fromBase64()
            // Sharing it would reveal the parent PIN to the child.
            if (parentHash != null && parentSalt != null && pinHasher.verify(pin, parentSalt, parentHash)) return@withLock false
            val salt = pinHasher.generateSalt()
            val hash = pinHasher.hash(pin, salt)
            dataStore.updateData {
                it.copy(releasePinHash = hash.toBase64(), releasePinSalt = salt.toBase64(), releaseLockout = StoredLockout())
            }
            true
        }
    }

    override suspend fun removeReleasePin() {
        mutex.withLock {
            dataStore.updateData { it.copy(releasePinHash = null, releasePinSalt = null, releaseLockout = StoredLockout()) }
        }
    }

    override suspend fun verifyReleasePin(pin: String): PinVerificationResult =
        verifySecret(input = pin, kind = SecretKind.RELEASE_PIN)

    override suspend fun setupInitialPin(pin: String): RecoveryCode = mutex.withLock {
        check(!dataStore.data.first().isPinConfigured) { "A parent PIN is already configured" }
        storeNewCredentials(pin)
    }

    override suspend fun verifyPin(pin: String): PinVerificationResult =
        verifySecret(input = pin, kind = SecretKind.PIN)

    override suspend fun verifyRecoveryCode(code: String): PinVerificationResult {
        val result = verifySecret(input = code, kind = SecretKind.RECOVERY_CODE)
        if (result == PinVerificationResult.Success) {
            mutex.withLock { pinResetAuthorizedUntil = clock.elapsedRealtime() + PIN_RESET_WINDOW_MILLIS }
            tamperLog.log(TamperEventType.RECOVERY_CODE_USED)
        }
        return result
    }

    override suspend fun authorizePinChange(currentPin: String): PinVerificationResult {
        val result = verifySecret(input = currentPin, kind = SecretKind.PIN)
        if (result == PinVerificationResult.Success) {
            mutex.withLock { pinResetAuthorizedUntil = clock.elapsedRealtime() + PIN_RESET_WINDOW_MILLIS }
        }
        return result
    }

    override suspend fun completePinReset(newPin: String): RecoveryCode = mutex.withLock {
        val authorizedUntil = pinResetAuthorizedUntil
        check(authorizedUntil != null && clock.elapsedRealtime() <= authorizedUntil) {
            "PIN reset is not authorized"
        }
        pinResetAuthorizedUntil = null
        storeNewCredentials(newPin)
    }

    /** Must be called while holding [mutex]. */
    private suspend fun storeNewCredentials(pin: String): RecoveryCode {
        val recoveryCode = RecoveryCode(pinHasher.generateDigits(RecoveryCode.LENGTH))
        val pinSalt = pinHasher.generateSalt()
        val recoverySalt = pinHasher.generateSalt()
        val pinHash = pinHasher.hash(pin, pinSalt)
        val recoveryHash = pinHasher.hash(recoveryCode.digits, recoverySalt)
        dataStore.updateData {
            it.copy(
                pinHash = pinHash.toBase64(),
                pinSalt = pinSalt.toBase64(),
                recoveryHash = recoveryHash.toBase64(),
                recoverySalt = recoverySalt.toBase64(),
            ).withParentLockout(StoredLockout())
        }
        return recoveryCode
    }

    private suspend fun verifySecret(input: String, kind: SecretKind): PinVerificationResult {
        val events = mutableListOf<TamperEventType>()
        val result = mutex.withLock {
            var outcome: PinVerificationResult = PinVerificationResult.Invalid(LockoutPolicy.ATTEMPTS_PER_LEVEL)
            dataStore.updateData { current ->
                val state = normalizeLockout(current, kind)
                val lockout = kind.lockout(state)
                val now = clock.elapsedRealtime()
                val bootCount = clock.bootCount()

                val remaining = lockout.timer()?.remainingMillis(now, bootCount) ?: 0L
                if (remaining > 0L) {
                    outcome = PinVerificationResult.LockedOut(remaining)
                    return@updateData state
                }

                val hash = kind.hash(state)?.fromBase64()
                val salt = kind.salt(state)?.fromBase64()
                val matches = hash != null && salt != null && pinHasher.verify(input, salt, hash)
                if (matches) {
                    outcome = PinVerificationResult.Success
                    return@updateData kind.withLockout(state, StoredLockout())
                }

                events += kind.failureEvent
                val failedAttempts = lockout.failedAttempts + 1
                if (failedAttempts >= LockoutPolicy.ATTEMPTS_PER_LEVEL) {
                    val level = lockout.level + 1
                    val duration = LockoutPolicy.durationForLevel(level)
                    events += TamperEventType.PIN_LOCKOUT
                    outcome = PinVerificationResult.LockedOut(duration)
                    kind.withLockout(
                        state,
                        lockout.copy(failedAttempts = 0, level = level).withTimer(MonotonicTimer.start(duration, now, bootCount)),
                    )
                } else {
                    outcome = PinVerificationResult.Invalid(LockoutPolicy.ATTEMPTS_PER_LEVEL - failedAttempts)
                    kind.withLockout(state, lockout.copy(failedAttempts = failedAttempts))
                }
            }
            outcome
        }
        events.forEach { tamperLog.log(it) }
        return result
    }

    /** Clears an expired lockout and re-anchors a running one after a reboot (restarting its remaining time). */
    private fun normalizeLockout(state: SecurityState, kind: SecretKind): SecurityState {
        val lockout = kind.lockout(state)
        val timer = lockout.timer() ?: return state
        val now = clock.elapsedRealtime()
        val bootCount = clock.bootCount()
        return when {
            timer.isExpired(now, bootCount) -> kind.withLockout(state, lockout.withTimer(null))
            timer.isSameBoot(now, bootCount) -> state
            else -> kind.withLockout(state, lockout.withTimer(timer.checkpoint(now, bootCount)))
        }
    }

    /** A verifiable secret; PIN and recovery code share the parent lockout. */
    private enum class SecretKind(
        val hash: (SecurityState) -> String?,
        val salt: (SecurityState) -> String?,
        val failureEvent: TamperEventType,
        val lockout: (SecurityState) -> StoredLockout,
        val withLockout: (SecurityState, StoredLockout) -> SecurityState,
    ) {
        PIN(
            SecurityState::pinHash,
            SecurityState::pinSalt,
            TamperEventType.WRONG_PIN,
            SecurityState::parentLockout,
            SecurityState::withParentLockout,
        ),
        RECOVERY_CODE(
            SecurityState::recoveryHash,
            SecurityState::recoverySalt,
            TamperEventType.WRONG_RECOVERY_CODE,
            SecurityState::parentLockout,
            SecurityState::withParentLockout,
        ),
        RELEASE_PIN(
            SecurityState::releasePinHash,
            SecurityState::releasePinSalt,
            TamperEventType.WRONG_RELEASE_PIN,
            SecurityState::releaseLockout,
            { state, lockout -> state.copy(releaseLockout = lockout) },
        ),
    }

    private companion object {
        const val PIN_RESET_WINDOW_MILLIS = 10 * 60 * 1_000L

        fun ByteArray.toBase64(): String = Base64.getEncoder().encodeToString(this)

        fun String.fromBase64(): ByteArray = Base64.getDecoder().decode(this)
    }
}
