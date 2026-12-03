package com.example.internet_freiheit.data

import com.example.internet_freiheit.data.security.Totp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TotpTest {
    /** RFC 6238 appendix B test key for SHA1. */
    private val secret = "12345678901234567890".toByteArray(Charsets.US_ASCII)

    @Test
    fun `matches RFC 6238 test vectors`() {
        assertEquals("94287082", Totp.code(secret, Totp.counterAt(59_000L), digits = 8))
        assertEquals("07081804", Totp.code(secret, Totp.counterAt(1_111_111_109_000L), digits = 8))
        assertEquals("14050471", Totp.code(secret, Totp.counterAt(1_111_111_111_000L), digits = 8))
        assertEquals("89005924", Totp.code(secret, Totp.counterAt(1_234_567_890_000L), digits = 8))
        assertEquals("69279037", Totp.code(secret, Totp.counterAt(2_000_000_000_000L), digits = 8))
        assertEquals("287082", Totp.code(secret, Totp.counterAt(59_000L)))
    }

    @Test
    fun `accepts current and neighbouring step`() {
        val now = 1_234_567_890_000L
        val counter = Totp.counterAt(now)
        assertEquals(counter, Totp.verify(secret, Totp.code(secret, counter), now, lastUsedCounter = -1))
        assertEquals(counter - 1, Totp.verify(secret, Totp.code(secret, counter - 1), now, lastUsedCounter = -1))
        assertEquals(counter + 1, Totp.verify(secret, Totp.code(secret, counter + 1), now, lastUsedCounter = -1))
    }

    @Test
    fun `rejects old, reused and malformed codes`() {
        val now = 1_234_567_890_000L
        val counter = Totp.counterAt(now)
        assertNull(Totp.verify(secret, Totp.code(secret, counter - 2), now, lastUsedCounter = -1))
        assertNull(Totp.verify(secret, Totp.code(secret, counter), now, lastUsedCounter = counter))
        assertNull(Totp.verify(secret, "12345", now, lastUsedCounter = -1))
        assertNull(Totp.verify(secret, "abcdef", now, lastUsedCounter = -1))
    }

    @Test
    fun `encodes base32 without padding`() {
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", Totp.base32(secret))
        assertEquals("MZXW6", Totp.base32("foo".toByteArray()))
        assertEquals("12345678901234567890", String(Totp.fromBase32("gezd gnbv gy3t qojq gezd gnbv gy3t qojq"), Charsets.US_ASCII))
    }
}
