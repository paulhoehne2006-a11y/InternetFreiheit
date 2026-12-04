package com.example.internet_freiheit.ui

import com.example.internet_freiheit.ui.components.isNewErrorEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a wrong PIN shakes the dots and vibrates. */
class ErrorEventTest {

    @Test
    fun anErrorAlreadyHandledBeforeARotationIsNotRepeated() {
        assertFalse(isNewErrorEvent(lastHandled = 3, current = 3))
    }

    @Test
    fun eachNewWrongPinGivesFeedback() {
        assertTrue(isNewErrorEvent(lastHandled = 3, current = 4))
    }

    @Test
    fun aFreshControllerCountingFromZeroAgainStillGivesFeedback() {
        // After the app process was restored, the saved id (3) is higher than the new counter.
        assertFalse(isNewErrorEvent(lastHandled = 3, current = 0))
        assertTrue(isNewErrorEvent(lastHandled = 0, current = 1))
        assertTrue(isNewErrorEvent(lastHandled = 3, current = 1))
    }
}
