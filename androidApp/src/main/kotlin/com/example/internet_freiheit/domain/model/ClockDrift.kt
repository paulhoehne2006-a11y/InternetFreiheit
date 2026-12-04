package com.example.internet_freiheit.domain.model

import kotlin.math.abs

/**
 * Detects a system clock set by hand, also when it is moved in several small steps: the offset
 * between wall clock and elapsedRealtime is compared with a reference taken while the clock was
 * trusted, not just with the previous check.
 */
object ClockDriftPolicy {
    /** Accumulated shift that counts as setting the clock by hand. Natural drift takes months for this. */
    const val LOCK_THRESHOLD_MILLIS = 5 * 60_000L

    /** Offset (wall clock − elapsedRealtime) of a trusted moment in the current boot. */
    data class Reference(val offsetMillis: Long, val bootCount: Int, val elapsedRealtime: Long)

    data class Result(val reference: Reference, val manualChange: Boolean)

    /**
     * @param trusted the clock is synchronized automatically or a parent is present (who may set it).
     */
    fun check(reference: Reference?, wallMillis: Long, elapsedRealtime: Long, bootCount: Int, trusted: Boolean): Result {
        val current = Reference(wallMillis - elapsedRealtime, bootCount, elapsedRealtime)
        val sameBoot = reference != null &&
            bootCount >= 0 &&
            reference.bootCount >= 0 &&
            reference.bootCount == bootCount &&
            elapsedRealtime >= reference.elapsedRealtime
        if (!sameBoot || trusted) return Result(current, manualChange = false)
        val drift = current.offsetMillis - reference.offsetMillis
        // After a detection the new time becomes the reference: the lock itself now guards it.
        return if (abs(drift) > LOCK_THRESHOLD_MILLIS) Result(current, manualChange = true) else Result(reference, manualChange = false)
    }

    /** True if [wallOffsetMillis] is in the same valid boot and close enough to [reference] to trust recovery. */
    fun isWithinThreshold(reference: Reference?, wallOffsetMillis: Long, bootCount: Int): Boolean {
        if (reference == null || bootCount < 0 || reference.bootCount < 0 || reference.bootCount != bootCount) {
            return false
        }
        return abs(wallOffsetMillis - reference.offsetMillis) <= LOCK_THRESHOLD_MILLIS
    }
}
