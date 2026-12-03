package com.example.internet_freiheit.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.internet_freiheit.domain.model.TaskKind

/**
 * A task. Exactly one of [onceEpochDay] (one-off) and a non-zero [weekdayMask] (weekly, bit 0 =
 * Monday … bit 6 = Sunday) is set.
 */
@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "kind")
    val kind: TaskKind,
    @ColumnInfo(name = "bonus_minutes")
    val bonusMinutes: Int,
    @ColumnInfo(name = "once_epoch_day")
    val onceEpochDay: Long?,
    @ColumnInfo(name = "weekday_mask")
    val weekdayMask: Int,
    @ColumnInfo(name = "created_at")
    val createdAtMillis: Long,
    /** Time of day window; both null = all day. */
    @ColumnInfo(name = "window_start_minute")
    val windowStartMinute: Int? = null,
    @ColumnInfo(name = "window_end_minute")
    val windowEndMinute: Int? = null,
)
