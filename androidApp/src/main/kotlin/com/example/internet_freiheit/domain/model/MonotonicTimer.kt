package com.example.internet_freiheit.domain.model

/**
 * Countdown based on `SystemClock.elapsedRealtime()`, immune to wall-clock manipulation.
 *
 * elapsedRealtime restarts at 0 after a reboot. Time already consumed is therefore folded into
 * [consumedMillis] by [checkpoint]; after a reboot the time since the last checkpoint is not
 * counted, so a reboot can only extend a lock, never shorten it.
 */
data class MonotonicTimer(
    val durationMillis: Long,
    val consumedMillis: Long,
    val anchorElapsedRealtime: Long,
    val anchorBootCount: Int,
) {
    init {
        require(durationMillis >= 0) { "durationMillis must be >= 0" }
        require(consumedMillis >= 0) { "consumedMillis must be >= 0" }
    }

    fun isSameBoot(nowElapsedRealtime: Long, bootCount: Int): Boolean =
        bootCount >= 0 && anchorBootCount >= 0 && bootCount == anchorBootCount && nowElapsedRealtime >= anchorElapsedRealtime

    fun remainingMillis(nowElapsedRealtime: Long, bootCount: Int): Long =
        (durationMillis - consumedMillis - sinceAnchor(nowElapsedRealtime, bootCount)).coerceAtLeast(0L)

    fun isExpired(nowElapsedRealtime: Long, bootCount: Int): Boolean =
        remainingMillis(nowElapsedRealtime, bootCount) == 0L

    /** Folds the time since the anchor into [consumedMillis] and moves the anchor to now. */
    fun checkpoint(nowElapsedRealtime: Long, bootCount: Int): MonotonicTimer = copy(
        consumedMillis = (consumedMillis + sinceAnchor(nowElapsedRealtime, bootCount)).coerceAtMost(durationMillis),
        anchorElapsedRealtime = nowElapsedRealtime,
        anchorBootCount = bootCount,
    )

    private fun sinceAnchor(nowElapsedRealtime: Long, bootCount: Int): Long =
        if (isSameBoot(nowElapsedRealtime, bootCount)) nowElapsedRealtime - anchorElapsedRealtime else 0L

    companion object {
        fun start(durationMillis: Long, nowElapsedRealtime: Long, bootCount: Int): MonotonicTimer =
            MonotonicTimer(
                durationMillis = durationMillis,
                consumedMillis = 0L,
                anchorElapsedRealtime = nowElapsedRealtime,
                anchorBootCount = bootCount,
            )
    }
}
