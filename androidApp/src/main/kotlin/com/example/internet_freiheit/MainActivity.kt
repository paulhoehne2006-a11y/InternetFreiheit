package com.example.internet_freiheit

import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.ui.common.LocalUserActivityReporter
import com.example.internet_freiheit.ui.common.ObscuredTouchHint
import com.example.internet_freiheit.ui.common.ParentAreaAutoLock
import com.example.internet_freiheit.ui.common.UserActivityAccessibilityDelegate
import com.example.internet_freiheit.ui.common.isObscuredPress
import com.example.internet_freiheit.ui.navigation.InternetFreiheitNavHost
import com.example.internet_freiheit.ui.theme.InternetFreiheitTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var session: ParentSessionRepository

    @Inject
    lateinit var clock: ClockSource

    private lateinit var autoLock: ParentAreaAutoLock
    private val obscuredTouchHint = ObscuredTouchHint()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        autoLock = ParentAreaAutoLock(session, lifecycleScope, clock)
        // PIN, recovery code and parent settings must never appear in screenshots or the recents preview
        // (debug builds excepted, see R.bool.secure_windows).
        if (resources.getBoolean(R.bool.secure_windows)) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }
        // TalkBack and Switch Access act through accessibility actions, which bypass the touch callbacks.
        window.decorView.accessibilityDelegate = UserActivityAccessibilityDelegate(autoLock::onUserActivity)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                session.isUnlocked.collect { unlocked ->
                    autoLock.onUnlockedChanged(unlocked)
                    // Tapjacking defense where it protects something: the open parent area. The child's
                    // screens stay usable with a blue-light filter or similar overlay.
                    window.decorView.filterTouchesWhenObscured = unlocked
                }
            }
        }

        setContent {
            InternetFreiheitTheme {
                CompositionLocalProvider(LocalUserActivityReporter provides autoLock::onUserActivity) {
                    InternetFreiheitNavHost(
                        onRecoveryCodeVisibleChanged = { visible -> autoLock.recoveryCodeVisible = visible },
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        autoLock.onVisible()
    }

    override fun onStop() {
        super.onStop()
        // Leaving the app closes the parent area, unless the parent opened a system screen from it
        // or briefly switched apps to save the one-time recovery code.
        autoLock.onHidden(isChangingConfigurations)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        autoLock.onUserActivity()
    }

    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        autoLock.onTopResumedChanged(isTopResumedActivity, isInMultiWindowMode, isChangingConfigurations)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (window.decorView.filterTouchesWhenObscured &&
            ev.isObscuredPress() &&
            obscuredTouchHint.shouldShow(SystemClock.elapsedRealtime())
        ) {
            obscuredTouchHint.show(this)
        }
        return super.dispatchTouchEvent(ev)
    }
}
