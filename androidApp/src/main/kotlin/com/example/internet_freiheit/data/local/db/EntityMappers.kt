package com.example.internet_freiheit.data.local.db

import com.example.internet_freiheit.data.local.db.entity.AppRuleEntity
import com.example.internet_freiheit.data.local.db.entity.QuickModeStateEntity
import com.example.internet_freiheit.data.local.db.entity.TamperLogEntryEntity
import com.example.internet_freiheit.data.local.db.entity.TaskCompletionEntity
import com.example.internet_freiheit.data.local.db.entity.TaskDoneRequestEntity
import com.example.internet_freiheit.data.local.db.entity.TaskEntity
import com.example.internet_freiheit.domain.model.AppRule
import com.example.internet_freiheit.domain.model.ChoreTask
import com.example.internet_freiheit.domain.model.MonotonicTimer
import com.example.internet_freiheit.domain.model.QuickModeState
import com.example.internet_freiheit.domain.model.TamperLogEntry
import com.example.internet_freiheit.domain.model.TaskCompletion
import com.example.internet_freiheit.domain.model.TaskDoneRequest
import com.example.internet_freiheit.domain.model.TaskSchedule
import com.example.internet_freiheit.domain.model.TimeWindow
import java.time.DayOfWeek
import java.time.LocalDate

internal fun timeWindowOrNull(start: Int?, end: Int?): TimeWindow? {
    if (start == null || end == null) return null
    if (start !in 0 until TimeWindow.MINUTES_PER_DAY) return null
    if (end !in 0..TimeWindow.MINUTES_PER_DAY) return null
    if (start == end) return null
    return TimeWindow(start, end)
}

fun AppRuleEntity.toDomain(): AppRule = AppRule(
    packageName = packageName.ifBlank { "?" },
    category = category,
    accessMode = accessMode,
    weekdayWindow = timeWindowOrNull(weekdayStartMinute, weekdayEndMinute),
    weekendWindow = timeWindowOrNull(weekendStartMinute, weekendEndMinute),
    dailyLimitMinutes = dailyLimitMinutes?.coerceIn(0, TimeWindow.MINUTES_PER_DAY),
    alwaysAllowed = alwaysAllowed,
    internetBlocked = internetBlocked,
    updatedAtMillis = updatedAtMillis,
    weekendDailyLimitMinutes = weekendDailyLimitMinutes?.coerceIn(0, TimeWindow.MINUTES_PER_DAY),
)

fun AppRule.toEntity(): AppRuleEntity = AppRuleEntity(
    packageName = packageName,
    category = category,
    accessMode = accessMode,
    weekdayStartMinute = weekdayWindow?.startMinuteOfDay,
    weekdayEndMinute = weekdayWindow?.endMinuteOfDay,
    weekendStartMinute = weekendWindow?.startMinuteOfDay,
    weekendEndMinute = weekendWindow?.endMinuteOfDay,
    dailyLimitMinutes = dailyLimitMinutes,
    alwaysAllowed = alwaysAllowed,
    internetBlocked = internetBlocked,
    updatedAtMillis = updatedAtMillis,
    weekendDailyLimitMinutes = weekendDailyLimitMinutes,
)

fun QuickModeStateEntity.toDomain(): QuickModeState {
    val timer = if (
        timerDurationMillis != null &&
        timerConsumedMillis != null &&
        timerAnchorElapsedRealtime != null &&
        timerAnchorBootCount != null &&
        timerDurationMillis >= 0L &&
        timerConsumedMillis >= 0L &&
        timerAnchorElapsedRealtime >= 0L
    ) {
        MonotonicTimer(
            durationMillis = timerDurationMillis,
            consumedMillis = timerConsumedMillis.coerceAtMost(timerDurationMillis),
            anchorElapsedRealtime = timerAnchorElapsedRealtime,
            anchorBootCount = timerAnchorBootCount,
        )
    } else {
        null
    }
    return QuickModeState(
        mode = mode,
        isActive = isActive,
        timer = timer,
        schedule = timeWindowOrNull(scheduleStartMinute, scheduleEndMinute),
        isScheduleEnabled = isScheduleEnabled,
        updatedAtMillis = updatedAtMillis,
        scheduleSkippedEpochDay = scheduleSkippedEpochDay,
    )
}

fun QuickModeState.toEntity(): QuickModeStateEntity = QuickModeStateEntity(
    mode = mode,
    isActive = isActive,
    timerDurationMillis = timer?.durationMillis,
    timerConsumedMillis = timer?.consumedMillis,
    timerAnchorElapsedRealtime = timer?.anchorElapsedRealtime,
    timerAnchorBootCount = timer?.anchorBootCount,
    scheduleStartMinute = schedule?.startMinuteOfDay,
    scheduleEndMinute = schedule?.endMinuteOfDay,
    isScheduleEnabled = isScheduleEnabled,
    updatedAtMillis = updatedAtMillis,
    scheduleSkippedEpochDay = scheduleSkippedEpochDay,
)

fun TamperLogEntryEntity.toDomain(): TamperLogEntry = TamperLogEntry(
    id = id,
    type = type,
    wallClockMillis = wallClockMillis,
    elapsedRealtimeMillis = elapsedRealtimeMillis,
    bootCount = bootCount,
    details = details,
)

fun TaskEntity.toDomain(): ChoreTask {
    val schedule = onceEpochDay?.let { epochDay ->
        runCatching { TaskSchedule.Once(LocalDate.ofEpochDay(epochDay)) }.getOrNull()
    } ?: run {
        val days = DayOfWeek.entries.filterTo(HashSet()) { weekdayMask and (1 shl it.ordinal) != 0 }
        if (days.isNotEmpty()) {
            TaskSchedule.Weekly(days)
        } else {
            // Defensive fallback for corrupt rows where neither onceEpochDay nor weekdayMask is set.
            TaskSchedule.Once(LocalDate.ofEpochDay(0L))
        }
    }
    return ChoreTask(
        id = id,
        title = title.ifBlank { "?" },
        kind = kind,
        bonusMinutes = bonusMinutes.coerceIn(0, ChoreTask.MAX_BONUS_MINUTES),
        schedule = schedule,
        createdAtMillis = createdAtMillis,
        window = timeWindowOrNull(windowStartMinute, windowEndMinute)?.takeUnless { it.crossesMidnight },
    )
}

fun ChoreTask.toEntity(): TaskEntity = TaskEntity(
    id = id,
    title = title,
    kind = kind,
    bonusMinutes = bonusMinutes,
    onceEpochDay = (schedule as? TaskSchedule.Once)?.date?.toEpochDay(),
    weekdayMask = (schedule as? TaskSchedule.Weekly)?.days?.fold(0) { mask, day -> mask or (1 shl day.ordinal) } ?: 0,
    createdAtMillis = createdAtMillis,
    windowStartMinute = window?.startMinuteOfDay,
    windowEndMinute = window?.endMinuteOfDay,
)

fun TaskCompletionEntity.toDomain(): TaskCompletion = TaskCompletion(
    taskId = taskId,
    date = LocalDate.ofEpochDay(epochDay),
    confirmedAtMillis = confirmedAtMillis,
)

fun TaskCompletion.toEntity(): TaskCompletionEntity = TaskCompletionEntity(
    taskId = taskId,
    epochDay = date.toEpochDay(),
    confirmedAtMillis = confirmedAtMillis,
)

fun TaskDoneRequestEntity.toDomain(): TaskDoneRequest = TaskDoneRequest(
    taskId = taskId,
    date = LocalDate.ofEpochDay(epochDay),
    requestedAtMillis = requestedAtMillis,
)

fun TaskDoneRequest.toEntity(): TaskDoneRequestEntity = TaskDoneRequestEntity(
    taskId = taskId,
    epochDay = date.toEpochDay(),
    requestedAtMillis = requestedAtMillis,
)
