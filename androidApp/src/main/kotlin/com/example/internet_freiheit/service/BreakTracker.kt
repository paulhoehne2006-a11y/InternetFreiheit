package com.example.internet_freiheit.service

import com.example.internet_freiheit.domain.model.BreakPolicy
import com.example.internet_freiheit.domain.model.BreakState
import com.example.internet_freiheit.domain.repository.BreakRepository
import com.example.internet_freiheit.domain.repository.ProtectionSettingsRepository
import com.example.internet_freiheit.domain.time.ClockSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Measures continuous screen time from screen on/off events, in memory only: a restart starts a
 * new session, which never shortens a break by more than the restart itself takes.
 */
@Singleton
class BreakTracker @Inject constructor(
    screenState: ScreenStateMonitor,
    settings: ProtectionSettingsRepository,
    private val clock: ClockSource,
) : BreakRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var enabled = false

    @Volatile
    private var sessionStart: Long? = null

    @Volatile
    private var screenOffAt: Long? = null

    init {
        scope.launch {
            screenState.interactive.collect { interactive ->
                val now = clock.elapsedRealtime()
                if (interactive) {
                    val offAt = screenOffAt
                    if (sessionStart == null || (offAt != null && now - offAt >= BreakPolicy.RESET_OFF_MILLIS)) sessionStart = now
                    screenOffAt = null
                } else {
                    screenOffAt = now
                }
            }
        }
        scope.launch { settings.settings.collect { enabled = it.breakReminderEnabled } }
    }

    override fun stateIn(aheadMillis: Long): BreakState =
        if (enabled) BreakPolicy.state(sessionStart, clock.elapsedRealtime() + aheadMillis) else BreakState.NONE
}
