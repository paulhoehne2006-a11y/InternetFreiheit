package com.example.internet_freiheit.domain.time

import com.example.internet_freiheit.domain.model.EvaluationTime
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

interface ClockSource {
    /** Monotonic milliseconds since boot, not affected by changes of the system clock. */
    fun elapsedRealtime(): Long

    /** Wall-clock time, only for display and calendar-based schedules. */
    fun currentTimeMillis(): Long

    /** Number of device boots, or -1 if unavailable. */
    fun bootCount(): Int
}

fun ClockSource.today(): LocalDate =
    LocalDateTime.ofInstant(Instant.ofEpochMilli(currentTimeMillis()), ZoneId.systemDefault()).toLocalDate()

fun ClockSource.evaluationTime(): EvaluationTime = EvaluationTime(
    elapsedRealtime = elapsedRealtime(),
    bootCount = bootCount(),
    dateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(currentTimeMillis()), ZoneId.systemDefault()),
)
