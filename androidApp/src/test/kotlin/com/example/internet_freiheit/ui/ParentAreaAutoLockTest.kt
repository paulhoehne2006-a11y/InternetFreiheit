package com.example.internet_freiheit.ui

import android.view.accessibility.AccessibilityEvent
import com.example.internet_freiheit.data.session.ParentSessionRepositoryImpl
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.ui.common.ParentAreaAutoLock
import com.example.internet_freiheit.ui.common.isUserDrivenAccessibilityEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ParentAreaAutoLockTest {
    private val minute = 60_000L
    private val timeout = 3 * minute

    private class SchedulerClock(private val scope: TestScope) : ClockSource {
        override fun elapsedRealtime(): Long = scope.testScheduler.currentTime
        override fun currentTimeMillis(): Long = scope.testScheduler.currentTime
        override fun bootCount(): Int = 1
    }

    private fun TestScope.unlockedSession(): ParentSessionRepositoryImpl =
        ParentSessionRepositoryImpl(SchedulerClock(this)).apply { unlock() }

    private fun TestScope.autoLock(session: ParentSessionRepositoryImpl) =
        ParentAreaAutoLock(session, backgroundScope, SchedulerClock(this), timeoutMillis = timeout)

    @Test
    fun locksAfterTheTimeoutWithoutUserActivity() = runTest {
        val session = unlockedSession()
        val autoLock = autoLock(session)
        autoLock.onVisible()

        advanceTimeBy(timeout - 1)
        runCurrent()
        assertTrue(session.isUnlocked.value)

        advanceTimeBy(2)
        runCurrent()
        assertFalse(session.isUnlocked.value)
    }

    @Test
    fun userActivityInADialogOrByKeyboardRestartsTheTimeout() = runTest {
        val session = unlockedSession()
        val autoLock = autoLock(session)
        autoLock.onVisible()

        advanceTimeBy(2 * minute)
        autoLock.onUserActivity()
        advanceTimeBy(2 * minute)
        runCurrent()
        assertTrue(session.isUnlocked.value)

        advanceTimeBy(timeout)
        runCurrent()
        assertFalse(session.isUnlocked.value)
    }

    @Test
    fun losingTheFocusToAnotherAppInSplitScreenLocksAtOnce() = runTest {
        val session = unlockedSession()
        val autoLock = autoLock(session)
        autoLock.onVisible()

        // Full screen: a translucent system dialog on top is no reason to lock (onStop decides there).
        autoLock.onTopResumedChanged(isTopResumed = false, isInMultiWindowMode = false, isChangingConfigurations = false)
        assertTrue(session.isUnlocked.value)

        autoLock.onTopResumedChanged(isTopResumed = false, isInMultiWindowMode = true, isChangingConfigurations = false)
        assertFalse(session.isUnlocked.value)
    }

    @Test
    fun splitScreenFocusLossKeepsTheSessionWhileTheRecoveryCodeIsShown() = runTest {
        val session = unlockedSession()
        val autoLock = autoLock(session)
        autoLock.onVisible()
        autoLock.recoveryCodeVisible = true

        autoLock.onTopResumedChanged(isTopResumed = false, isInMultiWindowMode = true, isChangingConfigurations = false)

        assertTrue(session.isUnlocked.value)
    }

    @Test
    fun goingToTheBackgroundLocksUnlessItIsAConfigurationChange() = runTest {
        val session = unlockedSession()
        val autoLock = autoLock(session)
        autoLock.onVisible()

        autoLock.onHidden(isChangingConfigurations = true)
        advanceTimeBy(10 * minute)
        runCurrent()
        assertTrue(session.isUnlocked.value)

        autoLock.onVisible()
        autoLock.onHidden(isChangingConfigurations = false)
        assertFalse(session.isUnlocked.value)
    }

    @Test
    fun aGracePeriodForSystemScreensDefersTheInactivityLock() = runTest {
        val session = unlockedSession()
        session.allowLeavingApp(8 * minute)
        val autoLock = autoLock(session)
        autoLock.onVisible()

        advanceTimeBy(6 * minute + 1)
        runCurrent()
        assertTrue(session.isUnlocked.value)

        // The next check after the grace period ends locks.
        advanceTimeBy(3 * minute)
        runCurrent()
        assertFalse(session.isUnlocked.value)
    }

    @Test
    fun theRecoveryCodeOnScreenDefersTheLockUntilItIsGone() = runTest {
        val session = unlockedSession()
        val autoLock = autoLock(session)
        autoLock.onVisible()
        autoLock.recoveryCodeVisible = true

        advanceTimeBy(10 * minute)
        runCurrent()
        assertTrue(session.isUnlocked.value)

        autoLock.recoveryCodeVisible = false
        advanceTimeBy(timeout - 1)
        runCurrent()
        assertTrue(session.isUnlocked.value)
        advanceTimeBy(2)
        runCurrent()
        assertFalse(session.isUnlocked.value)
    }

    @Test
    fun unlockingAgainStartsAFreshTimeout() = runTest {
        val session = unlockedSession()
        val autoLock = autoLock(session)
        autoLock.onVisible()

        session.lock()
        autoLock.onUnlockedChanged(false)
        advanceTimeBy(10 * minute)

        session.unlock()
        autoLock.onUnlockedChanged(true)
        advanceTimeBy(timeout - 1)
        runCurrent()
        assertTrue(session.isUnlocked.value)
        advanceTimeBy(2)
        runCurrent()
        assertFalse(session.isUnlocked.value)
    }

    @Test
    fun onlyAccessibilityEventsCausedByTheUserCountAsActivity() {
        assertTrue(isUserDrivenAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_CLICKED))
        assertTrue(isUserDrivenAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED))
        assertTrue(isUserDrivenAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED))
        // Content updates (e.g. a ticking countdown) must not keep the parent area open forever.
        assertFalse(isUserDrivenAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED))
        assertFalse(isUserDrivenAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED))
    }
}
