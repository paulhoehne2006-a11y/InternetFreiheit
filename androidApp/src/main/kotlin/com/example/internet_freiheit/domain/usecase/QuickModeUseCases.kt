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
     * @param durationMillis null = active until manually deactivated. Punishment also ends a running
     *   special allowance: a lock always wins over it.
     */
    suspend operator fun invoke(mode: QuickMode, durationMillis: Long?) {
        require(durationMillis == null || durationMillis > 0L) { "durationMillis must be positive" }
        val state = repository.getState(mode)
        repository.saveState(
            state.copy(
                isActive = true,
                timer = durationMillis?.let { MonotonicTimer.start(it, clock.elapsedRealtime(), clock.bootCount()) },
                updatedAtMillis = clock.currentTimeMillis(),
            ),
        )
        if (mode == QuickMode.PUNISHMENT) session.endDeviceAllowance()
    }
}

/** Adds [extraMillis] to a mode running with a timer; false if it is not running with one. */
class ExtendQuickModeUseCase @Inject constructor(
    private val repository: QuickModeRepository,
    private val clock: ClockSource,
) {
    suspend operator fun invoke(mode: QuickMode, extraMillis: Long): Boolean {
        require(extraMillis > 0L) { "extraMillis must be positive" }
        val state = repository.getState(mode)
        val time = clock.evaluationTime()
        val extended = QuickModeEvaluator.extend(state, extraMillis, time) ?: return false
        repository.saveState(extended.copy(updatedAtMillis = clock.currentTimeMillis()))
        return true
    }
}

/** Ends the running occurrence of a mode's schedule (e.g. tonight's bedtime); the next one applies again. */
class EndScheduledModeTodayUseCase @Inject constructor(
    private val repository: QuickModeRepository,
    private val clock: ClockSource,
) {
    suspend operator fun invoke(mode: QuickMode) {
        val state = repository.getState(mode)
        val startDay = QuickModeEvaluator.scheduleOccurrenceStartDay(state, clock.evaluationTime()) ?: return
        repository.saveState(state.copy(scheduleSkippedEpochDay = startDay, updatedAtMillis = clock.currentTimeMillis()))
    }
}

class DeactivateQuickModeUseCase @Inject constructor(
    private val repository: QuickModeRepository,
    private val clock: ClockSource,
) {
    suspend operator fun invoke(mode: QuickMode) {
        val state = repository.getState(mode)
        repository.saveState(state.copy(isActive = false, timer = null, updatedAtMillis = clock.currentTimeMillis()))
    }
}

class UpdateQuickModeScheduleUseCase @Inject constructor(
    private val repository: QuickModeRepository,
    private val clock: ClockSource,
) {
    suspend operator fun invoke(mode: QuickMode, enabled: Boolean, window: TimeWindow) {
        val state = repository.getState(mode)
        repository.saveState(
            state.copy(schedule = window, isScheduleEnabled = enabled, updatedAtMillis = clock.currentTimeMillis()),
        )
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
        val time = clock.evaluationTime()
        QuickMode.entries.forEach { mode ->
            val state = repository.getState(mode)
            val timer = state.timer ?: return@forEach
            if (!state.isActive) return@forEach
            val updated = if (QuickModeEvaluator.isManualTimerExpired(state, time)) {
                state.copy(isActive = false, timer = null, updatedAtMillis = clock.currentTimeMillis())
            } else {
                state.copy(timer = timer.checkpoint(time.elapsedRealtime, time.bootCount))
            }
            repository.saveState(updated)
        }
    }
}
