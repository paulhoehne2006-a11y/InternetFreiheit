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
        get() = dateTime.dayOfWeek == DayOfWeek.SATURDAY || dateTime.dayOfWeek == DayOfWeek.SUNDAY
}
