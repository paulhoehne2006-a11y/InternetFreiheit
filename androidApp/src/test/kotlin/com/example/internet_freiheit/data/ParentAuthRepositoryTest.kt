package com.example.internet_freiheit.data

import androidx.datastore.core.DataStore
import com.example.internet_freiheit.data.repository.ParentAuthRepositoryImpl
import com.example.internet_freiheit.data.security.PinHasher
import com.example.internet_freiheit.data.security.SecurityState
import com.example.internet_freiheit.domain.model.PinVerificationResult
import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.model.TamperLogEntry
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.domain.security.LockoutPolicy
import com.example.internet_freiheit.domain.time.ClockSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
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
        override fun elapsedRealtime() = elapsed
        override fun currentTimeMillis() = 1_800_000_000_000L + elapsed
        override fun bootCount() = 1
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
}
