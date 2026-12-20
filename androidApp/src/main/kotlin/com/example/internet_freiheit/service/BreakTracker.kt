package com.example.internet_freiheit.service

import android.util.Log
import com.example.internet_freiheit.data.system.GuardStateStore
import com.example.internet_freiheit.domain.model.BreakPolicy
import com.example.internet_freiheit.domain.model.BreakSession
import com.example.internet_freiheit.domain.model.BreakSnapshot
import com.example.internet_freiheit.domain.model.BreakState
import com.example.internet_freiheit.domain.model.BreakTimes
import com.example.internet_freiheit.domain.model.ProtectionSettings
import com.example.internet_freiheit.domain.repository.BreakRepository
import com.example.internet_freiheit.domain.repository.ProtectionSettingsRepository
import com.example.internet_freiheit.domain.time.ClockSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Measures continuous screen time from screen on/off events. The session is stored, so restarting
 * the app or the device does not reset the break timer. Screen changes are decided with the break
 * times the parents configured, never with the defaults while those are still loading (see
 * [BreakSession]).
 */
@Singleton
class BreakTracker @Inject constructor(
    screenState: ScreenStateMonitor,
    settings: ProtectionSettingsRepository,
    private val clock: ClockSource,
    private val stateStore: GuardStateStore,
) : BreakRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Confined to the main thread; [published] mirrors what readers on other threads need. */
    private val session: BreakSession

    private class Published(val enabled: Boolean, val times: BreakTimes?, val sessionStartElapsed: Long?)

    @Volatile
    private var published = Published(enabled = false, times = null, sessionStartElapsed = null)

    init {
        val restored = stateStore.readBreakSnapshot()?.let { snapshot ->
            BreakPolicy.restore(snapshot, clock.bootCount(), clock.elapsedRealtime(), clock.currentTimeMillis())
        }
        session = BreakSession(restored?.sessionStartElapsed, restored?.screenOffElapsed)
        publish(enabled = false)
        scope.launch {
            screenState.interactive.collect { interactive ->
                if (session.onScreen(interactive, clock.elapsedRealtime())) {
                    publish(published.enabled)
                    persist()
                }
            }
        }
        scope.launch {
            settings.settings
                .catch { e ->
                    // Unreadable settings: keep tracking with the default times rather than not at all.
                    Log.w(TAG, "Reading the break settings failed", e)
                    emit(ProtectionSettings())
                }
                .collect { current ->
                    val changed = session.onTimes(
                        BreakTimes(
                            useMillis = current.breakUseMinutes * MILLIS_PER_MINUTE,
                            breakMillis = current.breakDurationMinutes * MILLIS_PER_MINUTE,
                        ),
                    )
                    publish(current.breakReminderEnabled)
                    if (changed) persist()
                }
        }
    }

    override fun stateIn(aheadMillis: Long): BreakState {
        val current = published
        val times = current.times
        if (!current.enabled || times == null) return BreakState.NONE
        return BreakPolicy.state(
            sessionStartElapsed = current.sessionStartElapsed,
            nowElapsed = clock.elapsedRealtime() + aheadMillis,
            useMillis = times.useMillis,
            breakMillis = times.breakMillis,
        )
    }

    private fun publish(enabled: Boolean) {
        published = Published(enabled, session.times, session.sessionStartElapsed)
    }

    private fun persist() {
        val nowElapsed = clock.elapsedRealtime()
        val toWall = clock.currentTimeMillis() - nowElapsed
        val start = session.sessionStartElapsed
        val off = session.screenOffElapsed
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
        const val TAG = "BreakTracker"
        const val MILLIS_PER_MINUTE = 60_000L
    }
}
