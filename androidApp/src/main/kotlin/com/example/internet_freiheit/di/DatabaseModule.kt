package com.example.internet_freiheit.di

import android.content.Context
import androidx.room.Room
import com.example.internet_freiheit.data.local.db.AppDatabase
import com.example.internet_freiheit.data.local.db.dao.AppRuleDao
import com.example.internet_freiheit.data.local.db.dao.QuickModeStateDao
import com.example.internet_freiheit.data.local.db.dao.TamperLogDao
import com.example.internet_freiheit.data.local.db.dao.RewardDao
import com.example.internet_freiheit.data.local.db.dao.TaskDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME).build()

    @Provides
    fun provideAppRuleDao(database: AppDatabase): AppRuleDao = database.appRuleDao()

    @Provides
    fun provideQuickModeStateDao(database: AppDatabase): QuickModeStateDao = database.quickModeStateDao()

    @Provides
    fun provideTamperLogDao(database: AppDatabase): TamperLogDao = database.tamperLogDao()

    @Provides
    fun provideTaskDao(database: AppDatabase): TaskDao = database.taskDao()

    @Provides
    fun provideRewardDao(database: AppDatabase): RewardDao = database.rewardDao()
}
