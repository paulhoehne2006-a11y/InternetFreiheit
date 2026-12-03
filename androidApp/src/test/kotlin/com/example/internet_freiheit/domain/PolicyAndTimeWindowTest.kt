package com.example.internet_freiheit.domain

import com.example.internet_freiheit.domain.model.RecoveryCode
import com.example.internet_freiheit.domain.model.TimeWindow
import com.example.internet_freiheit.domain.security.LockoutPolicy
import com.example.internet_freiheit.domain.security.PinPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PolicyAndTimeWindowTest {

    @Test
    fun lockoutDurationsEscalate() {
        assertEquals(30_000L, LockoutPolicy.durationForLevel(1))
        assertEquals(120_000L, LockoutPolicy.durationForLevel(2))
        assertEquals(600_000L, LockoutPolicy.durationForLevel(3))
        assertEquals(1_800_000L, LockoutPolicy.durationForLevel(4))
        assertEquals(1_800_000L, LockoutPolicy.durationForLevel(12))
    }

    @Test
    fun pinValidation() {
        assertTrue(PinPolicy.isValidPin("0429"))
        assertFalse(PinPolicy.isValidPin("123"))
        assertFalse(PinPolicy.isValidPin("12a4"))
        assertFalse(PinPolicy.isValidPin("12345"))
    }

    @Test
    fun recoveryCodeIsGrouped() {
        assertEquals("1234 5678", RecoveryCode("12345678").formatted)
    }

    @Test
    fun timeWindowSameDay() {
        val window = TimeWindow.of(14, 0, 17, 30)
        assertFalse(window.contains(13 * 60 + 59))
        assertTrue(window.contains(14 * 60))
        assertTrue(window.contains(17 * 60 + 29))
        assertFalse(window.contains(17 * 60 + 30))
    }

    @Test
    fun timeWindowCrossingMidnight() {
        val bedtime = TimeWindow.of(20, 30, 7, 0)
        assertTrue(bedtime.crossesMidnight)
        assertTrue(bedtime.contains(23 * 60))
        assertTrue(bedtime.contains(0))
        assertTrue(bedtime.contains(6 * 60 + 59))
        assertFalse(bedtime.contains(7 * 60))
        assertFalse(bedtime.contains(12 * 60))
    }
}
