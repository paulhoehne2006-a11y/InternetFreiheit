package com.example.internet_freiheit

import com.example.internet_freiheit.R
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.ui.navigation.InternetFreiheitNavHost
import com.example.internet_freiheit.ui.theme.InternetFreiheitTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var session: ParentSessionRepository

    private var isShowingRecoveryCode = false
    private val inactivityHandler = Handler(Looper.getMainLooper())
    private val inactivityLockRunnable = Runnable {
        if (!session.isUnlocked.value) return@Runnable
        if (!isShowingRecoveryCode) {
            // Uses onAppLeft() so active allowLeavingApp grace windows are respected; otherwise locks immediately.
            session.onAppLeft()
        }
        if (session.isUnlocked.value) {
            scheduleInactivityLock()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Reject touch input while another window obscures ours (tapjacking defense).
        window.decorView.filterTouchesWhenObscured = true
        // PIN, recovery code and parent settings must never appear in screenshots or the recents preview
        // (debug builds excepted, see R.bool.secure_windows).
        if (resources.getBoolean(R.bool.secure_windows)) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                session.isUnlocked.collect { unlocked ->
                    if (unlocked) scheduleInactivityLock() else cancelInactivityLock()
                }
            }
        }

        setContent {
            InternetFreiheitTheme {
                InternetFreiheitNavHost(
                    onRecoveryCodeVisibleChanged = { visible ->
                        isShowingRecoveryCode = visible
                        if (!visible && session.isUnlocked.value) {
                            scheduleInactivityLock()
                        }
                    },
                )
            }
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (session.isUnlocked.value) {
            scheduleInactivityLock()
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onPause() {
        super.onPause()
        // In split-screen / multi-window mode, losing focus does not trigger onStop; lock immediately.
        if (isInMultiWindowMode && !isChangingConfigurations && !isShowingRecoveryCode) {
            session.onAppLeft()
        }
    }

    override fun onStop() {
        super.onStop()
        cancelInactivityLock()
        // Leaving the app closes the parent area, unless the parent opened a system screen from it
        // or briefly switched apps to save the one-time recovery code.
        if (!isChangingConfigurations && !isShowingRecoveryCode) session.onAppLeft()
    }

    override fun onDestroy() {
        cancelInactivityLock()
        super.onDestroy()
    }

    private fun scheduleInactivityLock() {
        cancelInactivityLock()
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        inactivityHandler.postDelayed(inactivityLockRunnable, INACTIVITY_TIMEOUT_MILLIS)
    }

    private fun cancelInactivityLock() {
        inactivityHandler.removeCallbacks(inactivityLockRunnable)
    }

    private companion object {
        const val INACTIVITY_TIMEOUT_MILLIS = 3 * 60_000L
    }
}
