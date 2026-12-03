package com.example.internet_freiheit.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentBlockCacheTest {

    private val cache = RecentBlockCache(ttlMillis = 1_000L)

    @Test
    fun remembersBlockedAppWithinTtl() {
        cache.markBlocked("com.game", nowMillis = 10_000L)
        assertTrue(cache.wasRecentlyBlocked("com.game", nowMillis = 10_500L))
        assertTrue(cache.wasRecentlyBlocked("com.game", nowMillis = 11_000L))
        assertFalse(cache.wasRecentlyBlocked("com.other", nowMillis = 10_500L))
    }

    @Test
    fun forgetsAfterTtl() {
        cache.markBlocked("com.game", nowMillis = 10_000L)
        assertFalse(cache.wasRecentlyBlocked("com.game", nowMillis = 11_001L))
        // Expired entries are dropped, not revived.
        assertFalse(cache.wasRecentlyBlocked("com.game", nowMillis = 10_500L))
    }

    @Test
    fun clockFromAnotherBootIsNotTrusted() {
        cache.markBlocked("com.game", nowMillis = 50_000L)
        assertFalse(cache.wasRecentlyBlocked("com.game", nowMillis = 1_000L))
    }

    @Test
    fun removeAndClear() {
        cache.markBlocked("a", 0L)
        cache.markBlocked("b", 0L)
        cache.remove("a")
        assertFalse(cache.wasRecentlyBlocked("a", 1L))
        assertTrue(cache.wasRecentlyBlocked("b", 1L))
        cache.clear()
        assertFalse(cache.wasRecentlyBlocked("b", 1L))
    }
}
