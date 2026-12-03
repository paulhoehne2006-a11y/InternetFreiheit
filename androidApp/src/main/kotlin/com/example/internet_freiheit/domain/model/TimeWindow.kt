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
    }

    val crossesMidnight: Boolean
        get() = endMinuteOfDay < startMinuteOfDay

    fun contains(minuteOfDay: Int): Boolean =
        if (crossesMidnight) {
            minuteOfDay >= startMinuteOfDay || minuteOfDay < endMinuteOfDay
        } else {
            minuteOfDay in startMinuteOfDay until endMinuteOfDay
        }

    companion object {
        const val MINUTES_PER_DAY = 24 * 60

        fun of(startHour: Int, startMinute: Int, endHour: Int, endMinute: Int): TimeWindow =
            TimeWindow(startHour * 60 + startMinute, endHour * 60 + endMinute)
    }
}
