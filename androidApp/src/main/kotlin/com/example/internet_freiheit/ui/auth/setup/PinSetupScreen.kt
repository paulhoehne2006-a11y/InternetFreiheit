package com.example.internet_freiheit.ui.auth.setup

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.security.PinPolicy
import com.example.internet_freiheit.ui.common.durationText
import com.example.internet_freiheit.ui.components.PinEntryLayout
import com.example.internet_freiheit.ui.navigation.PinSetupMode
import com.example.internet_freiheit.ui.theme.InternetFreiheitTheme
import com.example.internet_freiheit.ui.theme.RecoveryCodeTextStyle

@Composable
fun PinSetupRoute(
    onCompleted: () -> Unit,
    onAborted: () -> Unit,
    viewModel: PinSetupViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(uiState.isCompleted) { if (uiState.isCompleted) onCompleted() }
    LaunchedEffect(uiState.isAborted) { if (uiState.isAborted) onAborted() }
    LaunchedEffect(uiState.errorEventId) {
        if (uiState.errorEventId > 0) haptic.performHapticFeedback(HapticFeedbackType.Reject)
    }

    PinSetupScreen(
        uiState = uiState,
        onDigit = viewModel::onDigit,
        onBackspace = viewModel::onBackspace,
        onRecoveryCodeAcknowledgedChange = viewModel::onRecoveryCodeAcknowledgedChange,
        onCancel = viewModel::onCancel,
        onFinish = {
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            viewModel.onFinish()
        },
    )
}

@Composable
fun PinSetupScreen(
    uiState: PinSetupUiState,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onRecoveryCodeAcknowledgedChange: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onFinish: () -> Unit,
) {
    AnimatedContent(
        targetState = uiState.step == PinSetupStep.RECOVERY_CODE,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "pinSetupStep",
    ) { showRecoveryCode ->
        if (showRecoveryCode) {
            RecoveryCodeContent(
                recoveryCode = uiState.recoveryCode.orEmpty(),
                acknowledged = uiState.recoveryCodeAcknowledged,
                onAcknowledgedChange = onRecoveryCodeAcknowledgedChange,
                onFinish = onFinish,
            )
        } else {
            val step = uiState.step
            val title = when {
                step == PinSetupStep.CURRENT -> stringResource(R.string.pin_change_current_title)
                step == PinSetupStep.CONFIRM -> stringResource(R.string.pin_setup_confirm_title)
                uiState.mode != PinSetupMode.INITIAL -> stringResource(R.string.pin_setup_reset_title)
                else -> stringResource(R.string.pin_setup_title)
            }
            val subtitle = when (step) {
                PinSetupStep.CURRENT -> stringResource(R.string.pin_change_current_subtitle)
                PinSetupStep.CONFIRM -> stringResource(R.string.pin_setup_confirm_subtitle)
                else -> stringResource(R.string.pin_setup_subtitle, PinPolicy.PIN_LENGTH)
            }
            val error = uiState.error
            val message = if (uiState.isBusy) {
                stringResource(if (step == PinSetupStep.CURRENT) R.string.pin_lock_verifying else R.string.pin_setup_saving)
            } else when (error) {
                PinSetupError.Mismatch -> stringResource(R.string.pin_setup_error_mismatch)
                PinSetupError.SaveFailed -> stringResource(R.string.pin_setup_error_save_failed)
                PinSetupError.TooSimple -> stringResource(R.string.pin_setup_error_too_simple)
                is PinSetupError.WrongCurrentPin -> pluralStringResource(
                    R.plurals.pin_lock_wrong_pin,
                    error.attemptsBeforeLockout,
                    error.attemptsBeforeLockout,
                )
                is PinSetupError.LockedOut -> stringResource(
                    R.string.pin_lock_locked_out_short,
                    durationText(error.remainingMillis),
                )
                PinSetupError.PinDisabled -> stringResource(R.string.pin_setup_error_pin_disabled)
                PinSetupError.AuthorizationExpired -> stringResource(
                    if (uiState.mode == PinSetupMode.RESET) R.string.pin_setup_error_reset_expired else R.string.pin_setup_error_change_expired,
                )
                null -> null
            }
            PinEntryLayout(
                icon = Icons.Outlined.Password,
                title = title,
                subtitle = subtitle,
                digitCount = PinPolicy.PIN_LENGTH,
                filledDigits = uiState.enteredDigits,
                errorEventId = uiState.errorEventId,
                message = message,
                isMessageError = uiState.error != null && !uiState.isBusy,
                keypadEnabled = !uiState.isBusy,
                onDigit = onDigit,
                onBackspace = onBackspace,
                footer = {
                    if (uiState.mode == PinSetupMode.RESET && uiState.error == PinSetupError.AuthorizationExpired) {
                        TextButton(onClick = onCancel) { Text(stringResource(R.string.pin_setup_start_over)) }
                    } else if (uiState.mode == PinSetupMode.CHANGE) {
                        TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
                    }
                },
            )
        }
    }
}

@Composable
private fun RecoveryCodeContent(
    recoveryCode: String,
    acknowledged: Boolean,
    onAcknowledgedChange: (Boolean) -> Unit,
    onFinish: () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(72.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(34.dp))
                    }
                }
                Spacer(Modifier.height(24.dp))
                Text(
                    text = stringResource(R.string.recovery_code_title),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.recovery_code_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(28.dp))
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.recovery_code_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = recoveryCode,
                            style = RecoveryCodeTextStyle,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .toggleable(value = acknowledged, role = Role.Checkbox, onValueChange = onAcknowledgedChange)
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = acknowledged, onCheckedChange = null)
                    Spacer(Modifier.size(12.dp))
                    Text(
                        text = stringResource(R.string.recovery_code_acknowledge),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = onFinish,
                    enabled = acknowledged,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                ) {
                    Icon(Icons.Outlined.Shield, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.recovery_code_continue))
                }
            }
        }
    }
}

@Preview
@Composable
private fun PinSetupScreenPreview() {
    InternetFreiheitTheme {
        PinSetupScreen(
            uiState = PinSetupUiState(mode = PinSetupMode.INITIAL, step = PinSetupStep.ENTER, enteredDigits = 2),
            onDigit = {},
            onBackspace = {},
            onRecoveryCodeAcknowledgedChange = {},
            onCancel = {},
            onFinish = {},
        )
    }
}

@Preview
@Composable
private fun RecoveryCodePreview() {
    InternetFreiheitTheme(darkTheme = true) {
        PinSetupScreen(
            uiState = PinSetupUiState(
                mode = PinSetupMode.INITIAL,
                step = PinSetupStep.RECOVERY_CODE,
                recoveryCode = "4821 0937",
            ),
            onDigit = {},
            onBackspace = {},
            onRecoveryCodeAcknowledgedChange = {},
            onCancel = {},
            onFinish = {},
        )
    }
}
