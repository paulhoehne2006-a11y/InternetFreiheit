package com.example.internet_freiheit.data

import com.example.internet_freiheit.ui.common.UiMessageQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UiMessageQueueTest {
    @Test
    fun newerMessageReplacesOlderAndShownClearsOnlyItsOwn() {
        val queue = UiMessageQueue()
        queue.show(1)
        val first = queue.current.value!!
        queue.show(2, 15)
        val second = queue.current.value!!
        assertEquals(2, second.textRes)
        assertEquals(listOf<Any>(15), second.args)

        queue.shown(first.id)
        assertEquals(second, queue.current.value)
        queue.shown(second.id)
        assertNull(queue.current.value)
    }
}
