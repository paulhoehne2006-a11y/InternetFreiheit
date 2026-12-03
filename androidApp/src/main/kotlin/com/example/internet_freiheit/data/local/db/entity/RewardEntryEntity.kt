package com.example.internet_freiheit.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One booking on the reward account: positive minutes are earned (e.g. a confirmed bonus task),
 * negative minutes were redeemed by the child.
 */
@Entity(tableName = "reward_entries", indices = [Index("epoch_day"), Index("task_id")])
data class RewardEntryEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "epoch_day")
    val epochDay: Long,
    @ColumnInfo(name = "minutes")
    val minutes: Int,
    /** Task that earned the minutes; null for redemptions. */
    @ColumnInfo(name = "task_id")
    val taskId: Long?,
    @ColumnInfo(name = "created_at")
    val createdAtMillis: Long,
)
