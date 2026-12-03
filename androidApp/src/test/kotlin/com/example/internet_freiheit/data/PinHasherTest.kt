package com.example.internet_freiheit.data

import com.example.internet_freiheit.data.security.PinHasher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinHasherTest {

    private val hasher = PinHasher()

    @Test
    fun verifiesCorrectPinOnly() = runBlocking {
        val salt = hasher.generateSalt()
        val hash = hasher.hash("4711", salt)
        assertTrue(hasher.verify("4711", salt, hash))
        assertFalse(hasher.verify("4712", salt, hash))
    }

    @Test
    fun saltChangesHash() = runBlocking {
        val first = hasher.hash("4711", hasher.generateSalt())
        val second = hasher.hash("4711", hasher.generateSalt())
        assertFalse(first.contentEquals(second))
    }

    @Test
    fun generatesDigitsOnly() {
        val code = hasher.generateDigits(8)
        assertEquals(8, code.length)
        assertTrue(code.all(Char::isDigit))
    }
}
