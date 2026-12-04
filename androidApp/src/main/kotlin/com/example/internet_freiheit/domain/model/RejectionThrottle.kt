package com.example.internet_freiheit.domain.model

data class RejectionThrottleSnapshot(
    val windowStartElapsed: Long?,
    val windowBootCount: Int,
    val suppressed: Int,
)

/**
 * Limits log entries for rejected remote messages: anyone who knows the public topic could send
 * garbage, which must not flood the tamper log and push real entries out. The first rejection of a
 * window is logged, later ones are only counted and reported with the next logged one.
 */
class RejectionThrottle(
    private val windowMillis: Long,
    initialWindowStart: Long? = null,
    initialBootCount: Int = UNKNOWN_BOOT_COUNT,
    initialSuppressed: Int = 0,
    private val onPersist: ((RejectionThrottleSnapshot) -> Unit)? = null,
) {
    private var windowStart: Long? = initialWindowStart
    private var windowBootCount: Int = initialBootCount
    private var suppressed: Int = initialSuppressed.coerceAtLeast(0)

    /**
     * Returns null if this rejection is not logged, otherwise the number of earlier rejections that
     * were not logged and should be mentioned with it.
     */
    @Synchronized
    fun onRejected(nowElapsed: Long): Int? =
        onRejectedInternal(nowElapsed, checkBoot = false, bootCount = UNKNOWN_BOOT_COUNT)

    /**
     * Same as [onRejected], additionally resetting the window if the device rebooted between calls.
     */
    @Synchronized
    fun onRejected(nowElapsed: Long, bootCount: Int): Int? =
        onRejectedInternal(nowElapsed, checkBoot = true, bootCount = bootCount)

    private fun onRejectedInternal(nowElapsed: Long, checkBoot: Boolean, bootCount: Int): Int? {
        val start = windowStart
        val differentBoot = checkBoot && bootCount >= 0 && windowBootCount >= 0 && bootCount != windowBootCount
        if (start == null || differentBoot || nowElapsed < start || nowElapsed - start >= windowMillis) {
            val earlier = suppressed
            suppressed = 0
            windowStart = nowElapsed
            windowBootCount = bootCount
            onPersist?.invoke(RejectionThrottleSnapshot(windowStart, windowBootCount, suppressed))
            return earlier
        }
        suppressed++
        onPersist?.invoke(RejectionThrottleSnapshot(windowStart, windowBootCount, suppressed))
        return null
    }

    companion object {
        const val UNKNOWN_BOOT_COUNT = -1
    }
}
