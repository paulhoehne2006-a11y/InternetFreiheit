package com.example.internet_freiheit.ui.parent.protection

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.internet_freiheit.R
import com.example.internet_freiheit.ui.components.SectionCard
import com.example.internet_freiheit.ui.components.StatusBadge
import com.example.internet_freiheit.ui.permissions.ProtectionItem
import com.example.internet_freiheit.ui.permissions.icon
import com.example.internet_freiheit.ui.parent.remote.RemoteControlSection
import com.example.internet_freiheit.ui.permissions.openSystemScreen
import com.example.internet_freiheit.ui.permissions.rememberProtectionItemLauncher
import com.example.internet_freiheit.ui.theme.InternetFreiheitThemeExtras

@Composable
fun ProtectionTab(
    onChangePin: () -> Unit,
    viewModel: ProtectionViewModel = hiltViewModel(),
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val releaseMethod by viewModel.releaseMethod.collectAsStateWithLifecycle()
    val breakReminderEnabled by viewModel.breakReminderEnabled.collectAsStateWithLifecycle()
    val releasePinDialog by viewModel.releasePinDialog.collectAsStateWithLifecycle()
    val authenticatorDialog by viewModel.authenticatorDialog.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    val onSetUp = rememberProtectionItemLauncher(
        onBeforeSystemScreen = viewModel::onOpeningSystemScreen,
        onResult = viewModel::refresh,
    )

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val current = status
            item { GroupTitle(stringResource(R.string.protection_group_device)) }
            if (current?.vpnLockdownEnabled == true) {
                item {
                    val colors = InternetFreiheitThemeExtras.statusColors
                    SectionCard(
                        icon = Icons.Outlined.WarningAmber,
                        title = stringResource(R.string.protection_vpn_lockdown_title),
                        subtitle = stringResource(R.string.protection_vpn_lockdown_body),
                        iconContainerColor = colors.blockedContainer,
                        iconContentColor = colors.onBlockedContainer,
                    ) {
                        FilledTonalButton(
                            onClick = {
                                viewModel.onOpeningSystemScreen()
                                context.openSystemScreen(Intent(Settings.ACTION_VPN_SETTINGS))
                            },
                            modifier = Modifier.align(Alignment.End),
                        ) { Text(stringResource(R.string.protection_open_vpn_settings)) }
                    }
                }
            }
            if (current != null) {
                items(ProtectionItem.entries) { item ->
                    ProtectionItemCard(item, item.isGranted(current), onSetUp = { onSetUp(item) })
                }
            }
            // The lockdown warning above already leads to the VPN settings.
            if (current?.vpnLockdownEnabled != true) {
                item {
                    SectionCard(
                        icon = Icons.Outlined.VpnKey,
                        title = stringResource(R.string.protection_always_on_title),
                        subtitle = stringResource(R.string.protection_always_on_body),
                    ) {
                        OutlinedButton(
                            onClick = {
                                viewModel.onOpeningSystemScreen()
                                context.openSystemScreen(Intent(Settings.ACTION_VPN_SETTINGS))
                            },
                            modifier = Modifier.align(Alignment.End),
                        ) { Text(stringResource(R.string.protection_open_vpn_settings)) }
                    }
                }
            }
            item { GroupTitle(stringResource(R.string.protection_group_parents)) }
            item {
                SectionCard(
                    icon = Icons.Outlined.Password,
                    title = stringResource(R.string.protection_change_pin_title),
                    subtitle = stringResource(R.string.protection_change_pin_body),
                ) {
                    FilledTonalButton(onClick = onChangePin, modifier = Modifier.align(Alignment.End)) {
                        Text(stringResource(R.string.protection_change_pin_action))
                    }
                }
            }
            item {
                ReleasePinCard(
                    method = releaseMethod,
                    onSetPin = viewModel::openReleasePinDialog,
                    onSetUpAuthenticator = viewModel::openAuthenticatorSetup,
                    onRemove = viewModel::removeReleasePin,
                )
            }
            item { RemoteControlSection() }
            item { GroupTitle(stringResource(R.string.protection_group_child)) }
            item {
                SectionCard(
                    icon = Icons.Outlined.SelfImprovement,
                    title = stringResource(R.string.protection_break_title),
                    subtitle = stringResource(R.string.protection_break_body),
                    trailing = { Switch(checked = breakReminderEnabled, onCheckedChange = viewModel::setBreakReminder) },
                )
            }
            item { GroupTitle(stringResource(R.string.protection_group_info)) }
            item {
                SectionCard(
                    icon = Icons.Outlined.Info,
                    title = stringResource(R.string.protection_limits_title),
                    subtitle = stringResource(R.string.protection_limits_body),
                )
            }
        }
    }
    releasePinDialog?.let { dialog ->
        ReleasePinDialog(
            state = dialog,
            onSave = viewModel::saveReleasePin,
            onDismiss = viewModel::closeReleasePinDialog,
        )
    }
    authenticatorDialog?.let { dialog ->
        AuthenticatorSetupDialog(
            state = dialog,
            onConfirm = viewModel::confirmAuthenticator,
            onDismiss = viewModel::closeAuthenticatorSetup,
        )
    }
}

@Composable
private fun ProtectionItemCard(item: ProtectionItem, granted: Boolean, onSetUp: () -> Unit) {
    val colors = InternetFreiheitThemeExtras.statusColors
    SectionCard(
        icon = item.icon,
        title = stringResource(item.titleRes),
        subtitle = stringResource(item.descriptionRes),
        iconContainerColor = if (granted) colors.allowedContainer else colors.limitedContainer,
        iconContentColor = if (granted) colors.onAllowedContainer else colors.onLimitedContainer,
    ) {
        if (granted) {
            StatusBadge(
                text = stringResource(R.string.protection_status_active),
                containerColor = colors.allowedContainer,
                contentColor = colors.onAllowedContainer,
            )
        } else {
            FilledTonalButton(onClick = onSetUp, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.action_set_up))
            }
        }
        if (!granted && item == ProtectionItem.ACCESSIBILITY) {
            Text(
                text = stringResource(R.string.protection_accessibility_restricted_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun GroupTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .padding(top = 8.dp, start = 4.dp)
            .semantics { heading() },
    )
}
