package com.example.internet_freiheit.ui.auth.setup

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.security.PinPolicy
import com.example.internet_freiheit.ui.common.durationText
import com.example.internet_freiheit.ui.components.PinEntryLayout
import com.example.internet_freiheit.ui.components.isNewErrorEvent
import com.example.internet_freiheit.ui.navigation.PinSetupMode
import com.example.internet_freiheit.ui.theme.InternetFreiheitTheme
import com.example.internet_freiheit.ui.theme.RecoveryCodeTextStyle

@Composable
fun PinSetupRoute(
    onCompleted: () -> Unit,
    onAborted: () -> Unit,
    onRecoveryCodeVisibleChanged: (Boolean) -> Unit = {},
    viewModel: PinSetupViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val showingRecoveryCode = uiState.step == PinSetupStep.RECOVERY_CODE && !uiState.isCompleted
    var lastHandledErrorId by rememberSaveable { mutableLongStateOf(uiState.errorEventId) }

    DisposableEffect(showingRecoveryCode) {
        onRecoveryCodeVisibleChanged(showingRecoveryCode)
        onDispose { onRecoveryCodeVisibleChanged(false) }
    }

    LaunchedEffect(uiState.isCompleted) { if (uiState.isCompleted) onCompleted() }
    LaunchedEffect(uiState.isAborted) { if (uiState.isAborted) onAborted() }
    LaunchedEffect(uiState.errorEventId) {
        if (isNewErrorEvent(lastHandledErrorId, uiState.errorEventId)) {
            haptic.performHapticFeedback(HapticFeedbackType.Reject)
        }
        lastHandledErrorId = uiState.errorEventId
    }

    PinSetupScreen(
        uiState = uiState,
        onDigit = viewModel::onDigit,
        onBackspace = viewModel::onBackspace,
        onRecoveryCodeAcknowledgedChange = viewModel::onRecoveryCodeAcknowledgedChange,
        onCopyRecoveryCode = viewModel::onAllowLeavingForRecoveryCode,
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
    onCopyRecoveryCode: () -> Unit = {},
) {
    var lastHandledErrorId by rememberSaveable { mutableLongStateOf(uiState.errorEventId) }
    var shakeEventId by remember { mutableLongStateOf(0L) }
    LaunchedEffect(uiState.errorEventId) {
        if (isNewErrorEvent(lastHandledErrorId, uiState.errorEventId)) {
            shakeEventId = uiState.errorEventId
        }
        lastHandledErrorId = uiState.errorEventId
    }

    // Prevent system back from skipping the one-time recovery code or popping into a stale setup step.
    BackHandler(enabled = uiState.step == PinSetupStep.RECOVERY_CODE) {}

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
                onCopyRecoveryCode = onCopyRecoveryCode,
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
                errorEventId = shakeEventId,
                message = message,
                isMessageError = uiState.error != null && !uiState.isBusy,
                keypadEnabled = uiState.acceptsInput,
                onDigit = onDigit,
                onBackspace = onBackspace,
                footer = {
                    if (uiState.isResetExpired) {
                        Button(
                            onClick = onCancel,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp),
                        ) {
                            Text(stringResource(R.string.pin_setup_start_over))
                        }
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
    onCopyRecoveryCode: () -> Unit,
    onFinish: () -> Unit,
) {
    val context = LocalContext.current
    val codeLabel = stringResource(R.string.recovery_code_label)
    var copied by remember(recoveryCode) { mutableStateOf(false) }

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
                    modifier = Modifier.semantics { heading() },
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
                            text = codeLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SelectionContainer {
                            Text(
                                text = recoveryCode,
                                style = RecoveryCodeTextStyle,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center,
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                if (copySensitiveText(context, codeLabel, recoveryCode)) {
                                    copied = true
                                    onCopyRecoveryCode()
                                }
                            },
                            enabled = recoveryCode.isNotEmpty(),
                        ) {
                            Icon(
                                imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.recovery_code_copy))
                        }
                        if (copied) {
                            Text(
                                text = stringResource(R.string.recovery_code_copied),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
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
                        .heightIn(min = 56.dp),
                ) {
                    Icon(Icons.Outlined.Shield, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.recovery_code_continue))
                }
            }
        }
    }
}

/** Copies [value] to the clipboard, marking it sensitive on Android 13+ so it stays hidden in the preview. */
private fun copySensitiveText(context: Context, label: String, value: String): Boolean {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    val clip = ClipData.newPlainText(label, value).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
    }
    clipboard.setPrimaryClip(clip)
    return true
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
