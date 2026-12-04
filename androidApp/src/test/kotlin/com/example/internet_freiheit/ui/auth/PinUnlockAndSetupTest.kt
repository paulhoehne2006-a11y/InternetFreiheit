package com.example.internet_freiheit.ui.auth

import androidx.lifecycle.SavedStateHandle
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.AuthenticatorSetup
import com.example.internet_freiheit.domain.model.PinVerificationResult
import com.example.internet_freiheit.domain.model.ProtectionSettings
import com.example.internet_freiheit.domain.model.RecoveryCode
import com.example.internet_freiheit.domain.model.ReleaseMethod
import com.example.internet_freiheit.domain.repository.ParentAuthRepository
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.domain.repository.ProtectionSettingsRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.usecase.AuthorizePinChangeUseCase
import com.example.internet_freiheit.domain.usecase.CompletePinResetUseCase
import com.example.internet_freiheit.domain.usecase.ObservePinConfiguredUseCase
import com.example.internet_freiheit.domain.usecase.SetupParentPinUseCase
import com.example.internet_freiheit.ui.auth.lock.LockFeedback
import com.example.internet_freiheit.ui.auth.lock.LockInputMode
import com.example.internet_freiheit.ui.auth.lock.PinPurpose
import com.example.internet_freiheit.ui.auth.lock.PinUnlockController
import com.example.internet_freiheit.ui.auth.setup.PinSetupError
import com.example.internet_freiheit.ui.auth.setup.PinSetupStep
import com.example.internet_freiheit.ui.auth.setup.PinSetupViewModel
import com.example.internet_freiheit.ui.navigation.AppRoute
import com.example.internet_freiheit.ui.navigation.PinSetupMode
import com.example.internet_freiheit.ui.navigation.RootState
import com.example.internet_freiheit.ui.navigation.RootViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PinUnlockAndSetupTest {

    private lateinit var mainDispatcher: TestDispatcher

    @Before
    fun setUp() {
        mainDispatcher = StandardTestDispatcher()
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeSessionRepository(initialUnlocked: Boolean = false) : ParentSessionRepository {
        private val _isUnlocked = MutableStateFlow(initialUnlocked)
        override val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()
        val leaveAppGraceCalls = mutableListOf<Long>()

        override fun unlock() {
            _isUnlocked.value = true
        }

        override fun lock() {
            _isUnlocked.value = false
        }

        override fun allowLeavingApp(durationMillis: Long) {
            leaveAppGraceCalls += durationMillis
        }

        override fun onAppLeft() = Unit
        override fun grantSettingsAccess(durationMillis: Long) = Unit
        override fun revokeSettingsAccess() = Unit
        override fun hasSettingsAccess(): Boolean = false
        override fun grantAppAllowance(packageName: String, durationMillis: Long) = Unit
        override fun endAppAllowances() = Unit
        override fun appAllowanceRemainingMillis(packageName: String): Long = 0L
        override val deviceAllowanceEndsAt: StateFlow<Long?> = MutableStateFlow(null)
        override fun grantDeviceAllowance(durationMillis: Long) = Unit
        override fun endDeviceAllowance() = Unit
        override fun deviceAllowanceRemainingMillis(): Long = 0L
    }

    private class FakeAuthRepository(
        pinConfiguredFlow: Flow<Boolean> = MutableStateFlow(false),
    ) : ParentAuthRepository {
        private val configuredFlow = pinConfiguredFlow
        var nextRecoveryCode = RecoveryCode("48291736")
        var failCompletePinResetWithExpired = false

        override fun observePinConfigured(): Flow<Boolean> = configuredFlow
        override suspend fun lockoutRemainingMillis(): Long = 0L
        override suspend fun isPinDisabled(): Boolean = false
        override suspend fun setupInitialPin(pin: String): RecoveryCode = nextRecoveryCode
        override suspend fun verifyPin(pin: String): PinVerificationResult = PinVerificationResult.Success
        override suspend fun verifyRecoveryCode(code: String): PinVerificationResult = PinVerificationResult.Success
        override suspend fun authorizePinChange(currentPin: String): PinVerificationResult = PinVerificationResult.Success
        override suspend fun completePinReset(newPin: String): RecoveryCode {
            if (failCompletePinResetWithExpired) throw IllegalStateException("PIN reset is not authorized")
            return nextRecoveryCode
        }

        override fun observeReleaseMethod(): Flow<ReleaseMethod> = MutableStateFlow(ReleaseMethod.NONE)
        override suspend fun setReleasePin(pin: String): Boolean = true
        override fun createReleaseAuthenticator(): AuthenticatorSetup = AuthenticatorSetup("AAAA", "otpauth://totp/test")
        override suspend fun enableReleaseAuthenticator(setup: AuthenticatorSetup, code: String): Boolean = true
        override suspend fun removeRelease() = Unit
        override suspend fun verifyReleasePin(pin: String): PinVerificationResult = PinVerificationResult.Success
        override suspend fun releaseLockoutRemainingMillis(): Long = 0L
        override suspend fun isReleaseDisabled(): Boolean = false
    }

    private class FakeSettingsRepository(
        initialFlow: Flow<ProtectionSettings>,
    ) : ProtectionSettingsRepository {
        override val settings: Flow<ProtectionSettings> = initialFlow
        override suspend fun update(transform: (ProtectionSettings) -> ProtectionSettings) = Unit
        override suspend fun setHolidayMode(enabled: Boolean) = Unit
        override suspend fun setCategoryDailyLimit(category: AppCategory, minutes: Int?) = Unit
    }

    // --- PinUnlockController ---

    @Test
    fun pinUnlockControllerBlocksInputUntilLoaded() = runTest {
        val gate = CompletableDeferred<Long>()
        val clock = object : ClockSource {
            override fun elapsedRealtime() = 10_000L + testScheduler.currentTime
            override fun currentTimeMillis() = 1_800_000_000_000L + testScheduler.currentTime
            override fun bootCount() = 1
        }
        val controller = PinUnlockController(
            scope = backgroundScope,
            purpose = PinPurpose.PARENT_AREA,
            verifyPin = { PinVerificationResult.Success },
            verifyRecoveryCode = { PinVerificationResult.Success },
            getLockout = { gate.await() },
            clock = clock,
        )

        // Before initialization completes, input is blocked.
        assertFalse(controller.uiState.value.isReady)
        assertFalse(controller.uiState.value.acceptsInput)
        controller.onDigit('4')
        assertEquals(0, controller.uiState.value.enteredDigits)

        // Complete initial load -> ready and accepting digits.
        gate.complete(0L)
        runCurrent()
        assertTrue(controller.uiState.value.isReady)
        assertTrue(controller.uiState.value.acceptsInput)

        controller.onDigit('4')
        assertEquals(1, controller.uiState.value.enteredDigits)
    }

    @Test
    fun pinUnlockControllerTracksLockoutCountdownAndReenablesInput() = runTest {
        val clock = object : ClockSource {
            override fun elapsedRealtime() = 50_000L + testScheduler.currentTime
            override fun currentTimeMillis() = 1_800_000_000_000L + testScheduler.currentTime
            override fun bootCount() = 1
        }
        val controller = PinUnlockController(
            scope = backgroundScope,
            purpose = PinPurpose.PARENT_AREA,
            verifyPin = { PinVerificationResult.Success },
            verifyRecoveryCode = { PinVerificationResult.Success },
            getLockout = { 1_000L },
            clock = clock,
        )

        // Run init coroutine up to first countdown tick.
        runCurrent()
        assertTrue(controller.uiState.value.isReady)
        assertTrue(controller.uiState.value.isLockedOut)
        assertFalse(controller.uiState.value.acceptsInput)
        assertEquals(1_000L, controller.uiState.value.lockoutRemainingMillis)
        controller.onDigit('1')
        assertEquals(0, controller.uiState.value.enteredDigits)

        // Halfway through lockout: still locked out.
        advanceTimeBy(500L)
        runCurrent()
        assertTrue(controller.uiState.value.isLockedOut)
        assertEquals(500L, controller.uiState.value.lockoutRemainingMillis)

        // Lockout finishes: input accepted again.
        advanceTimeBy(500L)
        runCurrent()
        assertFalse(controller.uiState.value.isLockedOut)
        assertEquals(0L, controller.uiState.value.lockoutRemainingMillis)
        assertTrue(controller.uiState.value.acceptsInput)
    }

    @Test
    fun pinUnlockControllerSwitchesDisabledPinToRecoveryFlow() = runTest {
        val clock = object : ClockSource {
            override fun elapsedRealtime() = 1_000L + testScheduler.currentTime
            override fun currentTimeMillis() = 1_800_000_000_000L + testScheduler.currentTime
            override fun bootCount() = 1
        }
        var verifiedRecovery: String? = null
        val controller = PinUnlockController(
            scope = backgroundScope,
            purpose = PinPurpose.PARENT_AREA,
            verifyPin = { PinVerificationResult.Disabled },
            verifyRecoveryCode = { code ->
                verifiedRecovery = code
                PinVerificationResult.Success
            },
            getLockout = { 0L },
            clock = clock,
            isDisabled = { true },
        )

        runCurrent()
        val initial = controller.uiState.value
        assertTrue(initial.isReady)
        assertTrue(initial.isSecretDisabled)
        assertEquals(LockInputMode.RECOVERY_CODE, initial.mode)
        assertEquals(LockFeedback.SecretDisabled, initial.feedback)
        assertFalse(initial.isInputDisabled)
        assertTrue(initial.acceptsInput)

        // Toggling back to PIN mode keeps PIN input disabled.
        controller.onToggleMode()
        assertEquals(LockInputMode.PIN, controller.uiState.value.mode)
        assertTrue(controller.uiState.value.isInputDisabled)
        assertFalse(controller.uiState.value.acceptsInput)
        controller.onDigit('9')
        assertEquals(0, controller.uiState.value.enteredDigits)

        // Switching back to recovery mode allows entering the 8-digit recovery code.
        controller.onToggleMode()
        assertEquals(LockInputMode.RECOVERY_CODE, controller.uiState.value.mode)
        assertTrue(controller.uiState.value.acceptsInput)

        "87654321".forEach(controller::onDigit)
        runCurrent()
        assertEquals("87654321", verifiedRecovery)
        assertTrue(controller.uiState.value.isRecoveryVerified)
        assertFalse(controller.uiState.value.isUnlocked)
    }

    // --- PinSetupViewModel ---

    @Test
    fun pinSetupViewModelPreservesRecoveryCodeStepAcrossRecreation() {
        // Empty handle resolves AppRoute.PinSetup default (PinSetupMode.INITIAL) without needing Android Bundle.
        val savedStateHandle = SavedStateHandle()
        val authRepo = FakeAuthRepository().apply { nextRecoveryCode = RecoveryCode("48291736") }
        val session = FakeSessionRepository()

        fun createViewModel() = PinSetupViewModel(
            savedStateHandle = savedStateHandle,
            setupParentPin = SetupParentPinUseCase(authRepo, session),
            authorizePinChange = AuthorizePinChangeUseCase(authRepo),
            completePinReset = CompletePinResetUseCase(authRepo, session),
            session = session,
        )

        val firstVm = createViewModel()
        assertEquals(PinSetupStep.ENTER, firstVm.uiState.value.step)

        // Enter & confirm a valid non-trivial PIN ("4826").
        "4826".forEach(firstVm::onDigit)
        assertEquals(PinSetupStep.CONFIRM, firstVm.uiState.value.step)
        "4826".forEach(firstVm::onDigit)
        mainDispatcher.scheduler.advanceUntilIdle()

        assertEquals(PinSetupStep.RECOVERY_CODE, firstVm.uiState.value.step)
        assertEquals("4829 1736", firstVm.uiState.value.recoveryCode)
        assertFalse(firstVm.uiState.value.acceptsInput)

        // Simulate ViewModel recreation with the same SavedStateHandle.
        val leaveCallsBeforeRestore = session.leaveAppGraceCalls.size
        val restoredVm = createViewModel()
        assertEquals(PinSetupStep.RECOVERY_CODE, restoredVm.uiState.value.step)
        assertEquals("4829 1736", restoredVm.uiState.value.recoveryCode)
        assertFalse(restoredVm.uiState.value.acceptsInput)
        assertTrue(session.leaveAppGraceCalls.size > leaveCallsBeforeRestore)

        // Confirming & finishing clears the saved recovery code and completes setup.
        restoredVm.onRecoveryCodeAcknowledgedChange(true)
        restoredVm.onFinish()
        assertTrue(restoredVm.uiState.value.isCompleted)
        assertNull(restoredVm.uiState.value.recoveryCode)
        assertEquals(-1L, session.leaveAppGraceCalls.last())

        // A fresh ViewModel using the same handle starts back at ENTER (saved code was cleared).
        val afterFinishVm = createViewModel()
        assertEquals(PinSetupStep.ENTER, afterFinishVm.uiState.value.step)
        assertNull(afterFinishVm.uiState.value.recoveryCode)
    }

    @Suppress("UNCHECKED_CAST")
    private fun createResetViewModel(
        authRepo: FakeAuthRepository,
        session: FakeSessionRepository,
    ): PinSetupViewModel {
        // Navigation's SavedStateHandle.toRoute uses android.os.Bundle when a route argument is present.
        // Construct with the default INITIAL handle and switch to RESET (same initial step: ENTER) for JVM testing.
        val vm = PinSetupViewModel(
            savedStateHandle = SavedStateHandle(),
            setupParentPin = SetupParentPinUseCase(authRepo, session),
            authorizePinChange = AuthorizePinChangeUseCase(authRepo),
            completePinReset = CompletePinResetUseCase(authRepo, session),
            session = session,
        )
        PinSetupViewModel::class.java.getDeclaredField("mode").apply {
            isAccessible = true
            set(vm, PinSetupMode.RESET)
        }
        val stateFlow = PinSetupViewModel::class.java.getDeclaredField("_uiState").run {
            isAccessible = true
            get(vm) as MutableStateFlow<com.example.internet_freiheit.ui.auth.setup.PinSetupUiState>
        }
        stateFlow.value = stateFlow.value.copy(mode = PinSetupMode.RESET)
        return vm
    }

    @Test
    fun pinSetupViewModelDisablesInputWhenResetAuthorizationExpires() {
        val authRepo = FakeAuthRepository().apply { failCompletePinResetWithExpired = true }
        val session = FakeSessionRepository()
        val vm = createResetViewModel(authRepo, session)

        "4826".forEach(vm::onDigit)
        assertEquals(PinSetupStep.CONFIRM, vm.uiState.value.step)
        "4826".forEach(vm::onDigit)
        mainDispatcher.scheduler.advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(PinSetupError.AuthorizationExpired, state.error)
        assertTrue(state.isResetExpired)
        assertFalse(state.acceptsInput)

        // Further digit input is ignored once reset authorization expired.
        vm.onDigit('7')
        assertEquals(0, vm.uiState.value.enteredDigits)

        // Cancelling is allowed in the expired state so the parent can restart recovery.
        vm.onCancel()
        assertTrue(vm.uiState.value.isAborted)
    }

    // --- RootViewModel ---

    @Test
    fun rootViewModelResolvesSetupWithoutPin() {
        val pinFlow = MutableSharedFlow<Boolean>(replay = 1)
        val settingsFlow = MutableSharedFlow<ProtectionSettings>(replay = 1)
        val session = FakeSessionRepository(initialUnlocked = false)
        val vm = RootViewModel(
            observePinConfigured = ObservePinConfiguredUseCase(FakeAuthRepository(pinFlow)),
            settings = FakeSettingsRepository(settingsFlow),
            session = session,
        )

        // Null until both stores have emitted.
        mainDispatcher.scheduler.advanceUntilIdle()
        assertNull(vm.rootState.value)

        pinFlow.tryEmit(false)
        settingsFlow.tryEmit(ProtectionSettings(setupCompleted = false))
        mainDispatcher.scheduler.advanceUntilIdle()

        assertEquals(
            RootState(isPinConfigured = false, isSetupCompleted = false, startRoute = AppRoute.Setup),
            vm.rootState.value,
        )
    }

    @Test
    fun rootViewModelResolvesChildHomeWhenPinConfiguredAndLocked() {
        val pinFlow = MutableStateFlow(true)
        val settingsFlow = MutableStateFlow(ProtectionSettings(setupCompleted = true))
        val session = FakeSessionRepository(initialUnlocked = false)
        val vm = RootViewModel(
            observePinConfigured = ObservePinConfiguredUseCase(FakeAuthRepository(pinFlow)),
            settings = FakeSettingsRepository(settingsFlow),
            session = session,
        )

        mainDispatcher.scheduler.advanceUntilIdle()
        assertEquals(
            RootState(isPinConfigured = true, isSetupCompleted = true, startRoute = AppRoute.ChildHome),
            vm.rootState.value,
        )
        assertFalse(vm.isParentUnlocked.value)
    }

    @Test
    fun rootViewModelResolvesParentAreaOrSetupWhenPinConfiguredAndUnlocked() {
        // Setup completed + unlocked -> ParentArea.
        val completedVm = RootViewModel(
            observePinConfigured = ObservePinConfiguredUseCase(FakeAuthRepository(MutableStateFlow(true))),
            settings = FakeSettingsRepository(MutableStateFlow(ProtectionSettings(setupCompleted = true))),
            session = FakeSessionRepository(initialUnlocked = true),
        )
        mainDispatcher.scheduler.advanceUntilIdle()
        assertEquals(
            RootState(isPinConfigured = true, isSetupCompleted = true, startRoute = AppRoute.ParentArea),
            completedVm.rootState.value,
        )
        assertEquals(AppRoute.ParentArea, completedVm.parentHome())

        // Setup NOT completed + unlocked -> Setup.
        val incompleteVm = RootViewModel(
            observePinConfigured = ObservePinConfiguredUseCase(FakeAuthRepository(MutableStateFlow(true))),
            settings = FakeSettingsRepository(MutableStateFlow(ProtectionSettings(setupCompleted = false))),
            session = FakeSessionRepository(initialUnlocked = true),
        )
        mainDispatcher.scheduler.advanceUntilIdle()
        assertEquals(
            RootState(isPinConfigured = true, isSetupCompleted = false, startRoute = AppRoute.Setup),
            incompleteVm.rootState.value,
        )
        assertEquals(AppRoute.Setup, incompleteVm.parentHome())
    }
}
