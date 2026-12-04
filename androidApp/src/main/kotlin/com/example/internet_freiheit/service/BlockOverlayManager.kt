package com.example.internet_freiheit.service

import android.accessibilityservice.AccessibilityService
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.internet_freiheit.MainActivity
import com.example.internet_freiheit.domain.model.AccessDecision
import com.example.internet_freiheit.domain.model.BlockReason
import com.example.internet_freiheit.domain.repository.ClockIntegrityRepository
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.usecase.AppAccessResult
import com.example.internet_freiheit.domain.usecase.EvaluateAppAccessUseCase
import com.example.internet_freiheit.domain.usecase.ObserveRewardBalanceUseCase
import com.example.internet_freiheit.domain.usecase.RedeemRewardUseCase
import com.example.internet_freiheit.domain.usecase.ObserveReleasePinConfiguredUseCase
import com.example.internet_freiheit.domain.usecase.RedeemSpecialAllowanceUseCase
import com.example.internet_freiheit.ui.auth.lock.PinUnlockControllerFactory
import com.example.internet_freiheit.ui.block.BlockOverlayActions
import com.example.internet_freiheit.ui.block.BlockOverlayContent
import com.example.internet_freiheit.ui.block.BlockOverlayState
import com.example.internet_freiheit.ui.block.BlockStage
import com.example.internet_freiheit.ui.block.BlockTarget
import com.example.internet_freiheit.ui.common.formatClockTime
import com.example.internet_freiheit.ui.theme.InternetFreiheitTheme
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the full-screen lock overlay that covers blocked apps and protected settings screens.
 *
 * The overlay is a window of the accessibility service (TYPE_ACCESSIBILITY_OVERLAY), so it appears
 * immediately on top of the blocked app without starting an activity. Without the accessibility
 * service it falls back to TYPE_APPLICATION_OVERLAY. All state is confined to the main thread.
 *
 * There is no polling: the foreground app is evaluated when it changes and again exactly when its
 * decision can change next (timer end, time window boundary, daily limit). Nothing runs while the
 * screen is off.
 */
@Singleton
class BlockOverlayManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val evaluateAppAccess: EvaluateAppAccessUseCase,
    private val session: ParentSessionRepository,
    private val clock: ClockSource,
    private val pinControllerFactory: PinUnlockControllerFactory,
    private val screenState: ScreenStateMonitor,
    observeReleasePinConfigured: ObserveReleasePinConfiguredUseCase,
    private val redeemSpecialAllowance: RedeemSpecialAllowanceUseCase,
    private val lockWarning: LockWarningNotifier,
    clockIntegrity: ClockIntegrityRepository,
    observeRewardBalance: ObserveRewardBalanceUseCase,
    private val redeemRewardMinutes: RedeemRewardUseCase,
) : BlockOverlayActions {

    private val errorHandler = CoroutineExceptionHandler { _, e -> Log.w(TAG, "Overlay task failed", e) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + errorHandler)
    private val state = MutableStateFlow<BlockOverlayState?>(null)
    private val recentBlocks = RecentBlockCache(RECENT_BLOCK_TTL_MILLIS)
    private val releasePinConfigured = observeReleasePinConfigured().stateIn(scope, SharingStarted.Eagerly, false)
    private val rewardBalance = observeRewardBalance().stateIn(scope, SharingStarted.Eagerly, 0)

    private var accessibilityService: AccessibilityService? = null
    private var host: OverlayWindowHost? = null
    private var hostUsesAccessibility = false
    private var foregroundPackage: String? = null
    private var evaluationJob: Job? = null
    private var pinScope: CoroutineScope? = null
    private val blockedMultiWindowPackages = mutableSetOf<String>()

    /** App and minute of the lock the child was last warned about, so each lock is announced once. */
    private var lastWarning: Pair<String, Long>? = null

    private val _accessibilityConnected = MutableStateFlow(false)

    /** True while the accessibility guard is connected; otherwise the foreground service polls as fallback. */
    val accessibilityConnected: StateFlow<Boolean> = _accessibilityConnected.asStateFlow()

    /** True while a lock overlay is currently attached and visible on screen. */
    val isShowing: Boolean
        get() = state.value != null && host?.isAttached == true

    init {
        scope.launch {
            screenState.interactive.collect { interactive ->
                if (!interactive) {
                    // Never cover the lock screen and do no work while the screen is off.
                    evaluationJob?.cancel()
                    hide()
                } else if (!screenState.isKeyguardLocked()) {
                    // Without a lock screen (e.g. "None"), ACTION_USER_PRESENT does not fire.
                    recheckAfterUnlock()
                }
            }
        }
        scope.launch {
            // The overlay was removed while the screen was off; re-check as soon as the device is unlocked.
            screenState.userPresent.collect { recheckAfterUnlock() }
        }
        scope.launch {
            // Keeps the redeem offer on the lock screen in step with the account.
            rewardBalance.collect { balance -> state.update { it?.copy(rewardBalanceMinutes = balance) } }
        }
        scope.launch {
            // A hand-set clock locks the app in front at once; a parent's confirmation unlocks it.
            clockIntegrity.clockChanged.drop(1).collect {
                val packageName = foregroundPackage ?: return@collect
                evaluationJob?.cancel()
                handleForeground(packageName)
            }
        }
    }

    fun attachAccessibilityService(service: AccessibilityService) {
        _accessibilityConnected.value = true
        scope.launch {
            accessibilityService = service
            if (state.value != null && !hostUsesAccessibility) {
                removeWindow()
                if (!ensureWindow()) clearState()
            }
        }
    }

    fun detachAccessibilityService(service: AccessibilityService) {
        scope.launch {
            if (accessibilityService !== service) return@launch
            accessibilityService = null
            _accessibilityConnected.value = false
            if (hostUsesAccessibility) {
                removeWindow()
                if (state.value != null && !ensureWindow()) clearState()
            }
        }
    }

    /** An activity of [packageName] is now in the foreground. */
    fun onActivityForeground(packageName: String) {
        scope.launch { handleForeground(packageName) }
    }

    /** Covers a protected screen of the system settings or package installer. */
    fun showSettingsGuard(packageName: String) {
        scope.launch { show(BlockTarget.ProtectedSettings(packageName)) }
    }

    /** Covers an already evaluated, blocked app (used for split screen and picture-in-picture). */
    fun showBlockedApp(result: AppAccessResult) {
        scope.launch {
            blockedMultiWindowPackages += result.packageName
            if (!screenState.interactive.value) return@launch
            showBlocked(result)
        }
    }

    fun hasBlockedMultiWindow(packages: Set<String>): Boolean =
        packages.any { it in blockedMultiWindowPackages }

    fun retainBlockedMultiWindow(visiblePackages: Set<String>) {
        scope.launch {
            if (blockedMultiWindowPackages.retainAll(visiblePackages)) {
                hideStaleMultiWindowOverlay()
            }
        }
    }

    fun clearBlockedMultiWindow() {
        scope.launch {
            if (blockedMultiWindowPackages.isEmpty()) return@launch
            blockedMultiWindowPackages.clear()
            hideStaleMultiWindowOverlay()
        }
    }

    fun clearBlockedMultiWindow(packageName: String) {
        scope.launch {
            if (blockedMultiWindowPackages.remove(packageName)) {
                hideStaleMultiWindowOverlay()
            }
        }
    }

    /** Re-evaluates the current foreground and multi-window apps immediately after rules change. */
    fun recheckForeground() {
        scope.launch {
            recentBlocks.clear()
            evaluationJob?.cancel()
            val pkg = foregroundPackage
            if (pkg != null && pkg != context.packageName) {
                evaluate(pkg)
            }
            if (blockedMultiWindowPackages.isNotEmpty() && screenState.interactive.value) {
                recheckBlockedMultiWindow()
            }
        }
    }

    private fun hideStaleMultiWindowOverlay() {
        val current = state.value?.target as? BlockTarget.App ?: return
        if (current.packageName != foregroundPackage && current.packageName !in blockedMultiWindowPackages) {
            hide()
        }
    }

    private fun recheckAfterUnlock() {
        foregroundPackage?.let(::handleForeground)
        if (blockedMultiWindowPackages.isNotEmpty() && screenState.interactive.value) {
            recheckBlockedMultiWindow()
        }
    }

    private fun recheckBlockedMultiWindow(redeemedTarget: Pair<String, Int>? = null) {
        blockedMultiWindowPackages.toList().forEach { pkg ->
            scope.launch {
                val result = try {
                    evaluateAppAccess(pkg)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Re-evaluating multi-window $pkg failed", e)
                    return@launch
                }
                if (!screenState.interactive.value) return@launch
                if (result.decision is AccessDecision.Blocked) {
                    val confirmedMinutes = if (pkg == redeemedTarget?.first) redeemedTarget.second else null
                    if (pkg in blockedMultiWindowPackages) showBlocked(result, redeemSucceededMinutes = confirmedMinutes)
                } else {
                    recentBlocks.remove(pkg)
                    if (blockedMultiWindowPackages.remove(pkg)) hideStaleMultiWindowOverlay()
                }
            }
        }
    }

    private fun handleForeground(packageName: String) {
        // Same app still in front and already scheduled: the running evaluation covers it.
        if (packageName == foregroundPackage && evaluationJob?.isActive == true) return
        if (packageName != foregroundPackage) {
            lockWarning.cancel()
        }
        foregroundPackage = packageName
        if (packageName == context.packageName) {
            // The parent area may change rules; never cover our own (PIN protected) screens.
            evaluationJob?.cancel()
            recentBlocks.clear()
            hide()
            return
        }
        val current = state.value
        if (current != null && current.target.packageName != packageName && current.target.packageName !in blockedMultiWindowPackages) {
            hide()
        }
        if (recentBlocks.wasRecentlyBlocked(packageName, clock.elapsedRealtime())) {
            show(BlockTarget.App(packageName))
        }
        evaluate(packageName)
    }

    /** Evaluates [packageName] now and again whenever its decision can change, while it stays in front. */
    private fun evaluate(packageName: String, redeemedMinutes: Int? = null) {
        evaluationJob?.cancel()
        evaluationJob = scope.launch {
            var pendingRedeemMinutes = redeemedMinutes
            while (foregroundPackage == packageName && screenState.interactive.value) {
                val result = try {
                    evaluateAppAccess(packageName)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Keep watching the app (and any overlay already shown) instead of giving up on it.
                    Log.w(TAG, "Evaluating $packageName failed, retrying", e)
                    delay(MIN_RECHECK_MILLIS)
                    continue
                }
                if (foregroundPackage != packageName || !screenState.interactive.value) return@launch
                val confirmedRedeemMinutes = pendingRedeemMinutes
                pendingRedeemMinutes = null
                var next = result.recheckInMillis
                if (result.decision is AccessDecision.Blocked) {
                    lockWarning.cancel()
                    showBlocked(result, redeemSucceededMinutes = confirmedRedeemMinutes)
                } else {
                    recentBlocks.remove(packageName)
                    if (state.value?.target == BlockTarget.App(packageName)) hide()
                    if (next <= WARNING_LEAD_MILLIS + RECHECK_SLACK_MILLIS) {
                        warnIfLockAhead(result, next)
                    } else {
                        // Wake up once more shortly before the change to warn the child in time.
                        next -= WARNING_LEAD_MILLIS
                    }
                }
                delay(next.coerceIn(MIN_RECHECK_MILLIS, MAX_RECHECK_MILLIS) + RECHECK_SLACK_MILLIS)
            }
        }
    }

    /** Notifies the child if [result]'s app will be locked when its decision changes in [inMillis]. */
    private suspend fun warnIfLockAhead(result: AppAccessResult, inMillis: Long) {
        if (inMillis < MIN_WARNING_MILLIS) return
        val lockAt = (clock.currentTimeMillis() + inMillis) / MINUTE_MILLIS
        val key = result.packageName to lockAt
        if (key == lastWarning) return
        val upcoming = evaluateAppAccess.preview(result.packageName, inMillis + RECHECK_SLACK_MILLIS) as? AccessDecision.Blocked ?: return
        if (foregroundPackage != result.packageName) return
        lastWarning = key
        val minutes = ((inMillis + MINUTE_MILLIS - 1) / MINUTE_MILLIS).toInt()
        lockWarning.warn(result.app?.label ?: result.packageName, minutes, upcoming.reason, timeoutMillis = inMillis)
    }

    private fun showBlocked(result: AppAccessResult, redeemSucceededMinutes: Int? = null) {
        val reason = (result.decision as? AccessDecision.Blocked)?.reason ?: return
        recentBlocks.markBlocked(result.packageName, clock.elapsedRealtime())
        val target = BlockTarget.App(result.packageName)
        val current = state.value
        val reasonChanged = current != null && current.target == target && current.reason != reason
        val nextRedeemSucceeded = when {
            redeemSucceededMinutes != null ->
                if (current == null || current.target != target || current.stage == BlockStage.MESSAGE) {
                    redeemSucceededMinutes
                } else {
                    null
                }
            reasonChanged -> null
            current?.target == target -> current.redeemSucceededMinutes
            else -> null
        }
        val withDetails: (BlockOverlayState) -> BlockOverlayState = {
            it.copy(
                appLabel = result.app?.label ?: result.packageName,
                reason = reason,
                endTimeText = endTimeText(reason),
                releaseAvailable = releasePinConfigured.value,
                rewardBalanceMinutes = rewardBalance.value,
                redeemSucceededMinutes = nextRedeemSucceeded,
            )
        }
        if (current?.target == target) {
            state.value = withDetails(current)
            ensureWindow()
        } else {
            show(target, withDetails(BlockOverlayState(target)))
        }
    }

    private fun show(target: BlockTarget, initial: BlockOverlayState = BlockOverlayState(target)) {
        if (state.value?.target == target) {
            if (!ensureWindow()) clearState()
            return
        }
        lockSessionIfAuthenticating()
        disposePin()
        state.value = initial
        if (!ensureWindow()) clearState()
    }

    private fun hide(keepParentSession: Boolean = false) {
        if (state.value == null && host == null) return
        if (!keepParentSession) lockSessionIfAuthenticating()
        disposePin()
        removeWindow()
        clearState()
    }

    /** A parent who walked away from the PIN or parent options must not leave the session open. */
    private fun lockSessionIfAuthenticating() {
        val stage = state.value?.stage ?: return
        if (stage != BlockStage.MESSAGE) session.lock()
    }

    private fun clearState() {
        state.value = null
    }

    private fun ensureWindow(): Boolean {
        if (host?.isAttached == true) return true
        val service = accessibilityService
        val newHost = when {
            service != null -> OverlayWindowHost(
                service,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                onBack = ::onBackPressed,
            ) { OverlayContent() }
            Settings.canDrawOverlays(context) -> OverlayWindowHost(
                context,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                onBack = ::onBackPressed,
            ) { OverlayContent() }
            else -> return false
        }
        if (!newHost.attach()) return false
        host = newHost
        hostUsesAccessibility = service != null
        return true
    }

    private fun removeWindow() {
        host?.detach()
        host = null
        hostUsesAccessibility = false
    }

    @Composable
    private fun OverlayContent() {
        val current by state.collectAsStateWithLifecycle()
        InternetFreiheitTheme(darkTheme = true) {
            current?.let { BlockOverlayContent(it, this) }
        }
    }

    /** Back steps out of PIN entry or parent options; on the lock message it leads home. */
    private fun onBackPressed() {
        when (state.value?.stage) {
            BlockStage.PIN -> cancelParentPin()
            BlockStage.PARENT_OPTIONS -> cancelParentOptions()
            BlockStage.RELEASE_DURATION, BlockStage.RELEASE_PIN -> cancelSpecialAllowance()
            BlockStage.MESSAGE -> goHome()
            null -> Unit
        }
    }

    // region BlockOverlayActions

    override fun goHome() {
        if (state.value == null) return
        foregroundPackage = null
        evaluationJob?.cancel()
        hide()
        val service = accessibilityService
        if (service != null) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        } else {
            startActivitySafely(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    override fun requestParentPin() {
        val current = state.value ?: return
        disposePin()
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + errorHandler)
        pinScope = newScope
        state.value = current.copy(
            stage = BlockStage.PIN,
            pinController = pinControllerFactory.create(newScope),
            redeemFailed = false,
            redeemSucceededMinutes = null,
        )
    }

    override fun cancelParentPin() {
        disposePin()
        state.update { it?.copy(stage = BlockStage.MESSAGE, pinController = null, redeemSucceededMinutes = null) }
    }

    override fun onParentAuthenticated() {
        val current = state.value ?: return
        disposePin()
        when (current.target) {
            is BlockTarget.ProtectedSettings -> {
                session.lock()
                session.grantSettingsAccess(SETTINGS_ACCESS_MILLIS)
                hide(keepParentSession = true)
            }
            is BlockTarget.App -> state.value = current.copy(
                stage = BlockStage.PARENT_OPTIONS,
                pinController = null,
                redeemSucceededMinutes = null,
            )
        }
    }

    override fun grantAllowance(durationMillis: Long) {
        val target = state.value?.target as? BlockTarget.App ?: return
        session.grantAppAllowance(target.packageName, durationMillis)
        session.lock()
        recentBlocks.remove(target.packageName)
        blockedMultiWindowPackages.remove(target.packageName)
        // The app is right below the overlay; removing the overlay is enough.
        hide(keepParentSession = true)
        // Re-schedule so the app is covered again exactly when the allowance ends.
        if (foregroundPackage == target.packageName) evaluate(target.packageName)
    }

    override fun openParentArea() {
        if (state.value == null) return
        recentBlocks.clear()
        hide(keepParentSession = true)
        startActivitySafely(
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
    }

    override fun cancelParentOptions() {
        session.lock()
        state.update { it?.copy(stage = BlockStage.MESSAGE, pinController = null, redeemSucceededMinutes = null) }
    }

    override fun requestSpecialAllowance() {
        val current = state.value ?: return
        if (current.target !is BlockTarget.App || !releasePinConfigured.value) return
        disposePin()
        state.value = current.copy(
            stage = BlockStage.RELEASE_DURATION,
            pinController = null,
            redeemFailed = false,
            redeemSucceededMinutes = null,
        )
    }

    override fun chooseSpecialAllowanceDuration(durationMillis: Long) {
        val current = state.value ?: return
        disposePin()
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + errorHandler)
        pinScope = newScope
        val controller = pinControllerFactory.createRelease(newScope) { pin -> redeemSpecialAllowance(pin, durationMillis) }
        state.value = current.copy(
            stage = BlockStage.RELEASE_PIN,
            pinController = controller,
            redeemSucceededMinutes = null,
        )
    }

    override fun onSpecialAllowanceGranted() {
        val target = state.value?.target ?: return
        recentBlocks.clear()
        blockedMultiWindowPackages.clear()
        hide()
        // Re-schedule so the app is covered again exactly when the allowance ends.
        if (foregroundPackage == target.packageName) evaluate(target.packageName)
    }

    override fun cancelSpecialAllowance() {
        disposePin()
        state.update { it?.copy(stage = BlockStage.MESSAGE, pinController = null, redeemSucceededMinutes = null) }
    }

    override fun openChildHome() {
        if (state.value == null) return
        session.lock()
        hide()
        // Without an open parent session the app starts on the child's overview.
        startActivitySafely(
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
    }

    override fun redeemReward(minutes: Int) {
        val current = state.value ?: return
        val target = current.target as? BlockTarget.App ?: return
        if (current.isRedeeming) return
        state.value = current.copy(isRedeeming = true, redeemFailed = false, redeemSucceededMinutes = null)
        scope.launch {
            val redeemed = try {
                redeemRewardMinutes(minutes)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Redeeming failed", e)
                false
            }
            if (!redeemed) {
                state.update {
                    if (it?.target == target) {
                        it.copy(isRedeeming = false, redeemFailed = true, redeemSucceededMinutes = null)
                    } else {
                        it
                    }
                }
                return@launch
            }
            state.update {
                if (it?.target == target) {
                    it.copy(
                        isRedeeming = false,
                        redeemFailed = false,
                        redeemSucceededMinutes = if (it.stage == BlockStage.MESSAGE) minutes else null,
                    )
                } else {
                    it
                }
            }
            recentBlocks.remove(target.packageName)
            // The raised limit may open the app right away; otherwise keep the confirmation on the updated overlay.
            if (foregroundPackage == target.packageName) {
                evaluate(target.packageName, redeemedMinutes = minutes)
            } else if (target.packageName in blockedMultiWindowPackages) {
                recheckBlockedMultiWindow(redeemedTarget = target.packageName to minutes)
            }
        }
    }

    // endregion

    private fun disposePin() {
        pinScope?.cancel()
        pinScope = null
    }

    private fun startActivitySafely(intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "Cannot start activity", e)
        } catch (e: SecurityException) {
            Log.w(TAG, "Cannot start activity", e)
        }
    }

    private fun endTimeText(reason: BlockReason): String? {
        val remaining = when (reason) {
            is BlockReason.LearningMode -> reason.remainingMillis
            is BlockReason.Bedtime -> reason.remainingMillis
            is BlockReason.Punishment -> reason.remainingMillis
            is BlockReason.ScreenBreak -> reason.remainingMillis
            else -> null
        } ?: return null
        return formatClockTime(clock.currentTimeMillis() + remaining)
    }

    private companion object {
        const val TAG = "BlockOverlay"
        const val SETTINGS_ACCESS_MILLIS = 5 * 60_000L
        const val RECENT_BLOCK_TTL_MILLIS = 5 * 60_000L

        /** Guards against tight loops, e.g. when usage stats lag behind the real usage. */
        const val MIN_RECHECK_MILLIS = 5_000L

        /** Safety net for changes without an event, such as a manual clock or time zone change. */
        const val MAX_RECHECK_MILLIS = 15 * 60_000L
        const val RECHECK_SLACK_MILLIS = 500L

        /** How long before a lock the child is warned. */
        const val WARNING_LEAD_MILLIS = 5 * 60_000L

        /** Below this a warning would only flash up right before the lock. */
        const val MIN_WARNING_MILLIS = 30_000L
        const val MINUTE_MILLIS = 60_000L
    }
}
