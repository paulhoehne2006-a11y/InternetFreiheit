package com.example.internet_freiheit.domain.model

/**
 * Limits log entries for rejected remote messages: anyone who knows the public topic could send
 * garbage, which must not flood the tamper log and push real entries out. The first rejection of a
 * window is logged, later ones are only counted and reported with the next logged one.
 */
class RejectionThrottle(private val windowMillis: Long) {
    private var windowStart: Long? = null
    private var suppressed = 0

    /**
     * Returns null if this rejection is not logged, otherwise the number of earlier rejections that
     * were not logged and should be mentioned with it.
     */
    @Synchronized
    fun onRejected(nowElapsed: Long): Int? {
        val start = windowStart
        if (start == null || nowElapsed < start || nowElapsed - start >= windowMillis) {
            val earlier = suppressed
            suppressed = 0
            windowStart = nowElapsed
            return earlier
        }
        suppressed++
        return null
    }
}
