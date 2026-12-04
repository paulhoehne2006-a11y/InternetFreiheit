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

    private class Policy(
        val enabled: Boolean,
        val useMillis: Long,
        val breakMillis: Long,
    )

    @Volatile
    private var policy = Policy(
        enabled = false,
        useMillis = BreakPolicy.USE_MILLIS,
        breakMillis = BreakPolicy.BREAK_MILLIS,
    )

    @Volatile
    private var sessionStart: Long? = null

    @Volatile
    private var screenOffAt: Long? = null

    init {
        stateStore.readBreakSnapshot()?.let { snapshot ->
            val current = policy
            val restored = BreakPolicy.restore(
                snapshot = snapshot,
                bootCount = clock.bootCount(),
                nowElapsed = clock.elapsedRealtime(),
                nowWall = clock.currentTimeMillis(),
                useMillis = current.useMillis,
                breakMillis = current.breakMillis,
            )
            sessionStart = restored.sessionStartElapsed
            screenOffAt = restored.screenOffElapsed
        }
        scope.launch {
            screenState.interactive.collect { interactive ->
                val now = clock.elapsedRealtime()
                val current = policy
                if (interactive) {
                    if (
                        BreakPolicy.shouldResetSession(
                            sessionStartElapsed = sessionStart,
                            screenOffElapsed = screenOffAt,
                            nowElapsed = now,
                            useMillis = current.useMillis,
                            breakMillis = current.breakMillis,
                        )
                    ) {
                        sessionStart = now
                    }
                    screenOffAt = null
                } else {
                    screenOffAt = now
                }
                persist(now)
            }
        }
        scope.launch {
            settings.settings.collect { currentSettings ->
                policy = Policy(
                    enabled = currentSettings.breakReminderEnabled,
                    useMillis = currentSettings.breakUseMinutes * MILLIS_PER_MINUTE,
                    breakMillis = currentSettings.breakDurationMinutes * MILLIS_PER_MINUTE,
                )
            }
        }
    }

    override fun stateIn(aheadMillis: Long): BreakState {
        val current = policy
        return if (current.enabled) {
            BreakPolicy.state(
                sessionStartElapsed = sessionStart,
                nowElapsed = clock.elapsedRealtime() + aheadMillis,
                useMillis = current.useMillis,
                breakMillis = current.breakMillis,
            )
        } else {
            BreakState.NONE
        }
    }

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

    private companion object {
        const val MILLIS_PER_MINUTE = 60_000L
    }
}
