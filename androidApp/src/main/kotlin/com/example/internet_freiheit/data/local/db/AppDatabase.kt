package com.example.internet_freiheit.data.local.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import com.example.internet_freiheit.data.local.db.dao.AppRuleDao
import com.example.internet_freiheit.data.local.db.dao.QuickModeStateDao
import com.example.internet_freiheit.data.local.db.dao.RewardDao
import com.example.internet_freiheit.data.local.db.dao.TamperLogDao
import com.example.internet_freiheit.data.local.db.dao.TaskDao
import com.example.internet_freiheit.data.local.db.entity.AppRuleEntity
import com.example.internet_freiheit.data.local.db.entity.QuickModeStateEntity
import com.example.internet_freiheit.data.local.db.entity.RewardEntryEntity
import com.example.internet_freiheit.data.local.db.entity.TamperLogEntryEntity
import com.example.internet_freiheit.data.local.db.entity.TaskCompletionEntity
import com.example.internet_freiheit.data.local.db.entity.TaskDoneRequestEntity
import com.example.internet_freiheit.data.local.db.entity.TaskEntity

@Database(
    entities = [
        AppRuleEntity::class,
        QuickModeStateEntity::class,
        TamperLogEntryEntity::class,
        TaskEntity::class,
        TaskCompletionEntity::class,
        TaskDoneRequestEntity::class,
        RewardEntryEntity::class,
    ],
    version = 5,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
    ],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun appRuleDao(): AppRuleDao

    abstract fun quickModeStateDao(): QuickModeStateDao

    abstract fun tamperLogDao(): TamperLogDao

    abstract fun taskDao(): TaskDao

    abstract fun rewardDao(): RewardDao

    companion object {
        const val NAME = "internet_freiheit.db"
    }
}
