package com.example.internet_freiheit.ui.parent.remote

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.PhoneIphone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.RemoteConfig
import com.example.internet_freiheit.domain.model.RemoteConnection
import com.example.internet_freiheit.domain.model.RemoteControlPolicy
import com.example.internet_freiheit.ui.components.ConfirmDialog
import com.example.internet_freiheit.ui.components.SectionCard
import com.example.internet_freiheit.ui.components.StatusBadge
import com.example.internet_freiheit.ui.theme.InternetFreiheitThemeExtras
import com.example.internet_freiheit.ui.common.reportsUserActivity

/** Optional remote control from the parent's iPhone: pair, show the pairing data, switch off. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemoteControlSection(viewModel: RemoteControlViewModel = hiltViewModel()) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val detailsOpen by viewModel.detailsOpen.collectAsStateWithLifecycle()
    val isPairing by viewModel.isPairing.collectAsStateWithLifecycle()
    val isSavingServer by viewModel.isSavingServer.collectAsStateWithLifecycle()
    val serverUrlError by viewModel.serverUrlError.collectAsStateWithLifecycle()
    val serverUrlSaved by viewModel.serverUrlSaved.collectAsStateWithLifecycle()
    var confirmRepair by rememberSaveable { mutableStateOf(false) }
    var confirmDisable by rememberSaveable { mutableStateOf(false) }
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
                TextButton(
                    onClick = { confirmDisable = true },
                    enabled = !isPairing,
                ) { Text(stringResource(R.string.remote_disable)) }
                TextButton(
                    onClick = { confirmRepair = true },
                    enabled = !isPairing,
                ) { Text(stringResource(R.string.remote_repair)) }
                FilledTonalButton(
                    onClick = viewModel::showDetails,
                    enabled = !isPairing,
                ) { Text(stringResource(R.string.remote_show)) }
            } else {
                FilledTonalButton(
                    onClick = { viewModel.pair() },
                    enabled = !isPairing,
                ) {
                    if (isPairing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.size(8.dp))
                    }
                    Text(stringResource(R.string.remote_set_up))
                }
            }
        }
    }

    val current = config
    // A new server breaks the shortcut already set up on the iPhone, so ask first.
    var pendingServerUrl by rememberSaveable { mutableStateOf<String?>(null) }
    if (detailsOpen && current != null) {
        RemoteControlDialog(
            config = current,
            isSavingServer = isSavingServer,
            serverUrlError = serverUrlError,
            serverUrlSaved = serverUrlSaved,
            onSaveServerUrl = { pendingServerUrl = it },
            onServerUrlInputChange = viewModel::clearServerUrlFeedback,
            onDismiss = viewModel::closeDetails,
        )
    }
    pendingServerUrl?.let { url ->
        ConfirmDialog(
            title = stringResource(R.string.remote_server_change_title),
            text = stringResource(R.string.remote_server_change_confirm),
            confirmLabel = stringResource(R.string.action_save),
            onConfirm = {
                pendingServerUrl = null
                viewModel.updateServerUrl(url)
            },
            onDismiss = { pendingServerUrl = null },
        )
    }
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

/** The two values the iPhone shortcut needs, optional custom server, plus the short instructions. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemoteControlDialog(
    config: RemoteConfig,
    isSavingServer: Boolean,
    serverUrlError: Int?,
    serverUrlSaved: Boolean,
    onSaveServerUrl: (String) -> Unit,
    onServerUrlInputChange: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val shareText = stringResource(R.string.remote_share_text, config.publishUrl, config.secret)
    val steps = stringArrayResource(R.array.remote_steps)
    var serverSectionExpanded by rememberSaveable { mutableStateOf(config.serverUrl != RemoteControlPolicy.SERVER) }
    var serverUrlInput by rememberSaveable(config.serverUrl) { mutableStateOf(config.serverUrl) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.reportsUserActivity(),
        icon = { Icon(Icons.Outlined.PhoneIphone, contentDescription = null) },
        title = { Text(stringResource(R.string.remote_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(stringResource(R.string.remote_dialog_body), style = MaterialTheme.typography.bodyMedium)
                PairingValue(
                    label = stringResource(R.string.remote_url_label),
                    value = config.publishUrl,
                    sensitive = false,
                )
                PairingValue(
                    label = stringResource(R.string.remote_secret_label),
                    value = config.secret,
                    sensitive = true,
                )
                Text(
                    stringResource(R.string.remote_secret_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .clickable(role = Role.Button) { serverSectionExpanded = !serverSectionExpanded }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.remote_custom_server_toggle),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = if (serverSectionExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AnimatedVisibility(visible = serverSectionExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = serverUrlInput,
                            onValueChange = { value ->
                                serverUrlInput = value
                                onServerUrlInputChange()
                            },
                            label = { Text(stringResource(R.string.remote_server_url_label)) },
                            placeholder = { Text(RemoteControlPolicy.SERVER) },
                            singleLine = true,
                            isError = serverUrlError != null,
                            supportingText = {
                                when {
                                    serverUrlError != null -> Text(
                                        text = stringResource(serverUrlError),
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                                    )
                                    serverUrlSaved -> Text(
                                        text = stringResource(R.string.remote_server_url_saved),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    )
                                    else -> Text(stringResource(R.string.remote_server_url_hint))
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (config.serverUrl != RemoteControlPolicy.SERVER) {
                                TextButton(
                                    onClick = {
                                        serverUrlInput = RemoteControlPolicy.SERVER
                                        onSaveServerUrl(RemoteControlPolicy.SERVER)
                                    },
                                    enabled = !isSavingServer,
                                ) { Text(stringResource(R.string.remote_server_reset)) }
                            }
                            FilledTonalButton(
                                onClick = { onSaveServerUrl(serverUrlInput) },
                                enabled = !isSavingServer && serverUrlInput.trim() != config.serverUrl,
                            ) {
                                if (isSavingServer) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.size(8.dp))
                                }
                                Text(stringResource(R.string.action_save))
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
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
private fun PairingValue(label: String, value: String, sensitive: Boolean) {
    val context = LocalContext.current
    var copied by remember(value) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    if (copyToClipboard(context, label, value, sensitive)) {
                        copied = true
                    }
                },
            ) {
                Icon(
                    imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(stringResource(if (copied) R.string.remote_copied else R.string.remote_copy))
            }
        }
        SelectionContainer {
            Text(value, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** Copies [value] to the clipboard; marks secrets sensitive on Android 13+ so the preview stays hidden. */
private fun copyToClipboard(context: Context, label: String, value: String, sensitive: Boolean): Boolean {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    val clip = ClipData.newPlainText(label, value).apply {
        if (sensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
    }
    clipboard.setPrimaryClip(clip)
    return true
}
