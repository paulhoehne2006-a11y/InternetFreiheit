package com.example.internet_freiheit.ui.parent.protection

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.ProtectionSettings
import com.example.internet_freiheit.ui.common.LocalSnackbarHostState
import com.example.internet_freiheit.ui.common.UiMessageEffect
import com.example.internet_freiheit.ui.common.labelRes
import com.example.internet_freiheit.ui.components.SectionCard
import com.example.internet_freiheit.ui.components.StatusBadge
import com.example.internet_freiheit.ui.parent.remote.RemoteControlSection
import com.example.internet_freiheit.ui.permissions.ProtectionItem
import com.example.internet_freiheit.ui.permissions.icon
import com.example.internet_freiheit.ui.permissions.openSystemScreen
import com.example.internet_freiheit.ui.permissions.rememberProtectionItemLauncher
import com.example.internet_freiheit.ui.theme.InternetFreiheitThemeExtras
import com.example.internet_freiheit.ui.common.reportsUserActivity

private val CHILD_BUDGET_CATEGORIES = listOf(
    AppCategory.GAME,
    AppCategory.SOCIAL_MEDIA,
    AppCategory.ENTERTAINMENT,
    AppCategory.BROWSER,
    AppCategory.COMMUNICATION,
)

private val CATEGORY_BUDGET_PRESETS: List<Int?> = listOf(null, 30, 45, 60, 90, 120)

@Composable
fun ProtectionTab(
    onChangePin: () -> Unit,
    viewModel: ProtectionViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.messages.current.collectAsStateWithLifecycle()
    val releasePinDialog by viewModel.releasePinDialog.collectAsStateWithLifecycle()
    val authenticatorDialog by viewModel.authenticatorDialog.collectAsStateWithLifecycle()
    var editingBudgetCategory by rememberSaveable { mutableStateOf<AppCategory?>(null) }
    val context = LocalContext.current
    UiMessageEffect(message, LocalSnackbarHostState.current, viewModel.messages::shown)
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
            val current = uiState.status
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
                items(ProtectionItem.entries, key = { it.name }) { item ->
                    ProtectionItemCard(item, item.isGranted(current), onSetUp = { onSetUp(item) })
                }
            } else {
                item(key = "status_loading") {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.padding(16.dp))
                    }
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
                    method = uiState.releaseMethod,
                    onSetPin = viewModel::openReleasePinDialog,
                    onSetUpAuthenticator = viewModel::openAuthenticatorSetup,
                    onRemove = viewModel::removeReleasePin,
                )
            }
            item { RemoteControlSection() }
            item { GroupTitle(stringResource(R.string.protection_group_child)) }
            item {
                ScreenBreakCard(
                    enabled = uiState.breakReminderEnabled,
                    useMinutes = uiState.breakUseMinutes,
                    durationMinutes = uiState.breakDurationMinutes,
                    onToggle = viewModel::setBreakReminder,
                    onPolicyChange = viewModel::setBreakPolicy,
                )
            }
            item {
                CategoryDailyBudgetsCard(
                    limits = uiState.categoryDailyLimitsMinutes,
                    onSelectCategory = { editingBudgetCategory = it },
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
    editingBudgetCategory?.let { category ->
        CategoryBudgetDialog(
            category = category,
            currentMinutes = uiState.categoryDailyLimitsMinutes[category],
            onSelect = { minutes ->
                editingBudgetCategory = null
                viewModel.setCategoryDailyLimit(category, minutes)
            },
            onDismiss = { editingBudgetCategory = null },
        )
    }
}

@Composable
private fun ScreenBreakCard(
    enabled: Boolean,
    useMinutes: Int,
    durationMinutes: Int,
    onToggle: (Boolean) -> Unit,
    onPolicyChange: (useMinutes: Int, breakMinutes: Int) -> Unit,
) {
    SectionCard(
        icon = Icons.Outlined.SelfImprovement,
        title = stringResource(R.string.protection_break_title),
        subtitle = stringResource(R.string.protection_break_body, useMinutes, durationMinutes),
        trailing = {
            val switchLabel = stringResource(R.string.protection_break_title)
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
                modifier = Modifier.semantics { contentDescription = switchLabel },
            )
        },
    ) {
        if (enabled) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            BreakOptionRow(
                label = stringResource(R.string.protection_break_use_label),
                options = ProtectionSettings.BREAK_USE_OPTIONS_MINUTES,
                selectedMinutes = useMinutes,
                onSelect = { selected ->
                    if (selected != useMinutes) onPolicyChange(selected, durationMinutes)
                },
            )
            BreakOptionRow(
                label = stringResource(R.string.protection_break_duration_label),
                options = ProtectionSettings.BREAK_DURATION_OPTIONS_MINUTES,
                selectedMinutes = durationMinutes,
                onSelect = { selected ->
                    if (selected != durationMinutes) onPolicyChange(useMinutes, selected)
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BreakOptionRow(
    label: String,
    options: List<Int>,
    selectedMinutes: Int,
    onSelect: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            options.forEach { minutes ->
                val selected = selectedMinutes == minutes
                FilterChip(
                    selected = selected,
                    onClick = { onSelect(minutes) },
                    label = { Text(stringResource(R.string.duration_minutes, minutes)) },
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
}

@Composable
private fun CategoryDailyBudgetsCard(
    limits: Map<AppCategory, Int>,
    onSelectCategory: (AppCategory) -> Unit,
) {
    SectionCard(
        icon = Icons.Outlined.HourglassBottom,
        title = stringResource(R.string.protection_category_budgets_title),
        subtitle = stringResource(R.string.protection_category_budgets_body),
    ) {
        CHILD_BUDGET_CATEGORIES.forEachIndexed { index, category ->
            if (index > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            val minutes = limits[category]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.Button) { onSelectCategory(category) }
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(category.labelRes()),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (minutes != null) {
                        stringResource(R.string.duration_minutes, minutes)
                    } else {
                        stringResource(R.string.protection_category_budget_off)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (minutes != null) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Spacer(Modifier.size(4.dp))
                Icon(
                    Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryBudgetDialog(
    category: AppCategory,
    currentMinutes: Int?,
    onSelect: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.reportsUserActivity(),
        icon = { Icon(Icons.Outlined.HourglassBottom, contentDescription = null) },
        title = {
            Text(stringResource(R.string.protection_category_budget_dialog_title, stringResource(category.labelRes())))
        },
        text = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CATEGORY_BUDGET_PRESETS.forEach { preset ->
                    val selected = currentMinutes == preset
                    FilterChip(
                        selected = selected,
                        onClick = { onSelect(preset) },
                        label = {
                            Text(
                                if (preset != null) {
                                    stringResource(R.string.duration_minutes, preset)
                                } else {
                                    stringResource(R.string.protection_category_budget_off)
                                },
                            )
                        },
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
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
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
