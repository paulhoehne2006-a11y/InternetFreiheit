package com.example.internet_freiheit.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.internet_freiheit.domain.model.TamperEventType

@Entity(
    tableName = "tamper_log",
    indices = [Index(value = ["wall_clock_ms"])],
)
data class TamperLogEntryEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "event_type")
    val type: TamperEventType,
    @ColumnInfo(name = "wall_clock_ms")
    val wallClockMillis: Long,
    @ColumnInfo(name = "elapsed_realtime_ms")
    val elapsedRealtimeMillis: Long,
    @ColumnInfo(name = "boot_count")
    val bootCount: Int,
    @ColumnInfo(name = "details")
    val details: String?,
)
