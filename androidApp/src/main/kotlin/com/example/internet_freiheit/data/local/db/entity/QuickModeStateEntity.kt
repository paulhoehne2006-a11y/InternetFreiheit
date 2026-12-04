package com.example.internet_freiheit.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.internet_freiheit.domain.model.QuickMode

@Entity(tableName = "quick_mode_states")
data class QuickModeStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "mode")
    val mode: QuickMode,
    @ColumnInfo(name = "is_active")
    val isActive: Boolean,
    @ColumnInfo(name = "timer_duration_ms")
    val timerDurationMillis: Long?,
    @ColumnInfo(name = "timer_consumed_ms")
    val timerConsumedMillis: Long?,
    @ColumnInfo(name = "timer_anchor_elapsed_ms")
    val timerAnchorElapsedRealtime: Long?,
    @ColumnInfo(name = "timer_anchor_boot_count")
    val timerAnchorBootCount: Int?,
    @ColumnInfo(name = "schedule_start_minute")
    val scheduleStartMinute: Int?,
    @ColumnInfo(name = "schedule_end_minute")
    val scheduleEndMinute: Int?,
    @ColumnInfo(name = "schedule_enabled")
    val isScheduleEnabled: Boolean,
    @ColumnInfo(name = "updated_at")
    val updatedAtMillis: Long,
    @ColumnInfo(name = "schedule_skipped_epoch_day")
    val scheduleSkippedEpochDay: Long? = null,
)
