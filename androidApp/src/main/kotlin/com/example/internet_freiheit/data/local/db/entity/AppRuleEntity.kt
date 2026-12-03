package com.example.internet_freiheit.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.internet_freiheit.domain.model.AccessMode
import com.example.internet_freiheit.domain.model.AppCategory

@Entity(tableName = "app_rules")
data class AppRuleEntity(
    @PrimaryKey
    @ColumnInfo(name = "package_name")
    val packageName: String,
    @ColumnInfo(name = "category")
    val category: AppCategory,
    @ColumnInfo(name = "access_mode")
    val accessMode: AccessMode,
    @ColumnInfo(name = "weekday_start_minute")
    val weekdayStartMinute: Int?,
    @ColumnInfo(name = "weekday_end_minute")
    val weekdayEndMinute: Int?,
    @ColumnInfo(name = "weekend_start_minute")
    val weekendStartMinute: Int?,
    @ColumnInfo(name = "weekend_end_minute")
    val weekendEndMinute: Int?,
    @ColumnInfo(name = "daily_limit_minutes")
    val dailyLimitMinutes: Int?,
    @ColumnInfo(name = "always_allowed")
    val alwaysAllowed: Boolean,
    @ColumnInfo(name = "internet_blocked")
    val internetBlocked: Boolean,
    @ColumnInfo(name = "updated_at")
    val updatedAtMillis: Long,
    @ColumnInfo(name = "weekend_daily_limit_minutes")
    val weekendDailyLimitMinutes: Int? = null,
)
