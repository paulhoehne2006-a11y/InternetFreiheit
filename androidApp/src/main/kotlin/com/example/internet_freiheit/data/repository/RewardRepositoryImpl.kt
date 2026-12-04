package com.example.internet_freiheit.data.repository

import com.example.internet_freiheit.data.local.db.dao.RewardDao
import com.example.internet_freiheit.data.local.db.entity.RewardEntryEntity
import com.example.internet_freiheit.domain.model.RewardPolicy
import com.example.internet_freiheit.domain.repository.RewardRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RewardRepositoryImpl @Inject constructor(
    private val dao: RewardDao,
) : RewardRepository {

    /** Serializes balance checks with the following booking. */
    private val mutex = Mutex()

    override fun observeBalance(): Flow<Int> = dao.observeBalance()

    override suspend fun balance(): Int = dao.balance()

    override suspend fun earn(taskId: Long, date: LocalDate, minutes: Int, atMillis: Long) = mutex.withLock {
        val day = date.toEpochDay()
        val booked = RewardPolicy.earnBooking(minutes, dao.heldByTask(taskId, day), dao.balance())
        if (booked > 0) dao.insert(RewardEntryEntity(epochDay = day, minutes = booked, taskId = taskId, createdAtMillis = atMillis))
    }

    override suspend fun revokeEarned(taskId: Long, date: LocalDate, atMillis: Long) = mutex.withLock {
        val day = date.toEpochDay()
        val taken = RewardPolicy.revokeBooking(dao.heldByTask(taskId, day), dao.balance())
        if (taken > 0) dao.insert(RewardEntryEntity(epochDay = day, minutes = -taken, taskId = taskId, createdAtMillis = atMillis))
    }

    override suspend fun redeem(minutes: Int, date: LocalDate, atMillis: Long): Boolean = mutex.withLock {
        require(minutes > 0) { "minutes must be positive" }
        if (dao.balance() < minutes) return@withLock false
        dao.insert(RewardEntryEntity(epochDay = date.toEpochDay(), minutes = -minutes, taskId = null, createdAtMillis = atMillis))
        true
    }

    override suspend fun redeemedOn(date: LocalDate): Int = dao.redeemedOn(date.toEpochDay())

    override fun observeRedeemedOn(date: LocalDate): Flow<Int> = dao.observeRedeemedOn(date.toEpochDay())
}
