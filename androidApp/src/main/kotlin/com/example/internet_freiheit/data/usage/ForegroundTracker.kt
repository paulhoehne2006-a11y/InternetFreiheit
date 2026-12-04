package com.example.internet_freiheit.data.usage

/**
 * Follows activity resume/pause events across successive queries to know which app is in front,
 * no matter how long ago it was opened. Each query only reads the events since the previous one
 * (plus a small overlap); replaying overlapping events does not change the result.
 */
internal class ForegroundTracker {
    private var trackedUntil: Long? = null
    private var currentKey: String? = null

    var currentPackage: String? = null
        private set

    /** Start of the event range to read for a query ending at [now]; starts over after the clock went back. */
    fun windowStart(now: Long): Long {
        val last = trackedUntil
        if (last == null || now < last) {
            currentKey = null
            currentPackage = null
            return now - INITIAL_LOOKBACK_MILLIS
        }
        return last - OVERLAP_MILLIS
    }

    fun onResumed(packageName: String, className: String?) {
        currentKey = key(packageName, className)
        currentPackage = packageName
    }

    fun onPaused(packageName: String, className: String?) {
        if (key(packageName, className) != currentKey) return
        currentKey = null
        currentPackage = null
    }

    /** All events up to [now] were fed. */
    fun completed(now: Long) {
        trackedUntil = now
    }

    private fun key(packageName: String, className: String?) = "$packageName/$className"

    companion object {
        /** Range read on the first query, so an app opened long before the guard started is found. */
        const val INITIAL_LOOKBACK_MILLIS = 24 * 60 * 60_000L

        /**
         * Re-read events this far back: some devices (seen on Samsung) record them several seconds
         * late, and an event that arrives after the range moved past it would be lost for good.
         */
        const val OVERLAP_MILLIS = 2 * 60_000L
    }
}
