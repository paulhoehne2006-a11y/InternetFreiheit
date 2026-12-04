package com.example.internet_freiheit.service

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Process-wide screen and lock-screen state from one dynamically registered receiver. Lets the
 * guards stop all work while the screen is off or locked instead of polling.
 */
@Singleton
class ScreenStateMonitor @Inject constructor(
    @param:ApplicationContext context: Context,
) {
    private val powerManager = context.getSystemService(PowerManager::class.java)
    private val keyguardManager = context.getSystemService(KeyguardManager::class.java)

    private val _interactive = MutableStateFlow(powerManager.isInteractive)

    /** True while the screen is on. */
    val interactive: StateFlow<Boolean> = _interactive.asStateFlow()

    private val _unlockedAndInteractive = MutableStateFlow(powerManager.isInteractive && !isKeyguardLocked())

    /** True while the screen is on and the keyguard lock screen is not active. */
    val unlockedAndInteractive: StateFlow<Boolean> = _unlockedAndInteractive.asStateFlow()

    private val _userPresent = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Emits when the user unlocked the device. */
    val userPresent: SharedFlow<Unit> = _userPresent.asSharedFlow()

    /** True while the system keyguard lock screen is currently locked. */
    fun isKeyguardLocked(): Boolean = keyguardManager?.isKeyguardLocked == true

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> {
                    _interactive.value = true
                    _unlockedAndInteractive.value = !isKeyguardLocked()
                }
                Intent.ACTION_SCREEN_OFF -> {
                    _interactive.value = false
                    _unlockedAndInteractive.value = false
                }
                Intent.ACTION_USER_PRESENT -> {
                    _interactive.value = true
                    _unlockedAndInteractive.value = true
                    _userPresent.tryEmit(Unit)
                }
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }
}
