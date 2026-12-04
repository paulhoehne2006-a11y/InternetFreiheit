package com.example.internet_freiheit.domain.usecase

import com.example.internet_freiheit.domain.engine.QuickModeEvaluator
import com.example.internet_freiheit.domain.model.MonotonicTimer
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.TimeWindow
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.domain.repository.QuickModeRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.time.evaluationTime
import javax.inject.Inject

class ActivateQuickModeUseCase @Inject constructor(
    private val repository: QuickModeRepository,
    private val session: ParentSessionRepository,
    private val clock: ClockSource,
) {
    /**
     * @param durationMillis null = active until manually deactivated. Punishment also ends every
     *   running special allowance (device-wide and per app): a lock always wins over them.
     */
    suspend operator fun invoke(mode: QuickMode, durationMillis: Long?) {
        require(durationMillis == null || durationMillis > 0L) { "durationMillis must be positive" }
        repository.updateState(mode) { state ->
            state.copy(
                isActive = true,
                timer = durationMillis?.let { MonotonicTimer.start(it, clock.elapsedRealtime(), clock.bootCount()) },
                updatedAtMillis = clock.currentTimeMillis(),
            )
        }
        if (mode == QuickMode.PUNISHMENT) {
            session.endDeviceAllowance()
            session.endAppAllowances()
        }
    }
}

/** Adds [extraMillis] to a mode running with a timer; false if it is not running with one. */
class ExtendQuickModeUseCase @Inject constructor(
    private val repository: QuickModeRepository,
    private val clock: ClockSource,
) {
    suspend operator fun invoke(mode: QuickMode, extraMillis: Long): Boolean {
        require(extraMillis > 0L) { "extraMillis must be positive" }
        var extendedNow = false
        repository.updateState(mode) { state ->
            // Read inside the lock so the extension counts from the moment it is written.
            val extended = QuickModeEvaluator.extend(state, extraMillis, clock.evaluationTime())
            extendedNow = extended != null
            extended?.copy(updatedAtMillis = clock.currentTimeMillis()) ?: state
        }
        return extendedNow
    }
}

/** Ends the running occurrence of a mode's schedule (e.g. tonight's bedtime); the next one applies again. */
class EndScheduledModeTodayUseCase @Inject constructor(
    private val repository: QuickModeRepository,
    private val clock: ClockSource,
) {
    suspend operator fun invoke(mode: QuickMode) {
        repository.updateState(mode) { state ->
            val startDay = QuickModeEvaluator.scheduleOccurrenceStartDay(state, clock.evaluationTime()) ?: return@updateState state
            state.copy(scheduleSkippedEpochDay = startDay, updatedAtMillis = clock.currentTimeMillis())
        }
    }
}

class DeactivateQuickModeUseCase @Inject constructor(
    private val repository: QuickModeRepository,
    private val clock: ClockSource,
) {
    suspend operator fun invoke(mode: QuickMode) {
        repository.updateState(mode) { state ->
            state.copy(isActive = false, timer = null, updatedAtMillis = clock.currentTimeMillis())
        }
    }
}

class UpdateQuickModeScheduleUseCase @Inject constructor(
    private val repository: QuickModeRepository,
    private val clock: ClockSource,
) {
    /** A changed schedule starts fresh: an earlier "skip tonight" no longer applies to it. */
    suspend operator fun invoke(mode: QuickMode, enabled: Boolean, window: TimeWindow) {
        repository.updateState(mode) { state ->
            state.copy(
                schedule = window,
                isScheduleEnabled = enabled,
                scheduleSkippedEpochDay = null,
                updatedAtMillis = clock.currentTimeMillis(),
            )
        }
    }
}

/**
 * Deactivates modes whose duration ran out and checkpoints running timers so a reboot
 * loses at most one interval of progress.
 */
class MaintainQuickModeTimersUseCase @Inject constructor(
    private val repository: QuickModeRepository,
    private val clock: ClockSource,
) {
    suspend operator fun invoke() {
        QuickMode.entries.forEach { mode ->
            repository.updateState(mode) { state ->
                val timer = state.timer
                if (timer == null || !state.isActive) return@updateState state
                // Per mode and inside the lock: the clock must not be older than a concurrent update.
                val time = clock.evaluationTime()
                if (QuickModeEvaluator.isManualTimerExpired(state, time)) {
                    state.copy(isActive = false, timer = null, updatedAtMillis = clock.currentTimeMillis())
                } else {
                    state.copy(timer = timer.checkpoint(time.elapsedRealtime, time.bootCount))
                }
            }
        }
    }
}
