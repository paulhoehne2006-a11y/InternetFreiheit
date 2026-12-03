package com.example.internet_freiheit.domain.model

enum class AppCategory {
    COMMUNICATION,
    LEARNING,
    ENTERTAINMENT,
    SOCIAL_MEDIA,
    BROWSER,
    GAME,
    UTILITY,
    SYSTEM,
    OTHER,
}

enum class AccessMode {
    /** App may be used without time-of-day restriction (daily limit may still apply). */
    ALLOWED,

    /** App is blocked completely. */
    BLOCKED,

    /** App may only be used inside the configured weekday/weekend windows. */
    TIME_WINDOW,
}

/**
 * Parental rule for a single app.
 *
 * @property weekdayWindow allowed usage window Mon–Fri, evaluated for [AccessMode.TIME_WINDOW]; null = no usage on these days.
 * @property weekendWindow allowed usage window Sat–Sun, evaluated for [AccessMode.TIME_WINDOW]; null = no usage on these days.
 * @property dailyLimitMinutes maximum foreground minutes per day; null = unlimited. Ignored for [AccessMode.BLOCKED].
 * @property weekendDailyLimitMinutes own limit for Saturday and Sunday; null = same as [dailyLimitMinutes].
 * @property alwaysAllowed whitelisted app that stays usable even during full lock modes.
 * @property internetBlocked app is cut off from the network by the local VPN sinkhole.
 */
data class AppRule(
    val packageName: String,
    val category: AppCategory,
    val accessMode: AccessMode,
    val weekdayWindow: TimeWindow?,
    val weekendWindow: TimeWindow?,
    val dailyLimitMinutes: Int?,
    val alwaysAllowed: Boolean,
    val internetBlocked: Boolean,
    val updatedAtMillis: Long,
    val weekendDailyLimitMinutes: Int? = null,
) {
    init {
        require(packageName.isNotBlank()) { "packageName must not be blank" }
        require(dailyLimitMinutes == null || dailyLimitMinutes in 0..TimeWindow.MINUTES_PER_DAY) {
            "dailyLimitMinutes out of range: $dailyLimitMinutes"
        }
        require(weekendDailyLimitMinutes == null || weekendDailyLimitMinutes in 0..TimeWindow.MINUTES_PER_DAY) {
            "weekendDailyLimitMinutes out of range: $weekendDailyLimitMinutes"
        }
    }

    /** Daily limit that applies on a weekday or weekend day; null = unlimited. */
    fun dailyLimitFor(isWeekend: Boolean): Int? =
        if (isWeekend) weekendDailyLimitMinutes ?: dailyLimitMinutes else dailyLimitMinutes

    val hasDailyLimit: Boolean
        get() = dailyLimitMinutes != null || weekendDailyLimitMinutes != null

    companion object {
        fun default(packageName: String, category: AppCategory, nowMillis: Long): AppRule = AppRule(
            packageName = packageName,
            category = category,
            accessMode = AccessMode.ALLOWED,
            weekdayWindow = null,
            weekendWindow = null,
            dailyLimitMinutes = null,
            alwaysAllowed = false,
            internetBlocked = false,
            updatedAtMillis = nowMillis,
        )
    }
}
