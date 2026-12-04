package com.example.internet_freiheit.data.repository

import androidx.datastore.core.DataStore
import com.example.internet_freiheit.data.security.PinHasher
import com.example.internet_freiheit.data.security.SecurityState
import com.example.internet_freiheit.data.security.StoredLockout
import com.example.internet_freiheit.data.security.Totp
import com.example.internet_freiheit.domain.model.AuthenticatorSetup
import com.example.internet_freiheit.domain.model.MonotonicTimer
import com.example.internet_freiheit.domain.model.PinVerificationResult
import com.example.internet_freiheit.domain.model.RecoveryCode
import com.example.internet_freiheit.domain.model.ReleaseMethod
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

    override fun observeReleaseMethod(): Flow<ReleaseMethod> =
        dataStore.data.map { it.releaseMethod }.distinctUntilChanged()

    override suspend fun lockoutRemainingMillis(): Long = remainingLockout(SecretKind.PIN)

    override suspend fun releaseLockoutRemainingMillis(): Long = remainingLockout(SecretKind.RELEASE_PIN)

    override suspend fun isPinDisabled(): Boolean = isDisabled(SecretKind.PIN)

    override suspend fun isReleaseDisabled(): Boolean = isDisabled(SecretKind.RELEASE_PIN)

    private suspend fun isDisabled(kind: SecretKind): Boolean =
        kind.disableable && LockoutPolicy.isDisabled(kind.lockout(dataStore.data.first()).level)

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
                it.withoutRelease().copy(releasePinHash = hash.toBase64(), releasePinSalt = salt.toBase64())
            }
            true
        }
    }

    override fun createReleaseAuthenticator(): AuthenticatorSetup {
        val secret = Totp.generateSecret()
        return AuthenticatorSetup(
            key = Totp.base32(secret),
            uri = Totp.otpauthUri(secret, issuer = AUTHENTICATOR_ISSUER, account = AUTHENTICATOR_ACCOUNT),
        )
    }

    override suspend fun enableReleaseAuthenticator(setup: AuthenticatorSetup, code: String): Boolean {
        val secret = Totp.fromBase32(setup.key)
        val counter = Totp.verify(secret, code, clock.currentTimeMillis(), lastUsedCounter = -1L) ?: return false
        mutex.withLock {
            dataStore.updateData {
                it.withoutRelease().copy(releaseTotpSecret = secret.toBase64(), releaseTotpLastCounter = counter)
            }
        }
        return true
    }

    override suspend fun removeRelease() {
        mutex.withLock { dataStore.updateData { it.withoutRelease() } }
    }

    override suspend fun verifyReleasePin(pin: String): PinVerificationResult =
        verifySecret(input = pin, kind = SecretKind.RELEASE_PIN) { state ->
            val totpSecret = state.releaseTotpSecret?.fromBase64()
            if (totpSecret != null) {
                Totp.verify(totpSecret, pin, clock.currentTimeMillis(), state.releaseTotpLastCounter)
                    ?.let { counter -> state.copy(releaseTotpLastCounter = counter) }
            } else {
                state.takeIf { matchesHash(pin, SecretKind.RELEASE_PIN, it) }
            }
        }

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
                // The parents proved themselves: a release PIN the child disabled by guessing works again.
                releaseLockout = StoredLockout(),
            ).withParentLockout(StoredLockout())
        }
        return recoveryCode
    }

    private suspend fun matchesHash(input: String, kind: SecretKind, state: SecurityState): Boolean {
        val hash = kind.hash(state)?.fromBase64()
        val salt = kind.salt(state)?.fromBase64()
        return hash != null && salt != null && pinHasher.verify(input, salt, hash)
    }

    /**
     * Checks [input] against [kind] with its lockout. [accept] returns the state to store on a match
     * (e.g. with a used one-time code recorded) or null for a wrong secret.
     */
    private suspend fun verifySecret(
        input: String,
        kind: SecretKind,
        accept: suspend (SecurityState) -> SecurityState? = { state -> state.takeIf { matchesHash(input, kind, it) } },
    ): PinVerificationResult {
        val events = mutableListOf<TamperEventType>()
        val result = mutex.withLock {
            var outcome: PinVerificationResult = PinVerificationResult.Invalid(LockoutPolicy.ATTEMPTS_PER_LEVEL)
            dataStore.updateData { current ->
                val state = normalizeLockout(current, kind)
                val lockout = kind.lockout(state)
                val now = clock.elapsedRealtime()
                val bootCount = clock.bootCount()

                if (kind.disableable && LockoutPolicy.isDisabled(lockout.level)) {
                    outcome = PinVerificationResult.Disabled
                    return@updateData state
                }
                val remaining = lockout.timer()?.remainingMillis(now, bootCount) ?: 0L
                if (remaining > 0L) {
                    outcome = PinVerificationResult.LockedOut(remaining)
                    return@updateData state
                }

                val accepted = accept(state)
                if (accepted != null) {
                    outcome = PinVerificationResult.Success
                    // Recovery code only authorizes a PIN reset; parentLockout remains active until
                    // storeNewCredentials() writes the new PIN in completePinReset().
                    if (kind == SecretKind.RECOVERY_CODE) return@updateData accepted
                    // The parents logged in: a release PIN the child disabled by guessing works again.
                    val cleared = if (kind == SecretKind.PIN) accepted.copy(releaseLockout = StoredLockout()) else accepted
                    return@updateData kind.withLockout(cleared, StoredLockout())
                }

                events += kind.failureEvent
                val failedAttempts = lockout.failedAttempts + 1
                if (failedAttempts >= LockoutPolicy.ATTEMPTS_PER_LEVEL && kind.disableable && LockoutPolicy.isDisabled(lockout.level + 1)) {
                    // No waiting time: the recovery code (sharing this lockout) must stay usable right away.
                    events += TamperEventType.PIN_DISABLED
                    outcome = PinVerificationResult.Disabled
                    kind.withLockout(state, lockout.copy(failedAttempts = 0, level = lockout.level + 1).withTimer(null))
                } else if (failedAttempts >= LockoutPolicy.ATTEMPTS_PER_LEVEL) {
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
        events.forEach { tamperLog.log(it, if (it == TamperEventType.PIN_DISABLED) kind.label else null) }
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
        /** 4-digit secrets stop working after too many attempts; the 8-digit recovery code never does. */
        val disableable: Boolean,
        val label: String,
    ) {
        PIN(
            SecurityState::pinHash,
            SecurityState::pinSalt,
            TamperEventType.WRONG_PIN,
            SecurityState::parentLockout,
            SecurityState::withParentLockout,
            disableable = true,
            label = "Eltern-PIN",
        ),
        RECOVERY_CODE(
            SecurityState::recoveryHash,
            SecurityState::recoverySalt,
            TamperEventType.WRONG_RECOVERY_CODE,
            SecurityState::parentLockout,
            SecurityState::withParentLockout,
            disableable = false,
            label = "Notfall-Code",
        ),
        RELEASE_PIN(
            SecurityState::releasePinHash,
            SecurityState::releasePinSalt,
            TamperEventType.WRONG_RELEASE_PIN,
            SecurityState::releaseLockout,
            { state, lockout -> state.copy(releaseLockout = lockout) },
            disableable = true,
            label = "Freigabe-PIN",
        ),
    }

    private companion object {
        const val PIN_RESET_WINDOW_MILLIS = 10 * 60 * 1_000L
        const val AUTHENTICATOR_ISSUER = "InternetFreiheit"
        const val AUTHENTICATOR_ACCOUNT = "Freigabe"

        fun SecurityState.withoutRelease(): SecurityState = copy(
            releasePinHash = null,
            releasePinSalt = null,
            releaseTotpSecret = null,
            releaseTotpLastCounter = -1L,
            releaseLockout = StoredLockout(),
        )

        fun ByteArray.toBase64(): String = Base64.getEncoder().encodeToString(this)

        fun String.fromBase64(): ByteArray = Base64.getDecoder().decode(this)
    }
}
