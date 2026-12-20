package com.example.internet_freiheit.ui.common

import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.domain.time.ClockSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Closes the open parent area on its own: after [timeoutMillis] without user input, when the app
 * goes to the background, and when another app takes the focus in split screen (the activity then
 * stays resumed and visible, so neither onPause nor onStop is called).
 *
 * Every lock goes through [ParentSessionRepository.onAppLeft], so a grace period for system screens
 * opened from the parent area is respected. While the one-time recovery code is shown the parent may
 * switch apps to save it. Free of Android types and driven by the activity, so the rules are tested.
 */
class ParentAreaAutoLock(
    private val session: ParentSessionRepository,
    private val scope: CoroutineScope,
    private val clock: ClockSource,
    private val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
) {
    private var visible = false
    private var lastActivityElapsed = 0L
    private var timer: Job? = null

    var recoveryCodeVisible: Boolean = false
        set(value) {
            field = value
            // Hiding the code is user activity; the full timeout starts again from here.
            if (!value) restartTimeout()
        }

    fun onVisible() {
        visible = true
        restartTimeout()
    }

    fun onHidden(isChangingConfigurations: Boolean) {
        visible = false
        stopTimer()
        if (!isChangingConfigurations && !recoveryCodeVisible) session.onAppLeft()
    }

    /** Any touch, key or accessibility action, also inside dialogs (separate windows). Cheap enough for every event. */
    fun onUserActivity() {
        lastActivityElapsed = clock.elapsedRealtime()
    }

    fun onUnlockedChanged(unlocked: Boolean) {
        if (unlocked) restartTimeout() else stopTimer()
    }

    fun onTopResumedChanged(isTopResumed: Boolean, isInMultiWindowMode: Boolean, isChangingConfigurations: Boolean) {
        if (isTopResumed || !isInMultiWindowMode || isChangingConfigurations || recoveryCodeVisible) return
        session.onAppLeft()
    }

    private fun restartTimeout() {
        lastActivityElapsed = clock.elapsedRealtime()
        if (!visible || !session.isUnlocked.value || timer?.isActive == true) return
        timer = scope.launch {
            while (true) {
                val idleMillis = clock.elapsedRealtime() - lastActivityElapsed
                if (idleMillis < timeoutMillis) {
                    delay(timeoutMillis - idleMillis)
                    continue
                }
                if (!recoveryCodeVisible) session.onAppLeft()
                if (!session.isUnlocked.value) break
                // Still open (grace period or recovery code): check again after another timeout.
                lastActivityElapsed = clock.elapsedRealtime()
            }
        }
    }

    private fun stopTimer() {
        timer?.cancel()
        timer = null
    }

    companion object {
        const val DEFAULT_TIMEOUT_MILLIS = 3 * 60_000L
    }
}
