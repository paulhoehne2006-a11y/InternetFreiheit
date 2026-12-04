package com.example.internet_freiheit.data.repository

import com.example.internet_freiheit.data.local.db.dao.RewardDao
import com.example.internet_freiheit.data.local.db.entity.RewardEntryEntity
import com.example.internet_freiheit.domain.model.RewardPolicy
import com.example.internet_freiheit.domain.repository.RewardRepository
import com.example.internet_freiheit.domain.repository.TransactionRunner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Every write is one database transaction, which also serializes the balance check with the
 * following booking. There is deliberately no additional in-process lock: a lock taken inside a
 * transaction and a transaction opened inside a lock would deadlock each other. Room transactions
 * are re-entrant, so callers that already run in a transaction simply join it.
 */
@Singleton
class RewardRepositoryImpl @Inject constructor(
    private val dao: RewardDao,
    private val transaction: TransactionRunner,
) : RewardRepository {

    override fun observeBalance(): Flow<Int> = dao.observeBalance().distinctUntilChanged()

    override suspend fun balance(): Int = dao.balance()

    override suspend fun earn(taskId: Long, date: LocalDate, minutes: Int, atMillis: Long) = transaction.run {
        val day = date.toEpochDay()
        val booked = RewardPolicy.earnBooking(minutes, dao.heldByTask(taskId, day), dao.balance())
        if (booked > 0) dao.insert(RewardEntryEntity(epochDay = day, minutes = booked, taskId = taskId, createdAtMillis = atMillis))
    }

    override suspend fun revokeEarned(taskId: Long, date: LocalDate, atMillis: Long) = transaction.run {
        val day = date.toEpochDay()
        val taken = RewardPolicy.revokeBooking(dao.heldByTask(taskId, day), dao.balance())
        if (taken > 0) dao.insert(RewardEntryEntity(epochDay = day, minutes = -taken, taskId = taskId, createdAtMillis = atMillis))
    }

    override suspend fun redeem(minutes: Int, date: LocalDate, atMillis: Long): Boolean {
        require(minutes > 0) { "minutes must be positive" }
        return transaction.run {
            if (dao.balance() < minutes) {
                false
            } else {
                dao.insert(RewardEntryEntity(epochDay = date.toEpochDay(), minutes = -minutes, taskId = null, createdAtMillis = atMillis))
                true
            }
        }
    }

    override suspend fun redeemedOn(date: LocalDate): Int = dao.redeemedOn(date.toEpochDay())

    override fun observeRedeemedOn(date: LocalDate): Flow<Int> = dao.observeRedeemedOn(date.toEpochDay()).distinctUntilChanged()

    override suspend fun compactBefore(cutoffEpochDay: Long) = transaction.run { dao.compactBefore(cutoffEpochDay) }
}
