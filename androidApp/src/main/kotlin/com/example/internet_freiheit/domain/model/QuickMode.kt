package com.example.internet_freiheit.domain.model

enum class QuickMode {
    /** Blocks entertainment, social media and browsers; learning apps stay open. */
    LEARNING,

    /** Scheduled night lock; only phone/emergency and clock stay usable. */
    BEDTIME,

    /** Immediate full lock of all non-essential apps. */
    PUNISHMENT,
}

/**
 * Persisted state of a quick mode.
 *
 * @property timer remaining lock duration; null while inactive or when active until manual deactivation.
 * @property schedule automatic daily window (used by [QuickMode.BEDTIME]).
 * @property scheduleSkippedEpochDay start day of a schedule occurrence the parent ended early; that
 *   occurrence stays off, the next one applies again.
 */
data class QuickModeState(
    val mode: QuickMode,
    val isActive: Boolean,
    val timer: MonotonicTimer?,
    val schedule: TimeWindow?,
    val isScheduleEnabled: Boolean,
    val updatedAtMillis: Long,
    val scheduleSkippedEpochDay: Long? = null,
) {
    companion object {
        val DEFAULT_BEDTIME_WINDOW: TimeWindow = TimeWindow.of(20, 30, 7, 0)

        fun default(mode: QuickMode): QuickModeState = QuickModeState(
            mode = mode,
            isActive = false,
            timer = null,
            schedule = if (mode == QuickMode.BEDTIME) DEFAULT_BEDTIME_WINDOW else null,
            isScheduleEnabled = false,
            updatedAtMillis = 0L,
        )
    }
}
