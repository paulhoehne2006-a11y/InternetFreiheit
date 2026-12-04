package com.example.internet_freiheit.ui.parent.dashboard

import com.example.internet_freiheit.ui.components.ConfirmDialog
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PublicOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.internet_freiheit.R
import com.example.internet_freiheit.ui.components.SectionCard
import com.example.internet_freiheit.ui.theme.InternetFreiheitThemeExtras

@Composable
internal fun InternetCard(uiState: DashboardUiState, onBlockAllInternetChange: (Boolean) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val colors = InternetFreiheitThemeExtras.statusColors
    var confirmBlock by remember { mutableStateOf(false) }
    if (confirmBlock) {
        // Cutting every app off the network is drastic, so it is never one accidental tap away.
        ConfirmDialog(
            title = stringResource(R.string.internet_block_all_confirm_title),
            text = stringResource(R.string.internet_block_all_confirm_body),
            confirmLabel = stringResource(R.string.internet_block_all_confirm),
            onConfirm = {
                confirmBlock = false
                haptic.performHapticFeedback(HapticFeedbackType.ToggleOn)
                onBlockAllInternetChange(true)
            },
            onDismiss = { confirmBlock = false },
        )
    }
    SectionCard(
        icon = Icons.Outlined.PublicOff,
        title = stringResource(R.string.internet_block_all),
        subtitle = stringResource(R.string.internet_block_all_body),
        iconContainerColor = if (uiState.blockAllInternet) colors.blockedContainer else MaterialTheme.colorScheme.secondaryContainer,
        iconContentColor = if (uiState.blockAllInternet) colors.onBlockedContainer else MaterialTheme.colorScheme.onSecondaryContainer,
        trailing = {
            val switchLabel = stringResource(R.string.internet_block_all)
            Switch(
                modifier = Modifier.semantics { contentDescription = switchLabel },
                checked = uiState.blockAllInternet,
                onCheckedChange = { blocked ->
                    if (blocked) {
                        confirmBlock = true
                    } else {
                        haptic.performHapticFeedback(HapticFeedbackType.ToggleOff)
                        onBlockAllInternetChange(false)
                    }
                },
            )
        },
    ) {
        Text(
            text = stringResource(R.string.internet_blocked_apps_count, uiState.internetBlockedAppCount),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
