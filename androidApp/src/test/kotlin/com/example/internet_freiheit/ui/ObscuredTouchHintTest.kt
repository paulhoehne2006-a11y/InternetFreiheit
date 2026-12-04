package com.example.internet_freiheit.ui

import com.example.internet_freiheit.ui.common.ObscuredTouchHint
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ObscuredTouchHintTest {

    @Test
    fun theFirstDroppedTouchExplainsWhyNothingHappens() {
        val hint = ObscuredTouchHint(minIntervalMillis = 5_000L)

        assertTrue(hint.shouldShow(nowElapsed = 100_000L))
    }

    @Test
    fun furtherDroppedTouchesDoNotRepeatTheHintRightAway() {
        val hint = ObscuredTouchHint(minIntervalMillis = 5_000L)
        hint.shouldShow(nowElapsed = 100_000L)

        assertFalse(hint.shouldShow(nowElapsed = 101_000L))
        assertFalse(hint.shouldShow(nowElapsed = 104_999L))
        assertTrue(hint.shouldShow(nowElapsed = 105_000L))
    }
}
