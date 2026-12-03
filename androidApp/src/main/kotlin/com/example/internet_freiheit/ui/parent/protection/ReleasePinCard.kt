package com.example.internet_freiheit.ui.parent.protection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.security.PinPolicy
import com.example.internet_freiheit.ui.components.ConfirmDialog
import com.example.internet_freiheit.ui.components.SectionCard
import com.example.internet_freiheit.ui.components.StatusBadge
import com.example.internet_freiheit.ui.theme.InternetFreiheitThemeExtras

/** Release PIN for remote special allowances: set, change or remove. */
@Composable
internal fun ReleasePinCard(
    isConfigured: Boolean,
    onSet: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = InternetFreiheitThemeExtras.statusColors
    var confirmRemove by remember { mutableStateOf(false) }
    SectionCard(
        icon = Icons.Outlined.LockOpen,
        title = stringResource(R.string.release_pin_title),
        subtitle = stringResource(R.string.release_pin_card_body),
        trailing = {
            StatusBadge(
                text = stringResource(if (isConfigured) R.string.release_pin_status_set else R.string.release_pin_status_none),
                containerColor = if (isConfigured) colors.allowedContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = if (isConfigured) colors.onAllowedContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    ) {
        Row(
            modifier = Modifier.align(Alignment.End),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isConfigured) {
                TextButton(onClick = { confirmRemove = true }) { Text(stringResource(R.string.release_pin_remove)) }
            }
            FilledTonalButton(onClick = onSet) {
                Text(stringResource(if (isConfigured) R.string.release_pin_change else R.string.release_pin_set))
            }
        }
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
        null -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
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
