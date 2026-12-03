package com.example.internet_freiheit.domain.engine

import com.example.internet_freiheit.domain.model.AccessDecision
import com.example.internet_freiheit.domain.model.AccessMode
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.AppRule
import com.example.internet_freiheit.domain.model.BlockReason
import com.example.internet_freiheit.domain.model.BreakState
import com.example.internet_freiheit.domain.model.EvaluationTime
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.QuickModeState
import com.example.internet_freiheit.domain.model.TaskEffect
import com.example.internet_freiheit.domain.model.TimeWindow

data class AccessContext(
    /** Stored rule or the default rule for the app. */
    val rule: AppRule,
    val isEssential: Boolean,
    /** Remaining time of a temporary allowance granted by a parent; 0 = none. */
    val allowanceRemainingMillis: Long,
    val usedTodayMillis: Long,
    val quickModes: List<QuickModeState>,
    val time: EvaluationTime,
    val tasks: TaskEffect = TaskEffect.NONE,
    /** Remaining time of a device-wide special allowance (release PIN); 0 = none. */
    val deviceAllowanceRemainingMillis: Long = 0L,
    val breakState: BreakState = BreakState.NONE,
    /** The system clock was set by hand and no parent has confirmed it yet. */
    val clockChanged: Boolean = false,
) {
    val hasTemporaryAllowance: Boolean
        get() = allowanceRemainingMillis > 0L

    val hasDeviceAllowance: Boolean
        get() = deviceAllowanceRemainingMillis > 0L
}

/**
 * Decides whether an app may be used right now.
 *
 * Precedence: essential apps → special device allowance → parent's temporary allowance → whitelist
 * → manually changed clock → punishment → bedtime → learning mode → screen break → open required tasks → per-app access mode/time window
 * → daily limit (raised by confirmed bonus tasks).
 */
object AccessPolicyEngine {

    /** Categories that are blocked in learning mode, during a screen break or while required tasks are open. */
    val LEARNING_BLOCKED_CATEGORIES: Set<AppCategory> = setOf(
        AppCategory.ENTERTAINMENT,
        AppCategory.SOCIAL_MEDIA,
        AppCategory.BROWSER,
        AppCategory.GAME,
        AppCategory.OTHER,
    )

    fun evaluate(context: AccessContext): AccessDecision {
        val rule = context.rule
        if (context.isEssential || context.hasDeviceAllowance || context.hasTemporaryAllowance || rule.alwaysAllowed) {
            return AccessDecision.Allowed
        }
        // Every rule below depends on the clock; a hand-set clock could unlock anything.
        if (context.clockChanged) return AccessDecision.Blocked(BlockReason.ClockChanged)

        val active = QuickModeEvaluator.activeModes(context.quickModes, context.time)
        active[QuickMode.PUNISHMENT]?.let {
            return AccessDecision.Blocked(BlockReason.Punishment(it.remainingMillis))
        }
        active[QuickMode.BEDTIME]?.let {
            return AccessDecision.Blocked(BlockReason.Bedtime(it.scheduledEndMinuteOfDay, it.remainingMillis))
        }
        active[QuickMode.LEARNING]?.let {
            if (rule.category in LEARNING_BLOCKED_CATEGORIES) {
                return AccessDecision.Blocked(BlockReason.LearningMode(it.remainingMillis))
            }
        }
        if (context.breakState.isOnBreak && rule.category in LEARNING_BLOCKED_CATEGORIES) {
            return AccessDecision.Blocked(BlockReason.ScreenBreak(context.breakState.breakRemainingMillis))
        }
        if (context.tasks.openRequiredCount > 0 && rule.category in LEARNING_BLOCKED_CATEGORIES) {
            return AccessDecision.Blocked(BlockReason.TasksOpen(context.tasks.openRequiredCount))
        }

        when (rule.accessMode) {
            AccessMode.BLOCKED -> return AccessDecision.Blocked(BlockReason.AppBlocked)
            AccessMode.TIME_WINDOW -> {
                val window = (if (context.time.isWeekend) rule.weekendWindow else rule.weekdayWindow)
                    ?: return AccessDecision.Blocked(BlockReason.NotAllowedToday)
                if (!window.contains(context.time.minuteOfDay)) {
                    return AccessDecision.Blocked(BlockReason.OutsideTimeWindow(window))
                }
            }
            AccessMode.ALLOWED -> Unit
        }

        val limit = effectiveDailyLimitMinutes(rule.dailyLimitFor(context.time.isWeekend), context.tasks)
        if (limit != null && context.usedTodayMillis >= limit * MILLIS_PER_MINUTE) {
            return AccessDecision.Blocked(BlockReason.DailyLimitReached(limit))
        }
        return AccessDecision.Allowed
    }

    /** Daily limit including today's bonus minutes; null = unlimited. */
    fun effectiveDailyLimitMinutes(limitMinutes: Int?, tasks: TaskEffect): Int? =
        limitMinutes?.let { (it + tasks.bonusMinutes).coerceAtMost(TimeWindow.MINUTES_PER_DAY) }

    /**
     * Milliseconds until the decision for [context] can change at the earliest without any user
     * action: end of an allowance or quick-mode timer, a schedule or time-window boundary, midnight
     * (weekday/weekend and usage reset) or the moment the daily limit is used up. Conservative: the
     * decision may also stay the same at that point. Lets the guard sleep instead of polling.
     */
    fun nextChangeInMillis(context: AccessContext): Long {
        val time = context.time
        val rule = context.rule
        val candidates = ArrayList<Long>()
        candidates += millisUntilMinuteOfDay(0, time)
        if (context.hasTemporaryAllowance) candidates += context.allowanceRemainingMillis
        if (context.hasDeviceAllowance) candidates += context.deviceAllowanceRemainingMillis
        context.tasks.changesInMillis?.let { if (it > 0L) candidates += it }
        if (context.breakState.isOnBreak) candidates += context.breakState.breakRemainingMillis
        context.breakState.untilBreakMillis?.let { candidates += it }
        context.quickModes.forEach { state ->
            val timer = state.timer
            if (state.isActive && timer != null) {
                val remaining = timer.remainingMillis(time.elapsedRealtime, time.bootCount)
                if (remaining > 0L) candidates += remaining
            }
            val schedule = state.schedule
            if (state.isScheduleEnabled && schedule != null) candidates += millisUntilBoundary(schedule, time)
        }
        if (rule.accessMode == AccessMode.TIME_WINDOW) {
            listOfNotNull(rule.weekdayWindow, rule.weekendWindow).forEach { candidates += millisUntilBoundary(it, time) }
        }
        val limit = effectiveDailyLimitMinutes(rule.dailyLimitFor(context.time.isWeekend), context.tasks)
        if (limit != null) {
            val left = limit * MILLIS_PER_MINUTE - context.usedTodayMillis
            if (left > 0L) candidates += left
        }
        return candidates.min()
    }

    private fun millisUntilBoundary(window: TimeWindow, time: EvaluationTime): Long =
        minOf(millisUntilMinuteOfDay(window.startMinuteOfDay, time), millisUntilMinuteOfDay(window.endMinuteOfDay, time))

    /** Time until the next occurrence of [minuteOfDay] (0..1440), always in the future. */
    private fun millisUntilMinuteOfDay(minuteOfDay: Int, time: EvaluationTime): Long {
        val nowMillisOfDay = time.dateTime.toLocalTime().toNanoOfDay() / NANOS_PER_MILLI
        val targetMillisOfDay = (minuteOfDay % TimeWindow.MINUTES_PER_DAY) * MILLIS_PER_MINUTE
        val diff = Math.floorMod(targetMillisOfDay - nowMillisOfDay, MILLIS_PER_DAY)
        return if (diff == 0L) MILLIS_PER_DAY else diff
    }

    private const val MILLIS_PER_MINUTE = 60_000L
    private const val MILLIS_PER_DAY = TimeWindow.MINUTES_PER_DAY * MILLIS_PER_MINUTE
    private const val NANOS_PER_MILLI = 1_000_000L
}
