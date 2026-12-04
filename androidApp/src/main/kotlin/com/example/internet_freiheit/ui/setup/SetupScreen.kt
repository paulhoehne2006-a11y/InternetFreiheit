package com.example.internet_freiheit.ui.setup

import com.example.internet_freiheit.ui.permissions.howToRes
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.ProtectionStatus
import com.example.internet_freiheit.ui.components.StatusBadge
import com.example.internet_freiheit.ui.permissions.ProtectionItem
import com.example.internet_freiheit.ui.permissions.icon
import com.example.internet_freiheit.ui.permissions.rememberProtectionItemLauncher
import com.example.internet_freiheit.ui.theme.InternetFreiheitTheme
import com.example.internet_freiheit.ui.parent.remote.RemoteControlSection
import com.example.internet_freiheit.ui.theme.InternetFreiheitThemeExtras

@Composable
fun SetupRoute(
    onCreatePin: () -> Unit,
    onFinished: () -> Unit,
    viewModel: SetupViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    LaunchedEffect(uiState.isCompleted) { if (uiState.isCompleted) onFinished() }
    val launch = rememberProtectionItemLauncher(
        onBeforeSystemScreen = viewModel::onOpeningSystemScreen,
        onResult = viewModel::refresh,
    )
    BackHandler(enabled = uiState.canGoBack, onBack = viewModel::back)

    SetupScreen(
        uiState = uiState,
        onCreatePin = onCreatePin,
        onGrant = launch,
        onNext = viewModel::next,
        onBack = viewModel::back,
        onFinish = viewModel::finish,
    )
}

@Composable
fun SetupScreen(
    uiState: SetupUiState,
    onCreatePin: () -> Unit,
    onGrant: (ProtectionItem) -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onFinish: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (uiState.isLoading) {
                CircularProgressIndicator(Modifier.padding(top = 96.dp))
                return@Box
            }
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
            ) {
                if (uiState.step !is SetupStep.Welcome) StepProgress(uiState)
                AnimatedContent(
                    targetState = uiState.step,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "setupStep",
                    modifier = Modifier.weight(1f),
                ) { step ->
                    when (step) {
                        SetupStep.Welcome -> WelcomeStep(uiState.protectedDataWasReset, onCreatePin)
                        is SetupStep.Permission -> PermissionStep(
                            item = step.item,
                            granted = uiState.status?.let(step.item.isGranted) == true,
                            canGoBack = uiState.canGoBack,
                            onGrant = { onGrant(step.item) },
                            onNext = onNext,
                            onBack = onBack,
                        )
                        SetupStep.Done -> DoneStep(uiState, onBack = onBack, onFinish = onFinish)
                    }
                }
            }
        }
    }
}

@Composable
private fun StepProgress(uiState: SetupUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
        Text(
            text = stringResource(R.string.setup_step_progress, uiState.stepNumber, SetupFlow.STEP_COUNT),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinearProgressIndicator(
            progress = { uiState.stepNumber.toFloat() / SetupFlow.STEP_COUNT },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun StepLayout(
    icon: ImageVector,
    iconContainer: Color,
    iconContent: Color,
    title: String,
    body: String,
    actions: @Composable () -> Unit,
    extra: @Composable () -> Unit = {},
) {
    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(CircleShape)
                    .background(iconContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = iconContent, modifier = Modifier.size(44.dp))
            }
            Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(
                body,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            extra()
        }
        Spacer(Modifier.height(16.dp))
        actions()
    }
}

@Composable
private fun WelcomeStep(protectedDataWasReset: Boolean, onCreatePin: () -> Unit) {
    StepLayout(
        icon = Icons.Outlined.Shield,
        iconContainer = MaterialTheme.colorScheme.primaryContainer,
        iconContent = MaterialTheme.colorScheme.onPrimaryContainer,
        title = stringResource(R.string.setup_welcome_title),
        body = stringResource(R.string.setup_welcome_body),
        extra = {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(top = 8.dp).fillMaxWidth(),
            ) {
                if (protectedDataWasReset) {
                    Text(
                        text = stringResource(R.string.setup_data_reset_notice),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                WelcomePoint(Icons.Outlined.Password, stringResource(R.string.setup_welcome_point_pin))
                WelcomePoint(Icons.Outlined.Shield, stringResource(R.string.setup_welcome_point_permissions))
                WelcomePoint(Icons.Outlined.Apps, stringResource(R.string.setup_welcome_point_rules))
            }
        },
        actions = {
            Button(onClick = onCreatePin, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.setup_start))
            }
        },
    )
}

@Composable
private fun WelcomePoint(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun PermissionStep(
    item: ProtectionItem,
    granted: Boolean,
    canGoBack: Boolean,
    onGrant: () -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = InternetFreiheitThemeExtras.statusColors
    StepLayout(
        icon = item.icon,
        iconContainer = if (granted) colors.allowedContainer else MaterialTheme.colorScheme.secondaryContainer,
        iconContent = if (granted) colors.onAllowedContainer else MaterialTheme.colorScheme.onSecondaryContainer,
        title = stringResource(item.titleRes),
        body = stringResource(item.descriptionRes),
        extra = {
            if (granted) {
                StatusBadge(
                    text = stringResource(R.string.setup_granted),
                    containerColor = colors.allowedContainer,
                    contentColor = colors.onAllowedContainer,
                )
            } else {
                StatusBadge(
                    text = stringResource(if (item.isRequired) R.string.setup_required else R.string.setup_optional),
                    containerColor = if (item.isRequired) colors.limitedContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = if (item.isRequired) colors.onLimitedContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (item.isRequired) HintText(stringResource(R.string.setup_required_hint))
                HintText(stringResource(item.howToRes))
                if (item == ProtectionItem.ACCESSIBILITY) HintText(stringResource(R.string.protection_accessibility_restricted_hint))
            }
        },
        actions = {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                if (canGoBack) TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) }
                Spacer(Modifier.weight(1f))
                when {
                    granted -> Button(onClick = onNext) { Text(stringResource(R.string.action_next)) }
                    item.isRequired -> Button(onClick = onGrant) { Text(stringResource(R.string.setup_grant)) }
                    else -> {
                        TextButton(onClick = onNext) { Text(stringResource(R.string.setup_skip)) }
                        Spacer(Modifier.size(8.dp))
                        Button(onClick = onGrant) { Text(stringResource(R.string.setup_grant)) }
                    }
                }
            }
        },
    )
}

@Composable
private fun HintText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun DoneStep(uiState: SetupUiState, onBack: () -> Unit, onFinish: () -> Unit) {
    val colors = InternetFreiheitThemeExtras.statusColors
    val missingNames = uiState.missingOptional.map { stringResource(it.titleRes) }
    StepLayout(
        icon = Icons.Outlined.CheckCircle,
        iconContainer = colors.allowedContainer,
        iconContent = colors.onAllowedContainer,
        title = stringResource(R.string.setup_done_title),
        body = stringResource(R.string.setup_done_body),
        extra = {
            if (missingNames.isNotEmpty()) HintText(stringResource(R.string.setup_done_skipped, missingNames.joinToString()))
            if (!LocalInspectionMode.current) RemoteControlSection()
        },
        actions = {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) }
                Spacer(Modifier.weight(1f))
                Button(onClick = onFinish, enabled = uiState.canFinish) { Text(stringResource(R.string.setup_finish)) }
            }
        },
    )
}

private val PreviewStatus = ProtectionStatus(
    accessibilityServiceEnabled = true,
    usageAccessGranted = false,
    deviceAdminActive = false,
    overlayPermissionGranted = false,
    notificationsGranted = true,
    batteryOptimizationIgnored = false,
    vpnPermissionGranted = false,
)

@Preview
@Composable
private fun SetupWelcomePreview() {
    InternetFreiheitTheme {
        SetupScreen(SetupUiState(isLoading = false), {}, {}, {}, {}, {})
    }
}

@Preview
@Composable
private fun SetupPermissionPreview() {
    InternetFreiheitTheme {
        SetupScreen(
            SetupUiState(isLoading = false, step = SetupStep.Permission(ProtectionItem.USAGE_ACCESS), status = PreviewStatus),
            {}, {}, {}, {}, {},
        )
    }
}
