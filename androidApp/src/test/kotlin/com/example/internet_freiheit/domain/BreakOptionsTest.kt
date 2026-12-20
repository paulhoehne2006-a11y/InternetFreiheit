package com.example.internet_freiheit.domain

import com.example.internet_freiheit.domain.model.ProtectionSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The choices offered to parents cover the whole range the README and the domain promise. */
class BreakOptionsTest {

    @Test
    fun useOptionsSpanTheWholeAllowedRangeInOrder() {
        val options = ProtectionSettings.BREAK_USE_OPTIONS_MINUTES

        assertEquals(ProtectionSettings.MIN_BREAK_USE_MINUTES, options.first())
        assertEquals(ProtectionSettings.MAX_BREAK_USE_MINUTES, options.last())
        assertTrue(ProtectionSettings.DEFAULT_BREAK_USE_MINUTES in options)
        assertEquals(options.sorted().distinct(), options)
    }

    @Test
    fun breakOptionsSpanTheWholeAllowedRangeInOrder() {
        val options = ProtectionSettings.BREAK_DURATION_OPTIONS_MINUTES

        assertEquals(ProtectionSettings.MIN_BREAK_DURATION_MINUTES, options.first())
        assertEquals(ProtectionSettings.MAX_BREAK_DURATION_MINUTES, options.last())
        assertTrue(ProtectionSettings.DEFAULT_BREAK_DURATION_MINUTES in options)
        assertEquals(options.sorted().distinct(), options)
    }
}
