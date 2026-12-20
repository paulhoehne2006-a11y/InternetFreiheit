package com.example.internet_freiheit.ui.parent.log

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PhoneIphone
import androidx.compose.material.icons.outlined.PhonelinkErase
import androidx.compose.material.icons.outlined.PictureInPicture
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VpnLock
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.ui.components.ConfirmDialog
import com.example.internet_freiheit.ui.theme.InternetFreiheitThemeExtras

private enum class TamperSeverity { INCIDENT, INFO }

private enum class TamperLogFilter(@param:StringRes val labelRes: Int) {
    ALL(R.string.tamper_log_filter_all),
    INCIDENTS(R.string.tamper_log_filter_incidents),
}

@Composable
fun TamperLogTab(viewModel: TamperLogViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showClearDialog by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(TamperLogFilter.ALL) }

    val visibleEntries = remember(uiState.entries, filter) {
        when (filter) {
            TamperLogFilter.ALL -> uiState.entries
            TamperLogFilter.INCIDENTS -> uiState.entries.filter { it.type.severity() == TamperSeverity.INCIDENT }
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when {
            uiState.isLoading -> CircularProgressIndicator(Modifier.padding(32.dp))
            uiState.entries.isEmpty() -> Text(
                text = stringResource(R.string.tamper_log_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(32.dp),
            )
            else -> LazyColumn(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TamperLogFilter.entries.forEach { option ->
                            val selected = filter == option
                            FilterChip(
                                selected = selected,
                                onClick = { filter = option },
                                label = { Text(stringResource(option.labelRes)) },
                                leadingIcon = if (selected) {
                                    {
                                        Icon(
                                            Icons.Outlined.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(FilterChipDefaults.IconSize),
                                        )
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = pluralStringResource(R.plurals.tamper_log_count, visibleEntries.size, visibleEntries.size),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { showClearDialog = true }) {
                            Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(stringResource(R.string.tamper_log_clear))
                        }
                    }
                }
                if (visibleEntries.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.tamper_log_no_incidents),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 20.dp),
                        )
                    }
                } else {
                    items(visibleEntries, key = { it.id }) { entry -> TamperLogRow(entry) }
                }
            }
        }
    }

    if (showClearDialog) {
        ConfirmDialog(
            title = stringResource(R.string.tamper_log_clear),
            text = stringResource(R.string.tamper_log_clear_confirm),
            confirmLabel = stringResource(R.string.tamper_log_clear),
            onConfirm = {
                showClearDialog = false
                viewModel.clear()
            },
            onDismiss = { showClearDialog = false },
        )
    }
}

@Composable
private fun TamperLogRow(item: TamperLogItemUi) {
    val colors = InternetFreiheitThemeExtras.statusColors
    val isIncident = item.type.severity() == TamperSeverity.INCIDENT
    val containerColor = if (isIncident) colors.blockedContainer else MaterialTheme.colorScheme.surfaceContainerHighest
    val contentColor = if (isIncident) colors.onBlockedContainer else MaterialTheme.colorScheme.onSurfaceVariant
    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = containerColor,
                contentColor = contentColor,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(item.type.icon(), contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.size(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = stringResource(item.type.labelRes()), style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = item.details?.let { "${item.timestamp} · $it" } ?: item.timestamp,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun TamperEventType.severity(): TamperSeverity = when (this) {
    TamperEventType.SPECIAL_ALLOWANCE_GRANTED,
    TamperEventType.REMOTE_COMMAND,
    TamperEventType.DEVICE_REBOOT,
    TamperEventType.RECOVERY_CODE_USED,
    -> TamperSeverity.INFO
    TamperEventType.WRONG_PIN,
    TamperEventType.WRONG_RECOVERY_CODE,
    TamperEventType.PIN_LOCKOUT,
    TamperEventType.SETTINGS_ACCESS_BLOCKED,
    TamperEventType.DEVICE_ADMIN_DISABLE_REQUESTED,
    TamperEventType.DEVICE_ADMIN_DISABLED,
    TamperEventType.ACCESSIBILITY_SERVICE_DISABLED,
    TamperEventType.VPN_REVOKED,
    TamperEventType.APP_STOP_ATTEMPT,
    TamperEventType.SYSTEM_TIME_CHANGED,
    TamperEventType.MULTI_WINDOW_BLOCKED,
    TamperEventType.WRONG_RELEASE_PIN,
    TamperEventType.REMOTE_COMMAND_REJECTED,
    TamperEventType.PROTECTED_DATA_RESET,
    TamperEventType.PIN_DISABLED,
    TamperEventType.UNGUARDED_BOOT_DETECTED,
    TamperEventType.GUARD_STATE_RESET,
    -> TamperSeverity.INCIDENT
}

@StringRes
private fun TamperEventType.labelRes(): Int = when (this) {
    TamperEventType.WRONG_PIN -> R.string.tamper_wrong_pin
    TamperEventType.WRONG_RECOVERY_CODE -> R.string.tamper_wrong_recovery_code
    TamperEventType.PIN_LOCKOUT -> R.string.tamper_pin_lockout
    TamperEventType.RECOVERY_CODE_USED -> R.string.tamper_recovery_code_used
    TamperEventType.SETTINGS_ACCESS_BLOCKED -> R.string.tamper_settings_access_blocked
    TamperEventType.DEVICE_ADMIN_DISABLE_REQUESTED -> R.string.tamper_device_admin_disable_requested
    TamperEventType.DEVICE_ADMIN_DISABLED -> R.string.tamper_device_admin_disabled
    TamperEventType.ACCESSIBILITY_SERVICE_DISABLED -> R.string.tamper_accessibility_disabled
    TamperEventType.VPN_REVOKED -> R.string.tamper_vpn_revoked
    TamperEventType.APP_STOP_ATTEMPT -> R.string.tamper_app_stop_attempt
    TamperEventType.DEVICE_REBOOT -> R.string.tamper_device_reboot
    TamperEventType.SYSTEM_TIME_CHANGED -> R.string.tamper_system_time_changed
    TamperEventType.MULTI_WINDOW_BLOCKED -> R.string.tamper_multi_window_blocked
    TamperEventType.WRONG_RELEASE_PIN -> R.string.tamper_wrong_release_pin
    TamperEventType.SPECIAL_ALLOWANCE_GRANTED -> R.string.tamper_special_allowance_granted
    TamperEventType.REMOTE_COMMAND -> R.string.tamper_remote_command
    TamperEventType.REMOTE_COMMAND_REJECTED -> R.string.tamper_remote_command_rejected
    TamperEventType.PROTECTED_DATA_RESET -> R.string.tamper_protected_data_reset
    TamperEventType.PIN_DISABLED -> R.string.tamper_pin_disabled
    TamperEventType.UNGUARDED_BOOT_DETECTED -> R.string.tamper_unguarded_boot_detected
    TamperEventType.GUARD_STATE_RESET -> R.string.tamper_guard_state_reset
}

private fun TamperEventType.icon(): ImageVector = when (this) {
    TamperEventType.WRONG_PIN, TamperEventType.PIN_LOCKOUT, TamperEventType.PIN_DISABLED -> Icons.Outlined.Lock
    TamperEventType.WRONG_RECOVERY_CODE, TamperEventType.RECOVERY_CODE_USED -> Icons.Outlined.Key
    TamperEventType.SETTINGS_ACCESS_BLOCKED -> Icons.Outlined.Settings
    TamperEventType.DEVICE_ADMIN_DISABLE_REQUESTED, TamperEventType.DEVICE_ADMIN_DISABLED -> Icons.Outlined.AdminPanelSettings
    TamperEventType.ACCESSIBILITY_SERVICE_DISABLED -> Icons.Outlined.WarningAmber
    TamperEventType.VPN_REVOKED -> Icons.Outlined.VpnLock
    TamperEventType.APP_STOP_ATTEMPT -> Icons.Outlined.PhonelinkErase
    TamperEventType.DEVICE_REBOOT -> Icons.Outlined.RestartAlt
    TamperEventType.SYSTEM_TIME_CHANGED -> Icons.Outlined.Schedule
    TamperEventType.MULTI_WINDOW_BLOCKED -> Icons.Outlined.PictureInPicture
    TamperEventType.WRONG_RELEASE_PIN -> Icons.Outlined.Lock
    TamperEventType.SPECIAL_ALLOWANCE_GRANTED -> Icons.Outlined.LockOpen
    TamperEventType.REMOTE_COMMAND -> Icons.Outlined.PhoneIphone
    TamperEventType.REMOTE_COMMAND_REJECTED,
    TamperEventType.PROTECTED_DATA_RESET,
    TamperEventType.UNGUARDED_BOOT_DETECTED,
    TamperEventType.GUARD_STATE_RESET,
    -> Icons.Outlined.WarningAmber
}
