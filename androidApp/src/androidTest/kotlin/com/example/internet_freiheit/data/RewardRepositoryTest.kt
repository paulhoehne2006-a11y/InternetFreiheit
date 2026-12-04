package com.example.internet_freiheit.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.internet_freiheit.data.local.db.AppDatabase
import com.example.internet_freiheit.data.local.db.RoomTransactionRunner
import com.example.internet_freiheit.data.repository.RewardRepositoryImpl
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** The reward account against a real (in-memory) database. */
@RunWith(AndroidJUnit4::class)
class RewardRepositoryTest {
    private val database = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext,
        AppDatabase::class.java,
    ).build()
    private val rewards = RewardRepositoryImpl(database.rewardDao(), RoomTransactionRunner(database))
    private val today = LocalDate.of(2026, 12, 4)

    @After
    fun close() = database.close()

    @Test
    fun confirmingTwiceDoesNotPayTwice() = runBlocking {
        rewards.earn(taskId = 1, date = today, minutes = 30, atMillis = 0)
        rewards.earn(taskId = 1, date = today, minutes = 30, atMillis = 1)
        assertEquals(30, rewards.balance())
    }

    @Test
    fun undoAfterRedeemingNeverGoesNegative() = runBlocking {
        rewards.earn(taskId = 1, date = today, minutes = 30, atMillis = 0)
        assertTrue(rewards.redeem(minutes = 30, date = today, atMillis = 1))
        rewards.revokeEarned(taskId = 1, date = today, atMillis = 2)
        assertEquals(0, rewards.balance())
        // The take-back is no redemption, so today's limits are not raised by it.
        assertEquals(30, rewards.redeemedOn(today))
        // Confirming again does not pay the already spent minutes a second time.
        rewards.earn(taskId = 1, date = today, minutes = 30, atMillis = 3)
        assertEquals(0, rewards.balance())
    }

    @Test
    fun redeemNeedsEnoughBalance() = runBlocking {
        rewards.earn(taskId = 1, date = today, minutes = 10, atMillis = 0)
        assertFalse(rewards.redeem(minutes = 15, date = today, atMillis = 1))
        assertEquals(10, rewards.balance())
    }

    @Test
    fun compactingKeepsBalanceAndFoldsOldEntries() = runBlocking {
        rewards.earn(taskId = 1, date = today.minusDays(5), minutes = 30, atMillis = 0)
        rewards.earn(taskId = 2, date = today.minusDays(4), minutes = 20, atMillis = 1)
        assertTrue(rewards.redeem(minutes = 15, date = today.minusDays(3), atMillis = 2))
        rewards.earn(taskId = 3, date = today, minutes = 10, atMillis = 3)
        rewards.compactBefore(today.minusDays(1).toEpochDay())
        assertEquals(45, rewards.balance())
        // Compacting twice changes nothing.
        rewards.compactBefore(today.minusDays(1).toEpochDay())
        assertEquals(45, rewards.balance())
    }
}
