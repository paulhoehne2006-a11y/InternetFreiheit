package com.example.internet_freiheit.domain

import com.example.internet_freiheit.domain.engine.AccessContext
import com.example.internet_freiheit.domain.engine.AccessPolicyEngine
import com.example.internet_freiheit.domain.engine.InternetPolicyEngine
import com.example.internet_freiheit.domain.model.AccessDecision
import com.example.internet_freiheit.domain.model.AccessMode
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.AppRule
import com.example.internet_freiheit.domain.model.BlockReason
import com.example.internet_freiheit.domain.model.BreakPolicy
import com.example.internet_freiheit.domain.model.EvaluationTime
import com.example.internet_freiheit.domain.model.InternetPolicy
import com.example.internet_freiheit.domain.model.MonotonicTimer
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.QuickModeState
import com.example.internet_freiheit.domain.model.TaskEffect
import com.example.internet_freiheit.domain.model.TimeWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class CategoryBudgetAndHolidayModeTest {

    private val minute = 60_000L

    // 2026-12-02 is a Wednesday (weekday).
    private val wednesday10 = time(LocalDateTime.of(2026, 12, 2, 10, 0))
    private val wednesday16 = time(LocalDateTime.of(2026, 12, 2, 16, 0))

    private fun time(dateTime: LocalDateTime, elapsed: Long = 1_000_000L) =
        EvaluationTime(elapsedRealtime = elapsed, bootCount = 2, dateTime = dateTime)

    private fun rule(
        pkg: String = "com.game.one",
        category: AppCategory = AppCategory.GAME,
        accessMode: AccessMode = AccessMode.ALLOWED,
        weekday: TimeWindow? = null,
        weekend: TimeWindow? = null,
        limit: Int? = null,
        weekendLimit: Int? = null,
        alwaysAllowed: Boolean = false,
        internetBlocked: Boolean = false,
    ) = AppRule(
        packageName = pkg,
        category = category,
        accessMode = accessMode,
        weekdayWindow = weekday,
        weekendWindow = weekend,
        dailyLimitMinutes = limit,
        alwaysAllowed = alwaysAllowed,
        internetBlocked = internetBlocked,
        updatedAtMillis = 0L,
        weekendDailyLimitMinutes = weekendLimit,
    )

    private fun context(
        rule: AppRule = rule(),
        time: EvaluationTime = wednesday10,
        usedTodayMillis: Long = 0L,
        quickModes: List<QuickModeState> = emptyList(),
        allowanceRemainingMillis: Long = 0L,
        deviceAllowanceRemainingMillis: Long = 0L,
        tasks: TaskEffect = TaskEffect.NONE,
        holidayMode: Boolean = false,
        categoryDailyLimitMinutes: Int? = null,
        categoryUsedTodayMillis: Long = 0L,
    ) = AccessContext(
        rule = rule,
        isEssential = false,
        allowanceRemainingMillis = allowanceRemainingMillis,
        usedTodayMillis = usedTodayMillis,
        quickModes = quickModes,
        time = time,
        tasks = tasks,
        deviceAllowanceRemainingMillis = deviceAllowanceRemainingMillis,
        holidayMode = holidayMode,
        categoryDailyLimitMinutes = categoryDailyLimitMinutes,
        categoryUsedTodayMillis = categoryUsedTodayMillis,
    )

    private fun activePunishment(durationMillis: Long? = 15 * minute) = QuickModeState.default(QuickMode.PUNISHMENT).copy(
        isActive = true,
        timer = durationMillis?.let { MonotonicTimer.start(it, nowElapsedRealtime = 1_000_000L, bootCount = 2) },
    )

    @Test
    fun holidayModeUsesWeekendDailyLimitAndWeekendWindowOnWeekdays() {
        val weekdayWindow = TimeWindow.of(15, 0, 17, 0)
        val weekendWindow = TimeWindow.of(9, 0, 19, 0)
        val appRule = rule(
            accessMode = AccessMode.TIME_WINDOW,
            weekday = weekdayWindow,
            weekend = weekendWindow,
            limit = 30,
            weekendLimit = 90,
        )

        // Regular Wednesday 10:00 -> blocked by weekday window.
        assertEquals(
            AccessDecision.Blocked(BlockReason.OutsideTimeWindow(weekdayWindow)),
            AccessPolicyEngine.evaluate(context(appRule, time = wednesday10, holidayMode = false)),
        )
        // Holiday Wednesday 10:00 -> weekend window (09:00-19:00) applies -> allowed.
        assertEquals(
            AccessDecision.Allowed,
            AccessPolicyEngine.evaluate(context(appRule, time = wednesday10, holidayMode = true)),
        )

        // Regular Wednesday 16:00 with 45 min used -> blocked by 30-min weekday limit.
        assertEquals(
            AccessDecision.Blocked(BlockReason.DailyLimitReached(30)),
            AccessPolicyEngine.evaluate(context(appRule, time = wednesday16, usedTodayMillis = 45 * minute, holidayMode = false)),
        )
        // Holiday Wednesday 16:00 with 45 min used -> 90-min weekend limit applies -> allowed, 45 min left.
        assertEquals(
            AccessDecision.Allowed,
            AccessPolicyEngine.evaluate(context(appRule, time = wednesday16, usedTodayMillis = 45 * minute, holidayMode = true)),
        )
        assertEquals(
            45 * minute,
            AccessPolicyEngine.nextChangeInMillis(context(appRule, time = wednesday16, usedTodayMillis = 45 * minute, holidayMode = true)),
        )
        // Holiday Wednesday 16:00 with 90 min used -> blocked by 90-min weekend limit.
        assertEquals(
            AccessDecision.Blocked(BlockReason.DailyLimitReached(90)),
            AccessPolicyEngine.evaluate(context(appRule, time = wednesday16, usedTodayMillis = 90 * minute, holidayMode = true)),
        )
    }

    @Test
    fun categoryLimitBlocksAtEffectiveLimitWithBonusMinutesAndSchedulesNextChange() {
        val gameRule = rule(category = AppCategory.GAME, limit = null)
        val bonus = TaskEffect(openRequiredCount = 0, bonusMinutes = 15)

        // Without bonus: 30 min limit, 29 min used -> allowed, 1 min until category limit ends.
        val justBeforeLimit = context(
            rule = gameRule,
            categoryDailyLimitMinutes = 30,
            categoryUsedTodayMillis = 29 * minute,
        )
        assertEquals(AccessDecision.Allowed, AccessPolicyEngine.evaluate(justBeforeLimit))
        assertEquals(1 * minute, AccessPolicyEngine.nextChangeInMillis(justBeforeLimit))

        // Without bonus: 30 min used -> blocked with CategoryLimitReached(GAME, 30).
        val atLimit = justBeforeLimit.copy(categoryUsedTodayMillis = 30 * minute)
        assertEquals(
            AccessDecision.Blocked(BlockReason.CategoryLimitReached(AppCategory.GAME, 30)),
            AccessPolicyEngine.evaluate(atLimit),
        )

        // With 15 bonus minutes: effective category limit is 45 min -> 30 min used is allowed, 15 min left.
        val withBonus = atLimit.copy(tasks = bonus)
        assertEquals(AccessDecision.Allowed, AccessPolicyEngine.evaluate(withBonus))
        assertEquals(15 * minute, AccessPolicyEngine.nextChangeInMillis(withBonus))

        // At 45 min used with 15 bonus minutes -> blocked with effective limit 45.
        val atBonusLimit = withBonus.copy(categoryUsedTodayMillis = 45 * minute)
        assertEquals(
            AccessDecision.Blocked(BlockReason.CategoryLimitReached(AppCategory.GAME, 45)),
            AccessPolicyEngine.evaluate(atBonusLimit),
        )
        // Once exceeded, nextChangeInMillis falls back to midnight (14h from 10:00).
        assertEquals(14 * 60 * minute, AccessPolicyEngine.nextChangeInMillis(atBonusLimit))
    }

    @Test
    fun nextChangePicksCategoryBudgetWhenTighterThanAppDailyLimit() {
        val gameRule = rule(category = AppCategory.GAME, limit = 60)
        val ctx = context(
            rule = gameRule,
            usedTodayMillis = 10 * minute, // 50 min app limit left
            categoryDailyLimitMinutes = 30,
            categoryUsedTodayMillis = 22 * minute, // 8 min category budget left
        )
        assertEquals(AccessDecision.Allowed, AccessPolicyEngine.evaluate(ctx))
        assertEquals(8 * minute, AccessPolicyEngine.nextChangeInMillis(ctx))
    }

    @Test
    fun punishmentBeatsTemporaryAllowanceAndDeviceAllowance() {
        val punishment = listOf(activePunishment(durationMillis = 20 * minute))

        val withTempAllowance = context(
            quickModes = punishment,
            allowanceRemainingMillis = 10 * minute,
        )
        assertEquals(
            AccessDecision.Blocked(BlockReason.Punishment(20 * minute)),
            AccessPolicyEngine.evaluate(withTempAllowance),
        )

        val withDeviceAllowance = context(
            quickModes = punishment,
            deviceAllowanceRemainingMillis = 10 * minute,
        )
        assertEquals(
            AccessDecision.Blocked(BlockReason.Punishment(20 * minute)),
            AccessPolicyEngine.evaluate(withDeviceAllowance),
        )

        val withBothAllowances = context(
            quickModes = punishment,
            allowanceRemainingMillis = 10 * minute,
            deviceAllowanceRemainingMillis = 15 * minute,
        )
        assertEquals(
            AccessDecision.Blocked(BlockReason.Punishment(20 * minute)),
            AccessPolicyEngine.evaluate(withBothAllowances),
        )
    }

    @Test
    fun internetPolicyEngineProtectsEssentialPackagesInBlockAllExceptAndBlockOnly() {
        val essential = setOf("com.android.dialer", "com.example.internet_freiheit")
        val rules = listOf(
            rule("com.game.blocked", internetBlocked = true),
            rule("com.chat.allowed", alwaysAllowed = true, internetBlocked = true),
            rule("com.android.dialer", alwaysAllowed = false, internetBlocked = true),
            rule("com.example.internet_freiheit", alwaysAllowed = false, internetBlocked = true),
        )

        // BlockAllExcept keeps both whitelisted and essential packages online.
        val blockAll = InternetPolicyEngine.compute(
            blockAllInternet = true,
            rules = rules,
            essentialPackages = essential,
        )
        assertEquals(
            InternetPolicy.BlockAllExcept(setOf("com.chat.allowed", "com.android.dialer", "com.example.internet_freiheit")),
            blockAll,
        )

        // BlockOnly excludes essential and whitelisted packages even if their internetBlocked flag is true.
        val blockOnly = InternetPolicyEngine.compute(
            blockAllInternet = false,
            rules = rules,
            essentialPackages = essential,
        )
        assertEquals(
            InternetPolicy.BlockOnly(setOf("com.game.blocked")),
            blockOnly,
        )

        // If only essential packages have internetBlocked = true, the policy stays Unrestricted.
        val onlyEssentialsMarked = InternetPolicyEngine.compute(
            blockAllInternet = false,
            rules = listOf(rule("com.android.dialer", internetBlocked = true)),
            essentialPackages = essential,
        )
        assertEquals(InternetPolicy.Unrestricted, onlyEssentialsMarked)
    }

    @Test
    fun breakPolicyDoesNotResetSessionAfterFiveMinOffDuringTenMinBreak() {
        val sessionStart = 0L
        // Forced 10-min break starts at 45 min; screen turns off right when the break begins.
        val offAtBreakStart = BreakPolicy.USE_MILLIS // 45 min, 10 min break remaining

        // After 5 minutes with screen off during a 10-minute break -> must NOT reset.
        assertFalse(
            BreakPolicy.shouldResetSession(
                sessionStartElapsed = sessionStart,
                screenOffElapsed = offAtBreakStart,
                nowElapsed = offAtBreakStart + BreakPolicy.RESET_OFF_MILLIS,
            ),
        )
        // Still 1 ms before the full 10-min remaining break finishes -> must NOT reset.
        assertFalse(
            BreakPolicy.shouldResetSession(
                sessionStartElapsed = sessionStart,
                screenOffElapsed = offAtBreakStart,
                nowElapsed = offAtBreakStart + BreakPolicy.BREAK_MILLIS - 1L,
            ),
        )
        // After the full 10-min remaining break finishes -> resets.
        assertTrue(
            BreakPolicy.shouldResetSession(
                sessionStartElapsed = sessionStart,
                screenOffElapsed = offAtBreakStart,
                nowElapsed = offAtBreakStart + BreakPolicy.BREAK_MILLIS,
            ),
        )

        // Screen off 3 minutes into the break (7 min remaining): 5 min off is still too short, 7 min resets.
        val offMidBreak = BreakPolicy.USE_MILLIS + 3 * minute
        assertFalse(BreakPolicy.shouldResetSession(sessionStart, offMidBreak, offMidBreak + 5 * minute))
        assertFalse(BreakPolicy.shouldResetSession(sessionStart, offMidBreak, offMidBreak + 7 * minute - 1L))
        assertTrue(BreakPolicy.shouldResetSession(sessionStart, offMidBreak, offMidBreak + 7 * minute))

        // Screen off with only 2 min of break left still requires at least RESET_OFF_MILLIS (5 min).
        val offNearBreakEnd = BreakPolicy.USE_MILLIS + 8 * minute
        assertFalse(BreakPolicy.shouldResetSession(sessionStart, offNearBreakEnd, offNearBreakEnd + 2 * minute))
        assertTrue(BreakPolicy.shouldResetSession(sessionStart, offNearBreakEnd, offNearBreakEnd + BreakPolicy.RESET_OFF_MILLIS))

        // Outside a break, 5 min off resets immediately.
        val offDuringUse = 20 * minute
        assertFalse(BreakPolicy.shouldResetSession(sessionStart, offDuringUse, offDuringUse + BreakPolicy.RESET_OFF_MILLIS - 1L))
        assertTrue(BreakPolicy.shouldResetSession(sessionStart, offDuringUse, offDuringUse + BreakPolicy.RESET_OFF_MILLIS))
    }
}
