package com.example.internet_freiheit.domain

import com.example.internet_freiheit.domain.model.AccessDecision
import com.example.internet_freiheit.domain.model.AccessMode
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.AppRule
import com.example.internet_freiheit.domain.model.BlockReason
import com.example.internet_freiheit.domain.model.EvaluationTime
import com.example.internet_freiheit.domain.model.InstalledApp
import com.example.internet_freiheit.domain.model.TimeWindow
import com.example.internet_freiheit.domain.usecase.ChildOverviewCalculator
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class ChildOverviewCalculatorTest {

    // Wednesday 16:00.
    private val time = EvaluationTime(elapsedRealtime = 1_000_000L, bootCount = 1, dateTime = LocalDateTime.of(2026, 12, 2, 16, 0))

    private fun app(pkg: String, essential: Boolean = false) =
        InstalledApp(pkg, pkg.uppercase(), isSystemApp = false, inferredCategory = AppCategory.GAME, isEssential = essential, isDefaultWhitelisted = false)

    private fun rule(
        pkg: String,
        mode: AccessMode = AccessMode.ALLOWED,
        window: TimeWindow? = null,
        limit: Int? = null,
        alwaysAllowed: Boolean = false,
    ) = AppRule(pkg, AppCategory.GAME, mode, window, null, limit, alwaysAllowed, false, 0L)

    @Test
    fun splitsAppsIntoRestrictedAndBlocked() {
        val apps = listOf(app("free"), app("limited"), app("window"), app("blocked"), app("used_up"), app("white"), app("launcher", essential = true))
        val rules = listOf(
            rule("free"),
            rule("limited", limit = 60),
            rule("window", mode = AccessMode.TIME_WINDOW, window = TimeWindow.of(15, 0, 18, 0)),
            rule("blocked", mode = AccessMode.BLOCKED),
            rule("used_up", limit = 30),
            rule("white", mode = AccessMode.BLOCKED, alwaysAllowed = true),
            rule("launcher", mode = AccessMode.BLOCKED),
        ).associateBy { it.packageName }
        val usage = mapOf("limited" to 20 * 60_000L, "used_up" to 31 * 60_000L)

        val overview = ChildOverviewCalculator.calculate(apps, rules, usage, { 0L }, emptyList(), time)

        assertEquals(listOf("limited", "window"), overview.restrictedApps.map { it.packageName })
        assertEquals(40 * 60_000L, overview.restrictedApps.first().remainingTodayMillis)
        assertEquals(TimeWindow.of(15, 0, 18, 0), overview.restrictedApps[1].todayWindow)
        assertEquals(listOf("blocked", "used_up"), overview.blockedApps.map { it.packageName })
        assertEquals(AccessDecision.Blocked(BlockReason.DailyLimitReached(30)), overview.blockedApps[1].decision)
        assertEquals(0L, overview.blockedApps[1].remainingTodayMillis)
    }

    @Test
    fun allowanceMakesUsedUpAppUsableButNotBlockedApp() {
        val overview = ChildOverviewCalculator.calculate(
            apps = listOf(app("used_up"), app("blocked")),
            rules = mapOf(
                "used_up" to rule("used_up", limit = 30),
                "blocked" to rule("blocked", mode = AccessMode.BLOCKED),
            ),
            usageToday = mapOf("used_up" to 31 * 60_000L),
            allowanceRemaining = { 60_000L },
            quickModes = emptyList(),
            time = time,
        )
        // A parent's allowance lifts the daily limit, but an app the parent blocked stays blocked.
        assertEquals(listOf("blocked"), overview.blockedApps.map { it.packageName })
    }
}
