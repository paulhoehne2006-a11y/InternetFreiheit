package com.example.internet_freiheit.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/** The child reported [taskId] as done on [epochDay]; waits for a parent's confirmation. */
@Entity(
    tableName = "task_done_requests",
    primaryKeys = ["task_id", "epoch_day"],
    foreignKeys = [
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["task_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("epoch_day")],
)
data class TaskDoneRequestEntity(
    @ColumnInfo(name = "task_id")
    val taskId: Long,
    @ColumnInfo(name = "epoch_day")
    val epochDay: Long,
    @ColumnInfo(name = "requested_at")
    val requestedAtMillis: Long,
)
