package com.example.internet_freiheit.ui.parent.remote

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhoneIphone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.RemoteConfig
import com.example.internet_freiheit.domain.model.RemoteConnection
import com.example.internet_freiheit.ui.components.ConfirmDialog
import com.example.internet_freiheit.ui.components.SectionCard
import com.example.internet_freiheit.ui.components.StatusBadge
import com.example.internet_freiheit.ui.theme.InternetFreiheitThemeExtras

/** Optional remote control from the parent's iPhone: pair, show the pairing data, switch off. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemoteControlSection(viewModel: RemoteControlViewModel = hiltViewModel()) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val detailsOpen by viewModel.detailsOpen.collectAsStateWithLifecycle()
    var confirmRepair by remember { mutableStateOf(false) }
    var confirmDisable by remember { mutableStateOf(false) }
    val colors = InternetFreiheitThemeExtras.statusColors
    val paired = config != null
    val connected = paired && connection == RemoteConnection.CONNECTED

    SectionCard(
        icon = Icons.Outlined.PhoneIphone,
        title = stringResource(R.string.remote_title),
        subtitle = stringResource(if (paired) R.string.remote_body_paired else R.string.remote_body),
        trailing = {
            StatusBadge(
                text = stringResource(
                    when {
                        !paired -> R.string.remote_status_off
                        connection == RemoteConnection.CONNECTED -> R.string.remote_status_connected
                        connection == RemoteConnection.OFFLINE -> R.string.remote_status_offline
                        else -> R.string.remote_status_connecting
                    },
                ),
                containerColor = if (connected) colors.allowedContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = if (connected) colors.onAllowedContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    ) {
        FlowRow(
            modifier = Modifier.align(Alignment.End),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            if (paired) {
                TextButton(onClick = { confirmDisable = true }) { Text(stringResource(R.string.remote_disable)) }
                TextButton(onClick = { confirmRepair = true }) { Text(stringResource(R.string.remote_repair)) }
                FilledTonalButton(onClick = viewModel::showDetails) { Text(stringResource(R.string.remote_show)) }
            } else {
                FilledTonalButton(onClick = viewModel::pair) { Text(stringResource(R.string.remote_set_up)) }
            }
        }
    }

    val current = config
    if (detailsOpen && current != null) RemoteControlDialog(current, onDismiss = viewModel::closeDetails)
    if (confirmRepair) {
        ConfirmDialog(
            title = stringResource(R.string.remote_repair),
            text = stringResource(R.string.remote_repair_confirm),
            confirmLabel = stringResource(R.string.remote_repair),
            onConfirm = {
                confirmRepair = false
                viewModel.pair()
            },
            onDismiss = { confirmRepair = false },
        )
    }
    if (confirmDisable) {
        ConfirmDialog(
            title = stringResource(R.string.remote_disable),
            text = stringResource(R.string.remote_disable_confirm),
            confirmLabel = stringResource(R.string.remote_disable),
            onConfirm = {
                confirmDisable = false
                viewModel.disable()
            },
            onDismiss = { confirmDisable = false },
        )
    }
}

/** The two values the iPhone shortcut needs, plus the short version of the instructions. */
@Composable
private fun RemoteControlDialog(config: RemoteConfig, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val shareText = stringResource(R.string.remote_share_text, config.publishUrl, config.secret)
    val steps = stringArrayResource(R.array.remote_steps)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.PhoneIphone, contentDescription = null) },
        title = { Text(stringResource(R.string.remote_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(stringResource(R.string.remote_dialog_body), style = MaterialTheme.typography.bodyMedium)
                PairingValue(stringResource(R.string.remote_url_label), config.publishUrl)
                PairingValue(stringResource(R.string.remote_secret_label), config.secret)
                Text(
                    stringResource(R.string.remote_secret_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(stringResource(R.string.remote_steps_title), style = MaterialTheme.typography.titleSmall)
                steps.forEachIndexed { index, step ->
                    Text("${index + 1}. $step", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) } },
        dismissButton = {
            TextButton(
                onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText)
                    context.startActivity(Intent.createChooser(send, null))
                },
            ) { Text(stringResource(R.string.remote_share)) }
        },
    )
}

@Composable
private fun PairingValue(label: String, value: String) {
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SelectionContainer {
            Text(value, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
