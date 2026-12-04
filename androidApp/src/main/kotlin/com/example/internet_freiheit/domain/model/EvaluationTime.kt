package com.example.internet_freiheit.domain.model

import java.time.DayOfWeek
import java.time.LocalDateTime

/** Snapshot of both clocks used for one evaluation. */
data class EvaluationTime(
    val elapsedRealtime: Long,
    val bootCount: Int,
    val dateTime: LocalDateTime,
) {
    val minuteOfDay: Int
        get() = dateTime.hour * 60 + dateTime.minute

    val isWeekend: Boolean
        get() = dateTime.dayOfWeek.isWeekend()

    /** Day type of yesterday, which still rules the part of a window that runs past midnight. */
    val isWeekendYesterday: Boolean
        get() = dateTime.dayOfWeek.minus(1).isWeekend()

    private fun DayOfWeek.isWeekend(): Boolean = this == DayOfWeek.SATURDAY || this == DayOfWeek.SUNDAY
}
