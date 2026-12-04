package com.example.internet_freiheit.domain.repository

import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/** Reward account: minutes earned with bonus tasks that the child redeems later. */
interface RewardRepository {
    fun observeBalance(): Flow<Int>

    suspend fun balance(): Int

    /**
     * Books the minutes [taskId] earns on [date]; idempotent, capped so the balance stays within the
     * maximum. See [com.example.internet_freiheit.domain.model.RewardPolicy.earnBooking].
     */
    suspend fun earn(taskId: Long, date: LocalDate, minutes: Int, atMillis: Long)

    /**
     * Takes back what [taskId] earned on [date] when a parent undoes the confirmation, but never more
     * than the balance. See [com.example.internet_freiheit.domain.model.RewardPolicy.revokeBooking].
     */
    suspend fun revokeEarned(taskId: Long, date: LocalDate, atMillis: Long)

    /** Redeems [minutes] for [date]; false if the balance is too low. */
    suspend fun redeem(minutes: Int, date: LocalDate, atMillis: Long): Boolean

    suspend fun redeemedOn(date: LocalDate): Int

    fun observeRedeemedOn(date: LocalDate): Flow<Int>

    /**
     * Folds all entries of days before [cutoffEpochDay] (see [LocalDate.toEpochDay]) into a single
     * carry-over entry; the balance does not change.
     */
    suspend fun compactBefore(cutoffEpochDay: Long)
}
