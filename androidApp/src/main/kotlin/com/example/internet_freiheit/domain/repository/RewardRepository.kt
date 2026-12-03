package com.example.internet_freiheit.domain.repository

import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/** Reward account: minutes earned with bonus tasks that the child redeems later. */
interface RewardRepository {
    fun observeBalance(): Flow<Int>

    suspend fun balance(): Int

    /** Books minutes earned by [taskId] on [date], capped so the balance stays within the maximum. */
    suspend fun earn(taskId: Long, date: LocalDate, minutes: Int, atMillis: Long)

    /** Takes back what [taskId] earned on [date], e.g. when a parent undoes the confirmation. */
    suspend fun revokeEarned(taskId: Long, date: LocalDate)

    /** Redeems [minutes] for [date]; false if the balance is too low. */
    suspend fun redeem(minutes: Int, date: LocalDate, atMillis: Long): Boolean

    suspend fun redeemedOn(date: LocalDate): Int

    fun observeRedeemedOn(date: LocalDate): Flow<Int>
}
