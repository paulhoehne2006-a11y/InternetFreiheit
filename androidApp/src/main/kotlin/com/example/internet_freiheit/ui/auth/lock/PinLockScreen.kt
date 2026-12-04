package com.example.internet_freiheit.ui.auth.lock

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockClock
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.internet_freiheit.R
import com.example.internet_freiheit.ui.components.PinEntryLayout
import com.example.internet_freiheit.ui.components.isNewErrorEvent
import com.example.internet_freiheit.ui.theme.InternetFreiheitTheme
import java.util.Locale

@Composable
fun PinLockRoute(
    onUnlocked: () -> Unit,
    onRecoveryVerified: () -> Unit,
    viewModel: PinLockViewModel = hiltViewModel(),
    showRecoveryOption: Boolean = true,
    onCancel: (() -> Unit)? = null,
) {
    PinUnlockRoute(
        controller = viewModel.controller,
        onUnlocked = onUnlocked,
        onRecoveryVerified = onRecoveryVerified,
        showRecoveryOption = showRecoveryOption,
        onCancel = onCancel,
    )
}

@Composable
fun PinUnlockRoute(
    controller: PinUnlockController,
    onUnlocked: () -> Unit,
    onRecoveryVerified: () -> Unit,
    showRecoveryOption: Boolean,
    onCancel: (() -> Unit)?,
) {
    val uiState by controller.uiState.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    var lastHandledErrorId by rememberSaveable { mutableLongStateOf(uiState.errorEventId) }

    LaunchedEffect(uiState.isUnlocked) {
        if (uiState.isUnlocked) {
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            onUnlocked()
        }
    }
    LaunchedEffect(uiState.isRecoveryVerified) {
        if (uiState.isRecoveryVerified) {
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            onRecoveryVerified()
        }
    }
    LaunchedEffect(uiState.errorEventId) {
        if (isNewErrorEvent(lastHandledErrorId, uiState.errorEventId)) {
            haptic.performHapticFeedback(HapticFeedbackType.Reject)
        }
        lastHandledErrorId = uiState.errorEventId
    }

    PinLockScreen(
        uiState = uiState,
        onDigit = controller::onDigit,
        onBackspace = controller::onBackspace,
        onToggleMode = controller::onToggleMode,
        showRecoveryOption = showRecoveryOption,
        onCancel = onCancel,
    )
}

@Composable
fun PinLockScreen(
    uiState: PinLockUiState,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onToggleMode: () -> Unit,
    showRecoveryOption: Boolean = true,
    onCancel: (() -> Unit)? = null,
) {
    var lastHandledErrorId by rememberSaveable { mutableLongStateOf(uiState.errorEventId) }
    var shakeEventId by remember { mutableLongStateOf(0L) }
    LaunchedEffect(uiState.errorEventId) {
        if (isNewErrorEvent(lastHandledErrorId, uiState.errorEventId)) {
            shakeEventId = uiState.errorEventId
        }
        lastHandledErrorId = uiState.errorEventId
    }

    val isRecovery = uiState.mode == LockInputMode.RECOVERY_CODE
    val message = when {
        uiState.isLockedOut -> stringResource(
            R.string.pin_lock_locked_out,
            formatCountdown(uiState.lockoutRemainingMillis),
        )
        uiState.isVerifying -> stringResource(R.string.pin_lock_verifying)
        else -> when (val feedback = uiState.feedback) {
            is LockFeedback.WrongSecret -> if (isRecovery) {
                pluralStringResource(
                    R.plurals.pin_lock_wrong_recovery_code,
                    feedback.attemptsBeforeLockout,
                    feedback.attemptsBeforeLockout,
                )
            } else {
                pluralStringResource(
                    R.plurals.pin_lock_wrong_pin,
                    feedback.attemptsBeforeLockout,
                    feedback.attemptsBeforeLockout,
                )
            }
            LockFeedback.VerificationFailed -> stringResource(R.string.pin_lock_verification_failed)
            LockFeedback.SecretDisabled -> stringResource(
                when (uiState.purpose) {
                    PinPurpose.PARENT_AREA -> R.string.pin_lock_pin_disabled
                    PinPurpose.PARENT_CONFIRM -> R.string.pin_lock_confirm_disabled
                    PinPurpose.RELEASE -> R.string.pin_lock_release_disabled
                },
            )
            null -> null
        }
    }

    PinEntryLayout(
        icon = when {
            uiState.isLockedOut -> Icons.Outlined.LockClock
            isRecovery -> Icons.Outlined.Key
            else -> Icons.Outlined.Lock
        },
        title = stringResource(
            when {
                isRecovery -> R.string.pin_lock_recovery_title
                uiState.mode == LockInputMode.AUTHENTICATOR -> R.string.release_authenticator_title
                uiState.purpose == PinPurpose.RELEASE -> R.string.release_pin_title
                uiState.purpose == PinPurpose.PARENT_CONFIRM -> R.string.parent_confirm_title
                else -> R.string.pin_lock_title
            },
        ),
        subtitle = stringResource(
            when {
                isRecovery -> R.string.pin_lock_recovery_subtitle
                uiState.mode == LockInputMode.AUTHENTICATOR -> R.string.release_authenticator_subtitle
                uiState.purpose == PinPurpose.RELEASE -> R.string.release_pin_subtitle
                else -> R.string.pin_lock_subtitle
            },
        ),
        digitCount = uiState.mode.length,
        filledDigits = uiState.enteredDigits,
        errorEventId = shakeEventId,
        message = message,
        isMessageError = uiState.isLockedOut || uiState.feedback != null,
        keypadEnabled = uiState.acceptsInput,
        onDigit = onDigit,
        onBackspace = onBackspace,
        footer = {
            if (showRecoveryOption) {
                TextButton(onClick = onToggleMode, enabled = !uiState.isVerifying) {
                    Text(
                        stringResource(
                            if (isRecovery) R.string.pin_lock_use_pin else R.string.pin_lock_forgot_pin,
                        ),
                    )
                }
            }
            if (onCancel != null) {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}

private fun formatCountdown(millis: Long): String {
    val totalSeconds = (millis + 999L) / 1_000L
    return String.format(Locale.ROOT, "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}

@Preview
@Composable
private fun PinLockScreenPreview() {
    InternetFreiheitTheme {
        PinLockScreen(
            uiState = PinLockUiState(enteredDigits = 1, feedback = LockFeedback.WrongSecret(2), errorEventId = 1),
            onDigit = {},
            onBackspace = {},
            onToggleMode = {},
        )
    }
}

@Preview
@Composable
private fun PinLockScreenLockedOutPreview() {
    InternetFreiheitTheme(darkTheme = true) {
        PinLockScreen(
            uiState = PinLockUiState(lockoutRemainingMillis = 95_000L),
            onDigit = {},
            onBackspace = {},
            onToggleMode = {},
        )
    }
}
