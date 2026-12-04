package com.example.internet_freiheit.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.AuthenticatorSetup
import com.example.internet_freiheit.domain.model.PinVerificationResult
import com.example.internet_freiheit.domain.model.ProtectionSettings
import com.example.internet_freiheit.domain.model.RecoveryCode
import com.example.internet_freiheit.domain.model.ReleaseMethod
import com.example.internet_freiheit.domain.repository.ParentAuthRepository
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.domain.repository.ProtectionSettingsRepository
import com.example.internet_freiheit.domain.usecase.ObservePinConfiguredUseCase
import com.example.internet_freiheit.ui.auth.lock.PinLockScreen
import com.example.internet_freiheit.ui.auth.lock.PinLockUiState
import com.example.internet_freiheit.ui.components.NumericKeypad
import com.example.internet_freiheit.ui.navigation.AppRoute
import com.example.internet_freiheit.ui.navigation.RootViewModel
import com.example.internet_freiheit.ui.theme.InternetFreiheitTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * UI tests for the auth gate and PIN keypad without requiring a Hilt test runner.
 */
@RunWith(AndroidJUnit4::class)
class AuthGateUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val hasButtonRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    private class FakeSessionRepository(initialUnlocked: Boolean = false) : ParentSessionRepository {
        private val _isUnlocked = MutableStateFlow(initialUnlocked)
        override val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

        override fun unlock() {
            _isUnlocked.value = true
        }

        override fun lock() {
            _isUnlocked.value = false
        }

        override fun allowLeavingApp(durationMillis: Long) = Unit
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

    private class FakeAuthRepository(pinConfigured: Boolean) : ParentAuthRepository {
        private val configured = MutableStateFlow(pinConfigured)
        override fun observePinConfigured(): Flow<Boolean> = configured
        override suspend fun lockoutRemainingMillis(): Long = 0L
        override suspend fun isPinDisabled(): Boolean = false
        override suspend fun setupInitialPin(pin: String): RecoveryCode = RecoveryCode("12345678")
        override suspend fun verifyPin(pin: String): PinVerificationResult = PinVerificationResult.Success
        override suspend fun verifyRecoveryCode(code: String): PinVerificationResult = PinVerificationResult.Success
        override suspend fun authorizePinChange(currentPin: String): PinVerificationResult = PinVerificationResult.Success
        override suspend fun completePinReset(newPin: String): RecoveryCode = RecoveryCode("12345678")
        override fun observeReleaseMethod(): Flow<ReleaseMethod> = MutableStateFlow(ReleaseMethod.NONE)
        override suspend fun setReleasePin(pin: String): Boolean = true
        override fun createReleaseAuthenticator(): AuthenticatorSetup = AuthenticatorSetup("AAAA", "otpauth://totp/test")
        override suspend fun enableReleaseAuthenticator(setup: AuthenticatorSetup, code: String): Boolean = true
        override suspend fun removeRelease() = Unit
        override suspend fun verifyReleasePin(pin: String): PinVerificationResult = PinVerificationResult.Success
        override suspend fun releaseLockoutRemainingMillis(): Long = 0L
        override suspend fun isReleaseDisabled(): Boolean = false
    }

    private class FakeSettingsRepository(setupCompleted: Boolean) : ProtectionSettingsRepository {
        override val settings: Flow<ProtectionSettings> = MutableStateFlow(
            ProtectionSettings(setupCompleted = setupCompleted),
        )
        override suspend fun update(transform: (ProtectionSettings) -> ProtectionSettings) = Unit
        override suspend fun setHolidayMode(enabled: Boolean) = Unit
        override suspend fun setCategoryDailyLimit(category: AppCategory, minutes: Int?) = Unit
    }

    @Test
    fun numericKeypadExposesButtonRoleOnAllDigitsAndBackspace() {
        val entered = StringBuilder()
        var backspaces = 0
        val backspaceDesc = InstrumentationRegistry.getInstrumentation()
            .targetContext
            .getString(R.string.keypad_backspace)

        composeRule.setContent {
            InternetFreiheitTheme {
                NumericKeypad(
                    enabled = true,
                    onDigit = { entered.append(it) },
                    onBackspace = { backspaces++ },
                )
            }
        }

        for (digit in '0'..'9') {
            composeRule.onNodeWithText(digit.toString())
                .assertIsDisplayed()
                .assertIsEnabled()
                .assert(hasButtonRole)
        }
        composeRule.onNodeWithContentDescription(backspaceDesc)
            .assertIsDisplayed()
            .assertIsEnabled()
            .assert(hasButtonRole)

        composeRule.onNodeWithText("4").performClick()
        composeRule.onNodeWithText("8").performClick()
        composeRule.onNodeWithContentDescription(backspaceDesc).performClick()

        assertEquals("48", entered.toString())
        assertEquals(1, backspaces)
    }

    @Test
    fun pinLockScreenDisablesKeypadWhenNotReadyOrLockedOut() {
        composeRule.setContent {
            InternetFreiheitTheme {
                PinLockScreen(
                    uiState = PinLockUiState(isReady = true, lockoutRemainingMillis = 30_000L),
                    onDigit = {},
                    onBackspace = {},
                    onToggleMode = {},
                )
            }
        }

        composeRule.onNodeWithText("1")
            .assert(hasButtonRole)
            .assertIsNotEnabled()
    }

    @Test
    fun protectedContentIsNotRenderedWhileLockedAndAppearsAfterUnlock() {
        val session = FakeSessionRepository(initialUnlocked = false)
        val rootViewModel = RootViewModel(
            observePinConfigured = ObservePinConfiguredUseCase(FakeAuthRepository(pinConfigured = true)),
            settings = FakeSettingsRepository(setupCompleted = true),
            session = session,
        )

        composeRule.setContent {
            InternetFreiheitTheme {
                val rootState by rootViewModel.rootState.collectAsStateWithLifecycle()
                val isUnlocked by rootViewModel.isParentUnlocked.collectAsStateWithLifecycle()
                val state = rootState
                if (state != null) {
                    // Mirrors the auth gate in InternetFreiheitNavHost: protected content only renders when unlocked.
                    if (!isUnlocked) {
                        PinLockScreen(
                            uiState = PinLockUiState(isReady = true),
                            onDigit = {},
                            onBackspace = {},
                            onToggleMode = {},
                        )
                    } else {
                        Text("PROTECTED_PARENT_AREA")
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertEquals(AppRoute.ChildHome, rootViewModel.rootState.value?.startRoute)
        composeRule.onNodeWithText("PROTECTED_PARENT_AREA").assertDoesNotExist()
        composeRule.onNodeWithText("1").assert(hasButtonRole).assertIsDisplayed()

        // Unlocking reveals protected parent content.
        session.unlock()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("PROTECTED_PARENT_AREA").assertIsDisplayed()

        // Locking hides protected content again immediately.
        rootViewModel.lock()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("PROTECTED_PARENT_AREA").assertDoesNotExist()
    }
}
