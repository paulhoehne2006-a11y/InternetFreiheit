package com.example.internet_freiheit.service

import com.example.internet_freiheit.data.system.GuardStateStore
import com.example.internet_freiheit.domain.model.BreakPolicy
import com.example.internet_freiheit.domain.model.BreakSnapshot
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
 * Measures continuous screen time from screen on/off events. The session is stored, so restarting
 * the app or the device does not reset the break timer.
 */
@Singleton
class BreakTracker @Inject constructor(
    screenState: ScreenStateMonitor,
    settings: ProtectionSettingsRepository,
    private val clock: ClockSource,
    private val stateStore: GuardStateStore,
) : BreakRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var enabled = false

    @Volatile
    private var sessionStart: Long? = null

    @Volatile
    private var screenOffAt: Long? = null

    init {
        stateStore.readBreakSnapshot()?.let { snapshot ->
            val restored = BreakPolicy.restore(snapshot, clock.bootCount(), clock.elapsedRealtime(), clock.currentTimeMillis())
            sessionStart = restored.sessionStartElapsed
            screenOffAt = restored.screenOffElapsed
        }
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
                persist(now)
            }
        }
        scope.launch { settings.settings.collect { enabled = it.breakReminderEnabled } }
    }

    override fun stateIn(aheadMillis: Long): BreakState =
        if (enabled) BreakPolicy.state(sessionStart, clock.elapsedRealtime() + aheadMillis) else BreakState.NONE

    private fun persist(nowElapsed: Long) {
        val toWall = clock.currentTimeMillis() - nowElapsed
        val start = sessionStart
        val off = screenOffAt
        stateStore.writeBreakSnapshot(
            BreakSnapshot(
                bootCount = clock.bootCount(),
                sessionStartElapsed = start,
                screenOffElapsed = off,
                sessionStartWall = start?.let { it + toWall },
                screenOffWall = off?.let { it + toWall },
            ),
        )
    }
}
