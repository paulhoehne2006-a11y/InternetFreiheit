package com.example.internet_freiheit.ui.parent.protection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.ReleaseMethod
import com.example.internet_freiheit.domain.security.PinPolicy
import com.example.internet_freiheit.ui.components.ConfirmDialog
import com.example.internet_freiheit.ui.components.SectionCard
import com.example.internet_freiheit.ui.components.StatusBadge
import com.example.internet_freiheit.ui.theme.InternetFreiheitThemeExtras
import com.example.internet_freiheit.ui.common.reportsUserActivity

private enum class ReleaseSwitchTarget { PIN, AUTHENTICATOR }

/** Release PIN or authenticator for remote special allowances: set up, change or remove. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReleasePinCard(
    method: ReleaseMethod,
    onSetPin: () -> Unit,
    onSetUpAuthenticator: () -> Unit,
    onRemove: () -> Unit,
) {
    val isConfigured = method != ReleaseMethod.NONE
    val colors = InternetFreiheitThemeExtras.statusColors
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    /** Switching between PIN and authenticator replaces the other one; asked once before. */
    var pendingSwitch by rememberSaveable { mutableStateOf<ReleaseSwitchTarget?>(null) }
    SectionCard(
        icon = Icons.Outlined.LockOpen,
        title = stringResource(R.string.release_pin_title),
        subtitle = stringResource(R.string.release_pin_card_body),
        trailing = {
            StatusBadge(
                text = stringResource(
                    when (method) {
                        ReleaseMethod.NONE -> R.string.release_pin_status_none
                        ReleaseMethod.PIN -> R.string.release_status_pin
                        ReleaseMethod.AUTHENTICATOR -> R.string.release_status_authenticator
                    },
                ),
                containerColor = if (isConfigured) colors.allowedContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = if (isConfigured) colors.onAllowedContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    ) {
        FlowRow(
            modifier = Modifier.align(Alignment.End),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            if (isConfigured) {
                TextButton(onClick = { confirmRemove = true }) { Text(stringResource(R.string.release_pin_remove)) }
            }
            FilledTonalButton(
                onClick = {
                    if (method == ReleaseMethod.AUTHENTICATOR) pendingSwitch = ReleaseSwitchTarget.PIN else onSetPin()
                },
            ) {
                Text(stringResource(if (method == ReleaseMethod.PIN) R.string.release_pin_change else R.string.release_use_pin))
            }
            FilledTonalButton(
                onClick = {
                    if (method == ReleaseMethod.PIN) {
                        pendingSwitch = ReleaseSwitchTarget.AUTHENTICATOR
                    } else {
                        onSetUpAuthenticator()
                    }
                },
            ) {
                Text(
                    stringResource(
                        if (method == ReleaseMethod.AUTHENTICATOR) R.string.release_authenticator_renew else R.string.release_use_authenticator,
                    ),
                )
            }
        }
    }
    pendingSwitch?.let { target ->
        ConfirmDialog(
            title = stringResource(R.string.release_switch_title),
            text = stringResource(
                if (target == ReleaseSwitchTarget.AUTHENTICATOR) R.string.release_switch_to_authenticator else R.string.release_switch_to_pin,
            ),
            confirmLabel = stringResource(R.string.action_next),
            onConfirm = {
                pendingSwitch = null
                if (target == ReleaseSwitchTarget.AUTHENTICATOR) onSetUpAuthenticator() else onSetPin()
            },
            onDismiss = { pendingSwitch = null },
        )
    }
    if (confirmRemove) {
        ConfirmDialog(
            title = stringResource(R.string.release_pin_remove),
            text = stringResource(R.string.release_pin_remove_confirm),
            confirmLabel = stringResource(R.string.release_pin_remove),
            onConfirm = {
                confirmRemove = false
                onRemove()
            },
            onDismiss = { confirmRemove = false },
        )
    }
}

@Composable
internal fun ReleasePinDialog(
    state: ReleasePinDialogState,
    onSave: (pin: String, repeated: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    val digitsOnly = { value: String -> value.filter(Char::isDigit).take(PinPolicy.PIN_LENGTH) }
    val error = when (state.error) {
        ReleasePinError.MISMATCH -> stringResource(R.string.release_pin_mismatch)
        ReleasePinError.SAME_AS_PARENT_PIN -> stringResource(R.string.release_pin_same_as_parent)
        ReleasePinError.TOO_SIMPLE -> stringResource(R.string.pin_setup_error_too_simple)
        null -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.reportsUserActivity(),
        icon = { Icon(Icons.Outlined.LockOpen, contentDescription = null) },
        title = { Text(stringResource(R.string.release_pin_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = digitsOnly(it) },
                    label = { Text(stringResource(R.string.release_pin_field)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = repeated,
                    onValueChange = { repeated = digitsOnly(it) },
                    label = { Text(stringResource(R.string.release_pin_confirm_field)) },
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(pin, repeated) },
                enabled = !state.isSaving && PinPolicy.isValidPin(pin) && repeated.length == PinPolicy.PIN_LENGTH,
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
