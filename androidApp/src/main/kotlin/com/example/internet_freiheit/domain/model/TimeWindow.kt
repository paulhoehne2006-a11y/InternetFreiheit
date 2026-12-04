package com.example.internet_freiheit.domain.model

/**
 * Daily time window expressed in minutes since midnight.
 *
 * A window whose end lies before its start crosses midnight (e.g. 20:30 – 07:00).
 * [endMinuteOfDay] may be [MINUTES_PER_DAY] to express "until end of day".
 */
data class TimeWindow(
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
) {
    init {
        require(startMinuteOfDay in 0 until MINUTES_PER_DAY) { "startMinuteOfDay out of range: $startMinuteOfDay" }
        require(endMinuteOfDay in 0..MINUTES_PER_DAY) { "endMinuteOfDay out of range: $endMinuteOfDay" }
        require(startMinuteOfDay != endMinuteOfDay) { "startMinuteOfDay and endMinuteOfDay must differ: $startMinuteOfDay" }
    }

    val crossesMidnight: Boolean
        get() = endMinuteOfDay < startMinuteOfDay

    fun contains(minuteOfDay: Int): Boolean =
        if (crossesMidnight) {
            minuteOfDay >= startMinuteOfDay || minuteOfDay < endMinuteOfDay
        } else {
            minuteOfDay in startMinuteOfDay until endMinuteOfDay
        }

    /** [minuteOfDay] lies in the occurrence of this window that started today. */
    fun containsStartedToday(minuteOfDay: Int): Boolean =
        if (crossesMidnight) minuteOfDay >= startMinuteOfDay else minuteOfDay in startMinuteOfDay until endMinuteOfDay

    /** [minuteOfDay] lies in the part after midnight of the occurrence that started yesterday. */
    fun containsStartedYesterday(minuteOfDay: Int): Boolean = crossesMidnight && minuteOfDay < endMinuteOfDay

    companion object {
        const val MINUTES_PER_DAY = 24 * 60

        fun of(startHour: Int, startMinute: Int, endHour: Int, endMinute: Int): TimeWindow {
            require(startHour in 0..23) { "startHour out of range: $startHour" }
            require(startMinute in 0..59) { "startMinute out of range: $startMinute" }
            require(endHour in 0..24) { "endHour out of range: $endHour" }
            require(endMinute in 0..59) { "endMinute out of range: $endMinute" }
            require(endHour < 24 || endMinute == 0) { "endMinute must be 0 when endHour is 24: $endMinute" }
            return TimeWindow(startHour * 60 + startMinute, endHour * 60 + endMinute)
        }
    }
}
