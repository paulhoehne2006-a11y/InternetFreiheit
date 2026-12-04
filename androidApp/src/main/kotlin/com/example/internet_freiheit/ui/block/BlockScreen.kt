package com.example.internet_freiheit.ui.block

import com.example.internet_freiheit.domain.model.RewardPolicy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.outlined.Stars
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.BlockReason
import com.example.internet_freiheit.domain.usecase.RedeemSpecialAllowanceUseCase
import com.example.internet_freiheit.ui.auth.lock.PinUnlockRoute
import com.example.internet_freiheit.ui.common.durationText
import com.example.internet_freiheit.ui.common.formatMinuteOfDay
import com.example.internet_freiheit.ui.common.labelRes
import com.example.internet_freiheit.ui.components.AppIcon


/** Content of the guard's lock overlay window. Stateless: all logic lives in the overlay manager. */
@Composable
fun BlockOverlayContent(state: BlockOverlayState, actions: BlockOverlayActions) {
    AnimatedContent(
        targetState = state.stage,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "blockStage",
    ) { stage ->
        when (stage) {
            BlockStage.MESSAGE -> BlockMessageScreen(
                uiState = state,
                onGoHome = actions::goHome,
                onParentPin = actions::requestParentPin,
                onSpecialAllowance = actions::requestSpecialAllowance,
                onOpenTasks = actions::openChildHome,
                onRedeem = actions::redeemReward,
            )
            BlockStage.RELEASE_DURATION -> SpecialAllowanceDurationScreen(
                onChoose = actions::chooseSpecialAllowanceDuration,
                onCancel = actions::cancelSpecialAllowance,
            )
            BlockStage.RELEASE_PIN -> {
                val controller = state.pinController
                if (controller != null) {
                    PinUnlockRoute(
                        controller = controller,
                        onUnlocked = actions::onSpecialAllowanceGranted,
                        onRecoveryVerified = {},
                        showRecoveryOption = false,
                        onCancel = actions::cancelSpecialAllowance,
                    )
                } else {
                    MissingControllerScreen(onBack = actions::cancelSpecialAllowance)
                }
            }
            BlockStage.PIN -> {
                val controller = state.pinController
                if (controller != null) {
                    PinUnlockRoute(
                        controller = controller,
                        onUnlocked = actions::onParentAuthenticated,
                        onRecoveryVerified = {},
                        showRecoveryOption = false,
                        onCancel = actions::cancelParentPin,
                    )
                } else {
                    MissingControllerScreen(onBack = actions::cancelParentPin)
                }
            }
            BlockStage.PARENT_OPTIONS -> ParentOptionsScreen(
                appLabel = state.appLabel?.takeIf { it.isNotBlank() } ?: stringResource(R.string.block_this_app),
                onGrant = actions::grantAllowance,
                onOpenParentArea = actions::openParentArea,
                onCancel = actions::cancelParentOptions,
            )
        }
    }
}

@Composable
private fun OverlaySurface(content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(colors.surfaceContainerLowest, colors.background, colors.surfaceContainer)))
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .padding(horizontal = 28.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // A plain background sets no content color; without this, unstyled text would be black.
            CompositionLocalProvider(LocalContentColor provides colors.onBackground) { content() }
        }
    }
}

/** Never a dead end: shown only if the PIN entry could not be prepared. */
@Composable
private fun MissingControllerScreen(onBack: () -> Unit) {
    OverlaySurface {
        CircularProgressIndicator()
        Spacer(Modifier.height(24.dp))
        TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) }
    }
}

@Composable
private fun BlockMessageScreen(
    uiState: BlockOverlayState,
    onGoHome: () -> Unit,
    onParentPin: () -> Unit,
    onSpecialAllowance: () -> Unit,
    onOpenTasks: () -> Unit,
    onRedeem: (Int) -> Unit,
) {
    val isSettings = uiState.target is BlockTarget.ProtectedSettings
    OverlaySurface {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(96.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isSettings) Icons.Outlined.Shield else uiState.reason.icon(),
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                )
            }
        }
        Spacer(Modifier.height(28.dp))
        Text(
            text = if (isSettings) stringResource(R.string.block_settings_title) else blockTitle(uiState),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = if (isSettings) stringResource(R.string.block_settings_body) else blockBody(uiState),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (
            uiState.reason is BlockReason.DailyLimitReached ||
            uiState.reason is BlockReason.CategoryLimitReached ||
            uiState.redeemSucceededMinutes != null
        ) {
            RewardOffer(uiState, onRedeem)
        }
        val target = uiState.target
        val displayLabel = uiState.appLabel?.takeIf { it.isNotBlank() }
        if (target is BlockTarget.App && displayLabel != null) {
            Spacer(Modifier.height(28.dp))
            ElevatedCard(shape = MaterialTheme.shapes.large) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(target.packageName, size = 32.dp)
                    Spacer(Modifier.size(12.dp))
                    Text(displayLabel, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        Spacer(Modifier.height(36.dp))
        if (uiState.reason is BlockReason.TasksOpen) {
            // The way out of this lock: straight to the list of open tasks.
            Button(
                onClick = onOpenTasks,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
            ) {
                Icon(Icons.Outlined.TaskAlt, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.block_open_tasks))
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = onGoHome,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
            ) { Text(stringResource(R.string.block_go_home)) }
        } else {
            Button(
                onClick = onGoHome,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
            ) { Text(stringResource(R.string.block_go_home)) }
            if (uiState.reason is BlockReason.DailyLimitReached || uiState.reason is BlockReason.CategoryLimitReached) {
                // Bonus tasks earn minutes that lift a used-up limit.
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onOpenTasks,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp),
                ) {
                    Icon(Icons.Outlined.TaskAlt, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.block_open_tasks))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onParentPin) {
                Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.block_parent_pin))
            }
            if (uiState.releaseAvailable && !isSettings && uiState.specialAllowanceHelps) {
                TextButton(onClick = onSpecialAllowance) {
                    Icon(Icons.Outlined.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.special_allowance_action))
                }
            }
        }
    }
}

/** Reward minutes raise today's limits, so a used-up limit can be lifted right here. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RewardOffer(uiState: BlockOverlayState, onRedeem: (Int) -> Unit) {
    val balance = uiState.rewardBalanceMinutes
    val redeemedMinutes = uiState.redeemSucceededMinutes
    if (balance <= 0 && redeemedMinutes == null) return
    val smallest = RewardPolicy.REDEEM_OPTIONS_MINUTES.min()
    Spacer(Modifier.height(24.dp))
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (balance > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Stars, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.size(10.dp))
                    Text(stringResource(R.string.block_reward_balance, balance), style = MaterialTheme.typography.titleMedium)
                }
                if (balance < smallest) {
                    Text(
                        text = stringResource(R.string.block_reward_too_little, smallest, smallest - balance),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        RewardPolicy.REDEEM_OPTIONS_MINUTES.filter { it <= balance }.forEach { minutes ->
                            FilledTonalButton(
                                onClick = { onRedeem(minutes) },
                                enabled = !uiState.isRedeeming,
                            ) { Text(stringResource(R.string.child_reward_redeem, minutes)) }
                        }
                    }
                }
            }
            if (redeemedMinutes != null) {
                Text(
                    text = stringResource(R.string.block_reward_redeemed, redeemedMinutes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (uiState.redeemFailed) {
                Text(
                    text = stringResource(R.string.block_reward_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                )
            }
        }
    }
}

@Composable
private fun SpecialAllowanceDurationScreen(onChoose: (Long) -> Unit, onCancel: () -> Unit) {
    OverlaySurface {
        Text(
            text = stringResource(R.string.special_allowance_action),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.special_allowance_choose_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            RedeemSpecialAllowanceUseCase.ALLOWED_DURATIONS.forEach { duration ->
                FilledTonalButton(onClick = { onChoose(duration) }, modifier = Modifier.fillMaxWidth()) {
                    Text(durationText(duration))
                }
            }
            TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    }
}

@Composable
private fun ParentOptionsScreen(
    appLabel: String,
    onGrant: (Long) -> Unit,
    onOpenParentArea: () -> Unit,
    onCancel: () -> Unit,
) {
    OverlaySurface {
        Text(
            text = stringResource(R.string.block_parent_options_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.block_parent_options_body, appLabel),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            RedeemSpecialAllowanceUseCase.ALLOWED_DURATIONS.forEach { duration ->
                FilledTonalButton(onClick = { onGrant(duration) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.block_grant_for, durationText(duration)))
                }
            }
            OutlinedButton(onClick = onOpenParentArea, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.block_open_parent_area))
            }
            TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    }
}

@Composable
private fun blockTitle(uiState: BlockOverlayState): String {
    // Until the evaluation is back, a neutral title instead of " ist gesperrt" without a name.
    val app = uiState.appLabel?.takeIf { it.isNotBlank() } ?: return stringResource(R.string.block_title_generic)
    val end = uiState.endTimeText
    return when (val reason = uiState.reason) {
        BlockReason.AppBlocked, null -> stringResource(R.string.block_title_app_blocked, app)
        is BlockReason.OutsideTimeWindow -> stringResource(
            R.string.block_title_time_window,
            app,
            formatMinuteOfDay(reason.window.startMinuteOfDay),
            formatMinuteOfDay(reason.window.endMinuteOfDay),
        )
        BlockReason.NotAllowedToday -> stringResource(R.string.block_title_not_today, app)
        is BlockReason.DailyLimitReached -> stringResource(R.string.block_title_daily_limit, app)
        is BlockReason.CategoryLimitReached -> stringResource(
            R.string.block_title_category_limit,
            stringResource(reason.category.labelRes()),
        )
        is BlockReason.LearningMode -> if (end != null) {
            stringResource(R.string.block_title_learning_until, end)
        } else {
            stringResource(R.string.block_title_learning)
        }
        is BlockReason.Bedtime -> {
            val scheduledEnd = reason.endMinuteOfDay
            when {
                end != null -> stringResource(R.string.block_title_bedtime_until, end)
                scheduledEnd != null -> stringResource(R.string.block_title_bedtime_until, formatMinuteOfDay(scheduledEnd))
                else -> stringResource(R.string.block_title_bedtime)
            }
        }
        is BlockReason.Punishment -> if (end != null) {
            stringResource(R.string.block_title_punishment_until, end)
        } else {
            stringResource(R.string.block_title_punishment)
        }
        is BlockReason.TasksOpen -> stringResource(R.string.block_title_tasks)
        BlockReason.ClockChanged -> stringResource(R.string.block_title_clock_changed)
        is BlockReason.ScreenBreak -> if (end != null) {
            stringResource(R.string.block_title_break_until, end)
        } else {
            stringResource(R.string.block_title_break)
        }
    }
}

@Composable
private fun blockBody(uiState: BlockOverlayState): String = when (val reason = uiState.reason) {
    BlockReason.AppBlocked, null -> stringResource(R.string.block_body_app_blocked)
    is BlockReason.OutsideTimeWindow -> stringResource(R.string.block_body_time_window)
    BlockReason.NotAllowedToday -> stringResource(R.string.block_body_not_today)
    is BlockReason.DailyLimitReached -> if (uiState.rewardBalanceMinutes > 0) {
        stringResource(R.string.block_body_daily_limit, reason.limitMinutes)
    } else {
        stringResource(R.string.block_body_daily_limit_tomorrow, reason.limitMinutes)
    }
    is BlockReason.CategoryLimitReached -> if (uiState.rewardBalanceMinutes > 0) {
        stringResource(R.string.block_body_category_limit, reason.limitMinutes)
    } else {
        stringResource(R.string.block_body_category_limit_tomorrow, reason.limitMinutes)
    }
    is BlockReason.LearningMode -> stringResource(R.string.block_body_learning)
    is BlockReason.Bedtime -> stringResource(R.string.block_body_bedtime)
    is BlockReason.Punishment -> stringResource(R.string.block_body_punishment)
    is BlockReason.TasksOpen -> pluralStringResource(R.plurals.block_body_tasks, reason.openCount, reason.openCount)
    is BlockReason.ScreenBreak -> stringResource(R.string.block_body_break)
    BlockReason.ClockChanged -> stringResource(R.string.block_body_clock_changed)
}

private fun BlockReason?.icon(): ImageVector = when (this) {
    is BlockReason.OutsideTimeWindow, BlockReason.NotAllowedToday, BlockReason.ClockChanged -> Icons.Outlined.Schedule
    is BlockReason.DailyLimitReached, is BlockReason.CategoryLimitReached -> Icons.Outlined.HourglassBottom
    is BlockReason.LearningMode -> Icons.AutoMirrored.Outlined.MenuBook
    is BlockReason.Bedtime -> Icons.Outlined.Bedtime
    is BlockReason.TasksOpen -> Icons.Outlined.TaskAlt
    is BlockReason.ScreenBreak -> Icons.Outlined.SelfImprovement
    is BlockReason.Punishment, BlockReason.AppBlocked, null -> Icons.Outlined.Block
}
