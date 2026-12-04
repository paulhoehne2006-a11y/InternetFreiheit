package com.example.internet_freiheit.domain

import com.example.internet_freiheit.domain.engine.AccessContext
import com.example.internet_freiheit.domain.engine.AccessPolicyEngine
import com.example.internet_freiheit.domain.engine.InternetPolicyEngine
import com.example.internet_freiheit.domain.model.AccessDecision
import com.example.internet_freiheit.domain.model.AccessMode
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.AppRule
import com.example.internet_freiheit.domain.model.BlockReason
import com.example.internet_freiheit.domain.model.BreakState
import com.example.internet_freiheit.domain.model.EvaluationTime
import com.example.internet_freiheit.domain.model.InternetPolicy
import com.example.internet_freiheit.domain.model.MonotonicTimer
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.QuickModeState
import com.example.internet_freiheit.domain.model.TaskEffect
import com.example.internet_freiheit.domain.model.TimeWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class PolicyEngineTest {

    // 2026-12-02 is a Wednesday, 2026-12-05 a Saturday.
    private val wednesdayNoon = time(LocalDateTime.of(2026, 12, 2, 12, 0))
    private val saturdayNoon = time(LocalDateTime.of(2026, 12, 5, 12, 0))

    private fun time(dateTime: LocalDateTime, elapsed: Long = 1_000_000L) =
        EvaluationTime(elapsedRealtime = elapsed, bootCount = 3, dateTime = dateTime)

    private fun rule(
        pkg: String = "com.game",
        category: AppCategory = AppCategory.GAME,
        accessMode: AccessMode = AccessMode.ALLOWED,
        weekday: TimeWindow? = null,
        weekend: TimeWindow? = null,
        limit: Int? = null,
        alwaysAllowed: Boolean = false,
        internetBlocked: Boolean = false,
    ) = AppRule(pkg, category, accessMode, weekday, weekend, limit, alwaysAllowed, internetBlocked, 0L)

    private fun context(
        rule: AppRule,
        time: EvaluationTime = wednesdayNoon,
        quickModes: List<QuickModeState> = emptyList(),
        usedMillis: Long = 0L,
        essential: Boolean = false,
        allowance: Boolean = false,
        tasks: TaskEffect = TaskEffect.NONE,
        deviceAllowanceMillis: Long = 0L,
    ) = AccessContext(rule, essential, if (allowance) 60_000L else 0L, usedMillis, quickModes, time, tasks, deviceAllowanceMillis)

    private fun activeMode(mode: QuickMode, durationMillis: Long? = null) = QuickModeState.default(mode).copy(
        isActive = true,
        timer = durationMillis?.let { MonotonicTimer.start(it, nowElapsedRealtime = 1_000_000L, bootCount = 3) },
    )

    @Test
    fun allowedByDefault() {
        assertEquals(AccessDecision.Allowed, AccessPolicyEngine.evaluate(context(rule())))
    }

    @Test
    fun blockedRule() {
        assertEquals(
            AccessDecision.Blocked(BlockReason.AppBlocked),
            AccessPolicyEngine.evaluate(context(rule(accessMode = AccessMode.BLOCKED))),
        )
    }

    @Test
    fun essentialAndWhitelistOverrideEverything() {
        val punishment = listOf(activeMode(QuickMode.PUNISHMENT))
        val blocked = rule(accessMode = AccessMode.BLOCKED)
        assertEquals(AccessDecision.Allowed, AccessPolicyEngine.evaluate(context(blocked, quickModes = punishment, essential = true)))
        assertEquals(
            AccessDecision.Allowed,
            AccessPolicyEngine.evaluate(context(rule(accessMode = AccessMode.BLOCKED, alwaysAllowed = true), quickModes = punishment)),
        )
    }

    @Test
    fun punishmentReportsRemainingTimeAndWinsOverBedtime() {
        val decision = AccessPolicyEngine.evaluate(
            context(rule(), quickModes = listOf(activeMode(QuickMode.BEDTIME), activeMode(QuickMode.PUNISHMENT, 3_600_000L))),
        )
        assertEquals(AccessDecision.Blocked(BlockReason.Punishment(3_600_000L)), decision)
    }

    @Test
    fun scheduledBedtimeBlocksAtNight() {
        val bedtime = QuickModeState.default(QuickMode.BEDTIME).copy(isScheduleEnabled = true)
        val night = time(LocalDateTime.of(2026, 12, 2, 22, 15))
        assertEquals(
            AccessDecision.Blocked(BlockReason.Bedtime(endMinuteOfDay = 7 * 60, remainingMillis = null)),
            AccessPolicyEngine.evaluate(context(rule(), time = night, quickModes = listOf(bedtime))),
        )
        assertEquals(AccessDecision.Allowed, AccessPolicyEngine.evaluate(context(rule(), quickModes = listOf(bedtime))))
    }

    @Test
    fun learningModeBlocksOnlyDistractingCategories() {
        val learning = listOf(activeMode(QuickMode.LEARNING))
        assertEquals(
            AccessDecision.Blocked(BlockReason.LearningMode(null)),
            AccessPolicyEngine.evaluate(context(rule(category = AppCategory.SOCIAL_MEDIA), quickModes = learning)),
        )
        assertEquals(
            AccessDecision.Allowed,
            AccessPolicyEngine.evaluate(context(rule(category = AppCategory.LEARNING), quickModes = learning)),
        )
    }

    @Test
    fun timeWindowsDistinguishWeekdayAndWeekend() {
        val afternoon = TimeWindow.of(15, 0, 18, 0)
        val timed = rule(accessMode = AccessMode.TIME_WINDOW, weekday = afternoon, weekend = null)
        assertEquals(
            AccessDecision.Blocked(BlockReason.OutsideTimeWindow(afternoon)),
            AccessPolicyEngine.evaluate(context(timed)),
        )
        assertEquals(
            AccessDecision.Allowed,
            AccessPolicyEngine.evaluate(context(timed, time = time(LocalDateTime.of(2026, 12, 2, 16, 0)))),
        )
        assertEquals(
            AccessDecision.Blocked(BlockReason.NotAllowedToday),
            AccessPolicyEngine.evaluate(context(timed, time = saturdayNoon)),
        )
    }

    @Test
    fun dailyLimitBlocksWhenUsedUp() {
        val limited = rule(limit = 30)
        assertEquals(AccessDecision.Allowed, AccessPolicyEngine.evaluate(context(limited, usedMillis = 29 * 60_000L)))
        assertEquals(
            AccessDecision.Blocked(BlockReason.DailyLimitReached(30)),
            AccessPolicyEngine.evaluate(context(limited, usedMillis = 30 * 60_000L)),
        )
    }

    @Test
    fun internetUnrestrictedWithoutBlocks() {
        assertEquals(InternetPolicy.Unrestricted, InternetPolicyEngine.compute(false, listOf(rule())))
    }

    @Test
    fun internetBlockAllKeepsWhitelist() {
        val policy = InternetPolicyEngine.compute(
            blockAllInternet = true,
            rules = listOf(rule("a"), rule("b", alwaysAllowed = true)),
        )
        assertEquals(InternetPolicy.BlockAllExcept(setOf("b")), policy)
    }

    @Test
    fun internetFollowsOnlyPerAppSwitch() {
        val rules = listOf(
            rule("game", internetBlocked = true),
            rule("browser", category = AppCategory.BROWSER),
            rule("social", category = AppCategory.SOCIAL_MEDIA),
            rule("whitelisted", category = AppCategory.BROWSER, internetBlocked = true, alwaysAllowed = true),
        )
        val policy = InternetPolicyEngine.compute(false, rules)
        assertTrue(policy is InternetPolicy.BlockOnly)
        // Browsers and social media are not cut off implicitly; the whitelist wins over the switch.
        assertEquals(setOf("game"), (policy as InternetPolicy.BlockOnly).blockedPackages)
    }

    @Test
    fun nextChangeIsMidnightWithoutAnyBoundary() {
        // Wednesday 12:00 -> 12 h until midnight.
        assertEquals(12 * 3_600_000L, AccessPolicyEngine.nextChangeInMillis(context(rule())))
    }

    @Test
    fun nextChangeFollowsTimeWindowAndLimit() {
        val timed = rule(accessMode = AccessMode.TIME_WINDOW, weekday = TimeWindow.of(15, 0, 18, 0))
        assertEquals(3 * 3_600_000L, AccessPolicyEngine.nextChangeInMillis(context(timed)))
        val limited = rule(limit = 30)
        assertEquals(10 * 60_000L, AccessPolicyEngine.nextChangeInMillis(context(limited, usedMillis = 20 * 60_000L)))
        // A used-up limit only changes at midnight.
        assertEquals(12 * 3_600_000L, AccessPolicyEngine.nextChangeInMillis(context(limited, usedMillis = 40 * 60_000L)))
    }

    @Test
    fun nextChangeFollowsTimersAllowanceAndSchedules() {
        val punishment = listOf(activeMode(QuickMode.PUNISHMENT, 90_000L))
        assertEquals(90_000L, AccessPolicyEngine.nextChangeInMillis(context(rule(), quickModes = punishment)))
        assertEquals(60_000L, AccessPolicyEngine.nextChangeInMillis(context(rule(), allowance = true)))
        val bedtime = QuickModeState.default(QuickMode.BEDTIME).copy(isScheduleEnabled = true)
        val evening = time(LocalDateTime.of(2026, 12, 2, 20, 0, 30))
        assertEquals(29 * 60_000L + 30_000L, AccessPolicyEngine.nextChangeInMillis(context(rule(), time = evening, quickModes = listOf(bedtime))))
    }

    @Test
    fun openRequiredTasksBlockDistractingAppsOnly() {
        val open = TaskEffect(openRequiredCount = 2, bonusMinutes = 0)
        assertEquals(
            AccessDecision.Blocked(BlockReason.TasksOpen(2)),
            AccessPolicyEngine.evaluate(context(rule(category = AppCategory.GAME), tasks = open)),
        )
        assertEquals(
            AccessDecision.Allowed,
            AccessPolicyEngine.evaluate(context(rule(category = AppCategory.LEARNING), tasks = open)),
        )
    }

    @Test
    fun bonusMinutesRaiseDailyLimit() {
        val limited = rule(limit = 30)
        val used = 40 * 60_000L
        val withoutBonus = AccessPolicyEngine.evaluate(context(limited, usedMillis = used))
        assertTrue((withoutBonus as AccessDecision.Blocked).reason is BlockReason.DailyLimitReached)
        assertEquals(
            AccessDecision.Allowed,
            AccessPolicyEngine.evaluate(context(limited, usedMillis = used, tasks = TaskEffect(0, bonusMinutes = 15))),
        )
        assertEquals(1440, AccessPolicyEngine.effectiveDailyLimitMinutes(1430, TaskEffect(0, bonusMinutes = 60)))
    }

    @Test
    fun weekendLimitAppliesOnlyOnSaturdayAndSunday() {
        val limited = rule(limit = 30).copy(weekendDailyLimitMinutes = 90)
        val used = 60 * 60_000L
        val weekday = AccessPolicyEngine.evaluate(context(limited, usedMillis = used))
        assertEquals(AccessDecision.Blocked(BlockReason.DailyLimitReached(30)), weekday)
        assertEquals(AccessDecision.Allowed, AccessPolicyEngine.evaluate(context(limited, time = saturdayNoon, usedMillis = used)))
        assertEquals(30 * 60_000L, AccessPolicyEngine.nextChangeInMillis(context(limited, time = saturdayNoon, usedMillis = used)))
        // Without an own weekend limit the weekday limit applies on weekends too.
        val plain = rule(limit = 30)
        assertTrue(AccessPolicyEngine.evaluate(context(plain, time = saturdayNoon, usedMillis = used)) is AccessDecision.Blocked)
    }

    @Test
    fun screenBreakPausesDistractingAppsOnly() {
        val onBreak = BreakState(breakRemainingMillis = 4 * 60_000L, untilBreakMillis = null)
        assertEquals(
            AccessDecision.Blocked(BlockReason.ScreenBreak(4 * 60_000L)),
            AccessPolicyEngine.evaluate(context(rule()).copy(breakState = onBreak)),
        )
        assertEquals(
            AccessDecision.Allowed,
            AccessPolicyEngine.evaluate(context(rule(category = AppCategory.LEARNING)).copy(breakState = onBreak)),
        )
        val soon = BreakState(breakRemainingMillis = 0L, untilBreakMillis = 90_000L)
        assertEquals(90_000L, AccessPolicyEngine.nextChangeInMillis(context(rule()).copy(breakState = soon)))
    }

    @Test
    fun deviceAllowanceLiftsTimeRulesButNotLocks() {
        val allowance = 60_000L
        // Time-based rules are lifted.
        listOf(
            context(rule(), tasks = TaskEffect(3, 0), deviceAllowanceMillis = allowance),
            context(rule(), quickModes = listOf(activeMode(QuickMode.BEDTIME)), deviceAllowanceMillis = allowance),
            context(rule(), quickModes = listOf(activeMode(QuickMode.LEARNING)), deviceAllowanceMillis = allowance),
            context(rule(limit = 10), usedMillis = 20 * 60_000L, deviceAllowanceMillis = allowance),
            context(rule(accessMode = AccessMode.TIME_WINDOW, weekday = TimeWindow.of(14, 0, 15, 0)), deviceAllowanceMillis = allowance),
        ).forEach { assertEquals(AccessDecision.Allowed, AccessPolicyEngine.evaluate(it)) }

        // Locks win: punishment and blocked apps stay locked.
        assertEquals(
            AccessDecision.Blocked(BlockReason.Punishment(null)),
            AccessPolicyEngine.evaluate(context(rule(), quickModes = listOf(activeMode(QuickMode.PUNISHMENT)), deviceAllowanceMillis = allowance)),
        )
        assertEquals(
            AccessDecision.Blocked(BlockReason.AppBlocked),
            AccessPolicyEngine.evaluate(context(rule(accessMode = AccessMode.BLOCKED), deviceAllowanceMillis = allowance)),
        )
    }

    @Test
    fun punishmentAndBlockedAppBeatParentAllowanceForOneApp() {
        val punished = context(rule(), quickModes = listOf(activeMode(QuickMode.PUNISHMENT)), allowance = true)
        assertTrue(AccessPolicyEngine.evaluate(punished) is AccessDecision.Blocked)
        val blocked = context(rule(accessMode = AccessMode.BLOCKED), allowance = true)
        assertEquals(AccessDecision.Blocked(BlockReason.AppBlocked), AccessPolicyEngine.evaluate(blocked))
    }

    @Test
    fun parentAllowanceForOneAppLiftsTimeRules() {
        val limited = context(rule(limit = 10), usedMillis = 20 * 60_000L, allowance = true)
        assertEquals(AccessDecision.Allowed, AccessPolicyEngine.evaluate(limited))
        val bedtime = context(rule(), quickModes = listOf(activeMode(QuickMode.BEDTIME)), allowance = true)
        assertEquals(AccessDecision.Allowed, AccessPolicyEngine.evaluate(bedtime))
    }

    @Test
    fun nextChangeOfEssentialAndWhitelistedAppsIsOnlyMidnight() {
        val timers = listOf(activeMode(QuickMode.PUNISHMENT, 90_000L))
        val midnight = 12 * 3_600_000L
        assertEquals(midnight, AccessPolicyEngine.nextChangeInMillis(context(rule(), quickModes = timers, essential = true)))
        assertEquals(midnight, AccessPolicyEngine.nextChangeInMillis(context(rule(alwaysAllowed = true, limit = 5), quickModes = timers)))
    }

    @Test
    fun internetEssentialPackagesAreNeverCutOff() {
        val all = InternetPolicyEngine.compute(true, listOf(rule("a"), rule("b", alwaysAllowed = true)), setOf("sys"))
        assertEquals(InternetPolicy.BlockAllExcept(setOf("b", "sys")), all)
        val only = InternetPolicyEngine.compute(false, listOf(rule("a", internetBlocked = true), rule("sys", internetBlocked = true)), setOf("sys"))
        assertEquals(InternetPolicy.BlockOnly(setOf("a")), only)
        assertEquals(InternetPolicy.Unrestricted, InternetPolicyEngine.compute(false, listOf(rule("sys", internetBlocked = true)), setOf("sys")))
    }

    @Test
    fun windowPastMidnightBelongsToTheDayItStarted() {
        // Friday 20:00 – 01:00 on weekdays, no window at the weekend.
        val rule = rule(accessMode = AccessMode.TIME_WINDOW, weekday = TimeWindow.of(20, 0, 1, 0), weekend = null)
        val saturdayHalfPastMidnight = time(LocalDateTime.of(2026, 12, 5, 0, 30))
        assertEquals(AccessDecision.Allowed, AccessPolicyEngine.evaluate(context(rule, time = saturdayHalfPastMidnight)))
        // Saturday 20:00 – 01:00 at the weekend only: Monday 00:30 still belongs to Sunday.
        val weekendRule = rule(accessMode = AccessMode.TIME_WINDOW, weekday = null, weekend = TimeWindow.of(20, 0, 1, 0))
        val mondayHalfPastMidnight = time(LocalDateTime.of(2026, 12, 7, 0, 30))
        assertEquals(AccessDecision.Allowed, AccessPolicyEngine.evaluate(context(weekendRule, time = mondayHalfPastMidnight)))
        // Monday 20:30 has no weekday window.
        assertEquals(
            AccessDecision.Blocked(BlockReason.NotAllowedToday),
            AccessPolicyEngine.evaluate(context(weekendRule, time = time(LocalDateTime.of(2026, 12, 7, 20, 30)))),
        )
    }

    @Test
    fun nextChangeIncludesDeviceAllowanceEnd() {
        val next = AccessPolicyEngine.nextChangeInMillis(context(rule(), deviceAllowanceMillis = 90_000L))
        assertTrue("expected <= 90s, was $next", next <= 90_000L)
    }

    @Test
    fun handSetClockLocksEverythingButWhitelistAndAllowances() {
        val locked = context(rule(category = AppCategory.LEARNING)).copy(clockChanged = true)
        assertEquals(AccessDecision.Blocked(BlockReason.ClockChanged), AccessPolicyEngine.evaluate(locked))
        assertEquals(AccessDecision.Allowed, AccessPolicyEngine.evaluate(locked.copy(rule = rule(alwaysAllowed = true))))
        assertEquals(AccessDecision.Allowed, AccessPolicyEngine.evaluate(locked.copy(isEssential = true)))
        assertEquals(AccessDecision.Allowed, AccessPolicyEngine.evaluate(locked.copy(deviceAllowanceRemainingMillis = 60_000L)))
    }
}
