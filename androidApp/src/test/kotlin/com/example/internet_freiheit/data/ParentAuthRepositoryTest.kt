package com.example.internet_freiheit.data

import androidx.datastore.core.DataStore
import com.example.internet_freiheit.data.repository.ParentAuthRepositoryImpl
import com.example.internet_freiheit.data.security.PinHasher
import com.example.internet_freiheit.data.security.SecurityState
import com.example.internet_freiheit.data.security.Totp
import com.example.internet_freiheit.domain.model.PinVerificationResult
import com.example.internet_freiheit.domain.model.ReleaseMethod
import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.model.TamperLogEntry
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.domain.security.LockoutPolicy
import com.example.internet_freiheit.domain.time.ClockSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ParentAuthRepositoryTest {

    private class MemoryDataStore<T>(initial: T) : DataStore<T> {
        private val state = MutableStateFlow(initial)
        override val data: Flow<T> = state
        override suspend fun updateData(transform: suspend (t: T) -> T): T = transform(state.value).also { state.value = it }
    }

    private class FakeClock : ClockSource {
        var elapsed = 1_000_000L
        var wall = 1_800_000_000_000L
        var boot = 1
        override fun elapsedRealtime() = elapsed
        override fun currentTimeMillis() = wall + elapsed
        override fun bootCount() = boot
    }

    private class RecordingTamperLog : TamperLogRepository {
        val types = mutableListOf<TamperEventType>()
        override fun observeRecent(limit: Int): Flow<List<TamperLogEntry>> = emptyFlow()
        override suspend fun log(type: TamperEventType, details: String?) {
            types += type
        }
        override suspend fun entriesSince(fromMillis: Long): List<TamperLogEntry> = emptyList()
        override suspend fun clear() = Unit
    }

    private val clock = FakeClock()
    private val log = RecordingTamperLog()
    private val repository = ParentAuthRepositoryImpl(MemoryDataStore(SecurityState()), PinHasher(), clock, log)

    /** Enters wrong secrets [count] times, waiting out every lockout in between; returns the last result. */
    private suspend fun guess(count: Int, verify: suspend () -> PinVerificationResult): PinVerificationResult {
        var last: PinVerificationResult = PinVerificationResult.Success
        repeat(count) {
            last = verify()
            (last as? PinVerificationResult.LockedOut)?.let { clock.elapsed += it.remainingMillis + 1 }
        }
        return last
    }

    @Test
    fun parentPinIsDisabledAfterFifteenWrongAttemptsAndOpensWithRecoveryCode() = runTest {
        val recovery = repository.setupInitialPin("4826")

        val last = guess(LockoutPolicy.ATTEMPTS_UNTIL_DISABLED) { repository.verifyPin("1119") }
        assertEquals(PinVerificationResult.Disabled, last)
        assertTrue(repository.isPinDisabled())
        // Even the right PIN does not help any more, so guessing has come to an end.
        assertEquals(PinVerificationResult.Disabled, repository.verifyPin("4826"))
        assertTrue(TamperEventType.PIN_DISABLED in log.types)

        // The recovery code authorizes a PIN reset, but keeps the disabled PIN locked until completePinReset().
        assertEquals(PinVerificationResult.Success, repository.verifyRecoveryCode(recovery.digits))
        assertTrue(repository.isPinDisabled())
        assertEquals(PinVerificationResult.Disabled, repository.verifyPin("4826"))

        repository.completePinReset("9371")
        assertFalse(repository.isPinDisabled())
        assertEquals(PinVerificationResult.Success, repository.verifyPin("9371"))
    }

    @Test
    fun fourteenWrongAttemptsDoNotDisableThePin() = runTest {
        repository.setupInitialPin("4826")
        guess(LockoutPolicy.ATTEMPTS_UNTIL_DISABLED - 1) { repository.verifyPin("1119") }
        assertFalse(repository.isPinDisabled())
        clock.elapsed += 60 * 60_000L
        assertEquals(PinVerificationResult.Success, repository.verifyPin("4826"))
    }

    @Test
    fun releasePinIsDisabledUntilTheParentsLogIn() = runTest {
        repository.setupInitialPin("4826")
        assertTrue(repository.setReleasePin("7391"))

        assertEquals(PinVerificationResult.Disabled, guess(LockoutPolicy.ATTEMPTS_UNTIL_DISABLED) { repository.verifyReleasePin("1119") })
        assertEquals(PinVerificationResult.Disabled, repository.verifyReleasePin("7391"))
        assertTrue(repository.isReleaseDisabled())

        assertEquals(PinVerificationResult.Success, repository.verifyPin("4826"))
        assertFalse(repository.isReleaseDisabled())
        assertEquals(PinVerificationResult.Success, repository.verifyReleasePin("7391"))
    }

    @Test
    fun pinResetWithRecoveryCodeAlsoReEnablesTheReleasePin() = runTest {
        val recovery = repository.setupInitialPin("4826")
        assertTrue(repository.setReleasePin("7391"))
        guess(LockoutPolicy.ATTEMPTS_UNTIL_DISABLED) { repository.verifyReleasePin("1119") }
        assertTrue(repository.isReleaseDisabled())

        // Merely entering the recovery code does not count as a login yet.
        assertEquals(PinVerificationResult.Success, repository.verifyRecoveryCode(recovery.digits))
        assertTrue(repository.isReleaseDisabled())

        repository.completePinReset("9371")
        assertFalse(repository.isReleaseDisabled())
        assertEquals(PinVerificationResult.Success, repository.verifyReleasePin("7391"))
    }

    @Test
    fun totpReplayProtectionRejectsSameCodeTwiceInSameWindow() = runTest {
        repository.setupInitialPin("4826")
        val setup = repository.createReleaseAuthenticator()
        val secret = Totp.fromBase32(setup.key)

        val setupCounter = Totp.counterAt(clock.currentTimeMillis())
        val setupCode = Totp.code(secret, setupCounter)
        assertTrue(repository.enableReleaseAuthenticator(setup, setupCode))
        assertEquals(ReleaseMethod.AUTHENTICATOR, repository.observeReleaseMethod().first())

        // The code already consumed during setup cannot be replayed in the same 30s window.
        val replayAfterSetup = repository.verifyReleasePin(setupCode)
        assertTrue("Expected Invalid on replay, was $replayAfterSetup", replayAfterSetup is PinVerificationResult.Invalid)

        // Advance to the next 30s window -> first use succeeds.
        clock.elapsed += Totp.STEP_MILLIS
        val nextCounter = Totp.counterAt(clock.currentTimeMillis())
        val nextCode = Totp.code(secret, nextCounter)
        assertEquals(PinVerificationResult.Success, repository.verifyReleasePin(nextCode))

        // Replaying the exact same code inside the same 30s window is rejected.
        val secondUse = repository.verifyReleasePin(nextCode)
        assertTrue("Expected Invalid on second use in same 30s window, was $secondUse", secondUse is PinVerificationResult.Invalid)
    }

    @Test
    fun setReleasePinRejectsPinMatchingParentPin() = runTest {
        repository.setupInitialPin("4826")

        assertFalse(repository.setReleasePin("4826"))
        assertEquals(ReleaseMethod.NONE, repository.observeReleaseMethod().first())

        assertTrue(repository.setReleasePin("7391"))
        assertEquals(ReleaseMethod.PIN, repository.observeReleaseMethod().first())

        // Still rejected after a different release PIN was configured; existing release PIN stays intact.
        assertFalse(repository.setReleasePin("4826"))
        assertEquals(PinVerificationResult.Success, repository.verifyReleasePin("7391"))
    }

    @Test
    fun lockoutSurvivesDeviceReboot() = runTest {
        repository.setupInitialPin("4826")

        // 3 wrong attempts trigger a level-1 lockout (30 s).
        val firstLockout = guess(LockoutPolicy.ATTEMPTS_PER_LEVEL - 1) { repository.verifyPin("1119") }
        assertTrue(firstLockout is PinVerificationResult.Invalid)
        val lockout = repository.verifyPin("1119")
        assertEquals(PinVerificationResult.LockedOut(LockoutPolicy.durationForLevel(1)), lockout)

        // Simulate 10 seconds passing, then a device reboot (bootCount increments and elapsedRealtime resets).
        clock.elapsed += 10_000L
        clock.boot = 2
        clock.elapsed = 2_000L

        // Lockout must remain active after reboot (re-anchored in the new boot).
        val remainingAfterReboot = repository.lockoutRemainingMillis()
        assertEquals(LockoutPolicy.durationForLevel(1), remainingAfterReboot)
        assertEquals(PinVerificationResult.LockedOut(LockoutPolicy.durationForLevel(1)), repository.verifyPin("4826"))

        // Waiting out the lockout in the new boot allows unlocking again.
        clock.elapsed += remainingAfterReboot + 1L
        assertEquals(0L, repository.lockoutRemainingMillis())
        assertEquals(PinVerificationResult.Success, repository.verifyPin("4826"))
    }
}
