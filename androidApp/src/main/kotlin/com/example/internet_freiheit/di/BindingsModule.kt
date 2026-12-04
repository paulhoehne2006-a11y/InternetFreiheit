package com.example.internet_freiheit.di

import com.example.internet_freiheit.data.apps.InstalledAppRepositoryImpl
import com.example.internet_freiheit.data.repository.AppRuleRepositoryImpl
import com.example.internet_freiheit.data.repository.ParentAuthRepositoryImpl
import com.example.internet_freiheit.data.repository.QuickModeRepositoryImpl
import com.example.internet_freiheit.data.repository.TamperLogRepositoryImpl
import com.example.internet_freiheit.data.repository.RemoteControlRepositoryImpl
import com.example.internet_freiheit.data.repository.RewardRepositoryImpl
import com.example.internet_freiheit.data.repository.TaskRepositoryImpl
import com.example.internet_freiheit.data.session.ParentSessionRepositoryImpl
import com.example.internet_freiheit.data.settings.ProtectionSettingsRepositoryImpl
import com.example.internet_freiheit.data.local.db.RoomTransactionRunner
import com.example.internet_freiheit.data.system.AndroidClockSource
import com.example.internet_freiheit.data.system.ClockIntegrityRepositoryImpl
import com.example.internet_freiheit.data.system.ProtectionStatusRepositoryImpl
import com.example.internet_freiheit.data.usage.UsageRepositoryImpl
import com.example.internet_freiheit.domain.repository.AppRuleRepository
import com.example.internet_freiheit.domain.repository.ClockIntegrityRepository
import com.example.internet_freiheit.domain.repository.EnforcementController
import com.example.internet_freiheit.domain.repository.InstalledAppRepository
import com.example.internet_freiheit.domain.repository.ParentAuthRepository
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.domain.repository.ProtectionSettingsRepository
import com.example.internet_freiheit.domain.repository.ProtectionStatusRepository
import com.example.internet_freiheit.domain.repository.QuickModeRepository
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.domain.repository.BreakRepository
import com.example.internet_freiheit.domain.repository.RemoteControlLink
import com.example.internet_freiheit.domain.repository.RemoteControlRepository
import com.example.internet_freiheit.service.RemoteControlClient
import com.example.internet_freiheit.domain.repository.RewardRepository
import com.example.internet_freiheit.domain.repository.TaskRepository
import com.example.internet_freiheit.domain.repository.TransactionRunner
import com.example.internet_freiheit.domain.repository.UsageRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.service.BreakTracker
import com.example.internet_freiheit.service.AndroidEnforcementController
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {
    @Binds
    abstract fun bindClockSource(impl: AndroidClockSource): ClockSource

    @Binds
    abstract fun bindParentAuthRepository(impl: ParentAuthRepositoryImpl): ParentAuthRepository

    @Binds
    abstract fun bindParentSessionRepository(impl: ParentSessionRepositoryImpl): ParentSessionRepository

    @Binds
    abstract fun bindAppRuleRepository(impl: AppRuleRepositoryImpl): AppRuleRepository

    @Binds
    abstract fun bindQuickModeRepository(impl: QuickModeRepositoryImpl): QuickModeRepository

    @Binds
    abstract fun bindTamperLogRepository(impl: TamperLogRepositoryImpl): TamperLogRepository

    @Binds
    abstract fun bindInstalledAppRepository(impl: InstalledAppRepositoryImpl): InstalledAppRepository

    @Binds
    abstract fun bindUsageRepository(impl: UsageRepositoryImpl): UsageRepository

    @Binds
    abstract fun bindProtectionSettingsRepository(impl: ProtectionSettingsRepositoryImpl): ProtectionSettingsRepository

    @Binds
    abstract fun bindProtectionStatusRepository(impl: ProtectionStatusRepositoryImpl): ProtectionStatusRepository

    @Binds
    abstract fun bindEnforcementController(impl: AndroidEnforcementController): EnforcementController

    @Binds
    abstract fun bindTaskRepository(impl: TaskRepositoryImpl): TaskRepository

    @Binds
    abstract fun bindRewardRepository(impl: RewardRepositoryImpl): RewardRepository

    @Binds
    abstract fun bindBreakRepository(impl: BreakTracker): BreakRepository

    @Binds
    abstract fun bindRemoteControlRepository(impl: RemoteControlRepositoryImpl): RemoteControlRepository

    @Binds
    abstract fun bindRemoteControlLink(impl: RemoteControlClient): RemoteControlLink

    @Binds
    abstract fun bindTransactionRunner(impl: RoomTransactionRunner): TransactionRunner

    @Binds
    abstract fun bindClockIntegrityRepository(impl: ClockIntegrityRepositoryImpl): ClockIntegrityRepository
}
