package com.example.internet_freiheit.service

/**
 * Remembers apps that were blocked recently so the lock overlay can cover them immediately on the
 * next launch attempt, before the (asynchronous) rule evaluation has finished. The evaluation
 * still runs afterwards and removes the overlay if the app is allowed by now.
 */
class RecentBlockCache(private val ttlMillis: Long) {
    private val blockedAt = HashMap<String, Long>()

    fun markBlocked(packageName: String, nowMillis: Long) {
        blockedAt[packageName] = nowMillis
    }

    fun remove(packageName: String) {
        blockedAt.remove(packageName)
    }

    fun clear() {
        blockedAt.clear()
    }

    fun wasRecentlyBlocked(packageName: String, nowMillis: Long): Boolean {
        val at = blockedAt[packageName] ?: return false
        if (nowMillis - at in 0..ttlMillis) return true
        blockedAt.remove(packageName)
        return false
    }
}
