package com.example.internet_freiheit.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.util.LruCache
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.AccessDecision
import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.domain.usecase.EvaluateAppAccessUseCase
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Core enforcement: watches window changes, blocks disallowed apps, guards sensitive system
 * settings and prevents blocked apps in split screen or picture-in-picture.
 *
 * Purely event driven. Content changes, the expensive event type, are only subscribed while a
 * guarded settings or installer screen is in front.
 */
@AndroidEntryPoint
class GuardAccessibilityService : AccessibilityService() {

    @Inject
    lateinit var evaluateAppAccess: EvaluateAppAccessUseCase

    @Inject
    lateinit var session: ParentSessionRepository

    @Inject
    lateinit var tamperLog: TamperLogRepository

    @Inject
    lateinit var blockOverlay: BlockOverlayManager

    @Inject
    lateinit var housekeeping: GuardHousekeeping

    @Inject
    lateinit var screenState: ScreenStateMonitor

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val activityClassCache = LruCache<String, Boolean>(ACTIVITY_CLASS_CACHE_SIZE)
    private lateinit var settingsGuardDetector: SettingsGuardDetector

    private var screenStateJob: Job? = null
    private var trailingSettingsCheckJob: Job? = null
    private var contentEventsEnabled = false
    private var lastFocusedWindowId = NO_WINDOW
    private var lastMultiWindowPackages: Set<String> = emptySet()
    private var lastSettingsCheckAt = 0L
    private var lastSettingsLogAt = 0L
    private var lastMultiWindowLogAt = 0L
    private var lastMultiWindowCheckAt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        settingsGuardDetector = SettingsGuardDetector(
            listOf(
                getString(R.string.app_name),
                getString(R.string.accessibility_service_label),
                getString(R.string.device_admin_label),
            ),
        )
        blockOverlay.attachAccessibilityService(this)
        screenStateJob?.cancel()
        screenStateJob = scope.launch {
            screenState.interactive.collect { interactive ->
                if (!interactive) {
                    trailingSettingsCheckJob?.cancel()
                    session.revokeSettingsAccess()
                }
            }
        }
        GuardForegroundService.start(this)
        scope.launch { housekeeping.runFullMaintenance() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            // Carries no package name: the windows themselves tell what changed.
            checkFocusedApp()
            checkMultiWindow()
            return
        }
        val packageName = event.packageName?.toString() ?: return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> onWindowStateChanged(event, packageName)
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ->
                if (packageName in SettingsGuardDetector.GUARDED_PACKAGES) checkSettings(event, packageName, throttled = true)
            // Only the event types requested in accessibility_service_config.xml arrive here.
            else -> Unit
        }
    }

    override fun onInterrupt() = Unit

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        activityClassCache.evictAll()
    }

    override fun onDestroy() {
        activityClassCache.evictAll()
        blockOverlay.detachAccessibilityService(this)
        scope.cancel()
        super.onDestroy()
    }

    private fun onWindowStateChanged(event: AccessibilityEvent, packageName: String) {
        val guarded = packageName in SettingsGuardDetector.GUARDED_PACKAGES
        if (guarded) {
            setContentEventsEnabled(true)
            checkSettings(event, packageName, throttled = false)
        }
        // Only real activities count as "app opened"; dialogs, toasts and our own overlay window do not.
        val className = event.className?.toString()
        if (className != null && isActivity(packageName, className)) {
            if (!guarded) {
                setContentEventsEnabled(false)
                revokeSettingsAccessIfOutside(packageName)
            }
            blockOverlay.onActivityForeground(packageName)
        } else {
            // Apps resumed from recents often report view classes instead of their activity, and
            // throttling may drop the activity event of a burst: fall back to the focused window.
            checkFocusedApp()
        }
    }

    /**
     * Reports the app of the focused application window when focus moved to another window.
     * Catches app switches whose window state events carry no activity class name.
     */
    private fun checkFocusedApp() {
        val focused = windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused }
        if (focused == null) {
            lastFocusedWindowId = NO_WINDOW
            return
        }
        if (focused.id == lastFocusedWindowId) return
        val packageName = focused.root?.packageName?.toString() ?: return
        lastFocusedWindowId = focused.id
        if (packageName !in SettingsGuardDetector.GUARDED_PACKAGES) {
            setContentEventsEnabled(false)
            revokeSettingsAccessIfOutside(packageName)
        }
        blockOverlay.onActivityForeground(packageName)
    }

    private fun revokeSettingsAccessIfOutside(packageName: String) {
        if (packageName in SettingsGuardDetector.GUARDED_PACKAGES) return
        // Keep a freshly granted settings visit alive while the unlocked parent area transitions into Settings.
        if (packageName == this.packageName && session.isUnlocked.value) return
        session.revokeSettingsAccess()
    }

    /** Subscribes content changes only while a guarded screen is in front; they fire constantly elsewhere. */
    private fun setContentEventsEnabled(enabled: Boolean) {
        if (!enabled) trailingSettingsCheckJob?.cancel()
        if (contentEventsEnabled == enabled) return
        val info = serviceInfo ?: return
        info.eventTypes = if (enabled) BASE_EVENT_TYPES or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED else BASE_EVENT_TYPES
        serviceInfo = info
        contentEventsEnabled = enabled
    }

    private fun checkSettings(event: AccessibilityEvent, packageName: String, throttled: Boolean) {
        if (session.hasSettingsAccess()) {
            trailingSettingsCheckJob?.cancel()
            return
        }
        val className = event.className?.toString().orEmpty()
        val eventTexts = event.text.map { it.toString() }
        val now = SystemClock.elapsedRealtime()
        val elapsed = now - lastSettingsCheckAt
        if (throttled && elapsed < SETTINGS_CHECK_THROTTLE_MILLIS) {
            val remaining = SETTINGS_CHECK_THROTTLE_MILLIS - elapsed
            trailingSettingsCheckJob?.cancel()
            trailingSettingsCheckJob = scope.launch {
                delay(remaining)
                if (!contentEventsEnabled || session.hasSettingsAccess()) return@launch
                if (rootInActiveWindow?.packageName?.toString() != packageName) return@launch
                evaluateSettingsScreen(packageName, className, eventTexts)
            }
            return
        }
        trailingSettingsCheckJob?.cancel()
        evaluateSettingsScreen(packageName, className, eventTexts)
    }

    private fun evaluateSettingsScreen(packageName: String, className: String, eventTexts: List<String>) {
        if (session.hasSettingsAccess()) return
        val now = SystemClock.elapsedRealtime()
        lastSettingsCheckAt = now

        val root = rootInActiveWindow?.takeIf { it.packageName?.toString() == packageName }
        val windowTitle = windows.firstOrNull { it.isActive }?.title
        if (!settingsGuardDetector.isSensitive(packageName, className, eventTexts, root, windowTitle)) return

        blockOverlay.showSettingsGuard(packageName)
        if (now - lastSettingsLogAt > LOG_DEBOUNCE_MILLIS) {
            lastSettingsLogAt = now
            val detail = windowTitle?.toString() ?: className.ifEmpty { null }
            scope.launch { tamperLog.log(TamperEventType.SETTINGS_ACCESS_BLOCKED, detail) }
        }
    }

    private fun checkMultiWindow() {
        if (!screenState.interactive.value) return
        val allWindows = windows
        val splitScreen = allWindows.any { it.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER }
        // App windows next to the focused one: split screen, picture-in-picture and freeform/pop-up
        // windows. A full-screen window that is not focused is an app closing or opening, not a second
        // app on screen, so it is left alone. Window roots (an IPC call each) are only fetched for these.
        val candidates = allWindows.filter {
            it.type == AccessibilityWindowInfo.TYPE_APPLICATION &&
                (splitScreen || it.isInPictureInPictureMode || (!it.isFocused && !it.coversScreen()))
        }
        if (candidates.isEmpty()) {
            lastMultiWindowPackages = emptySet()
            blockOverlay.clearBlockedMultiWindow()
            return
        }
        val packages = candidates.mapNotNull { window -> window.root?.packageName?.toString()?.let { it to window } }.toMap()
        if (packages.isEmpty()) {
            lastMultiWindowPackages = emptySet()
            blockOverlay.clearBlockedMultiWindow()
            return
        }
        blockOverlay.retainBlockedMultiWindow(packages.keys)
        val now = SystemClock.elapsedRealtime()
        val blockedUncovered = !blockOverlay.isShowing && blockOverlay.hasBlockedMultiWindow(packages.keys)
        // Same windows as last time: re-check only now and then, unless a blocked window is uncovered.
        if (packages.keys == lastMultiWindowPackages && now - lastMultiWindowCheckAt < MULTI_WINDOW_RECHECK_MILLIS && !blockedUncovered) {
            return
        }
        lastMultiWindowPackages = packages.keys
        lastMultiWindowCheckAt = now
        packages.forEach { (packageName, window) ->
            if (packageName == this.packageName) return@forEach
            val pictureInPicture = window.isInPictureInPictureMode
            scope.launch {
                val result = evaluateAppAccess(packageName)
                if (result.decision !is AccessDecision.Blocked) {
                    blockOverlay.clearBlockedMultiWindow(packageName)
                    return@launch
                }
                if (pictureInPicture) dismissPictureInPicture(window)
                blockOverlay.showBlockedApp(result)
                val loggedAt = SystemClock.elapsedRealtime()
                if (loggedAt - lastMultiWindowLogAt > LOG_DEBOUNCE_MILLIS) {
                    lastMultiWindowLogAt = loggedAt
                    tamperLog.log(TamperEventType.MULTI_WINDOW_BLOCKED, packageName)
                }
            }
        }
    }

    private fun AccessibilityWindowInfo.coversScreen(): Boolean {
        val bounds = Rect().also(::getBoundsInScreen)
        val metrics = resources.displayMetrics
        return bounds.width() >= metrics.widthPixels * FULL_SCREEN_FRACTION && bounds.height() >= metrics.heightPixels * FULL_SCREEN_FRACTION
    }

    /** Best effort: closes a PiP window through its dismiss action or close button. */
    private fun dismissPictureInPicture(window: AccessibilityWindowInfo) {
        val root = window.root ?: return
        if (performDismiss(root, depth = 0)) return
        CLOSE_LABELS.forEach { label ->
            root.findAccessibilityNodeInfosByText(label).firstOrNull { it.isClickable }?.let {
                it.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                return
            }
        }
    }

    private fun performDismiss(node: AccessibilityNodeInfo, depth: Int): Boolean {
        if (depth > 10) return false
        if (node.actionList.contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS)) {
            return node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS.id)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (performDismiss(child, depth + 1)) return true
        }
        return false
    }

    /** Filters out dialogs, toasts and popups, which also emit window state events. */
    private fun isActivity(packageName: String, className: String): Boolean {
        val key = "$packageName/$className"
        activityClassCache.get(key)?.let { return it }
        val resolved = try {
            val component = ComponentName(packageName, className)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getActivityInfo(component, PackageManager.ComponentInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getActivityInfo(component, 0)
            }
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
        activityClassCache.put(key, resolved)
        return resolved
    }

    private companion object {
        const val BASE_EVENT_TYPES = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOWS_CHANGED
        const val ACTIVITY_CLASS_CACHE_SIZE = 256
        const val SETTINGS_CHECK_THROTTLE_MILLIS = 400L
        const val LOG_DEBOUNCE_MILLIS = 10_000L
        const val MULTI_WINDOW_RECHECK_MILLIS = 60_000L

        /** A window this large in both directions counts as full screen (ignores system bars). */
        const val FULL_SCREEN_FRACTION = 0.85
        const val NO_WINDOW = -1
        val CLOSE_LABELS = listOf("Schließen", "Close", "Beenden", "Dismiss")
    }
}
