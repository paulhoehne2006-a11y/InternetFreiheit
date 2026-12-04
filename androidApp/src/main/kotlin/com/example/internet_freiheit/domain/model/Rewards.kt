package com.example.internet_freiheit.domain.model

/** Rules of the reward account and the task streak. */
object RewardPolicy {
    /** Earned minutes beyond this balance are dropped. */
    const val MAX_BALANCE_MINUTES = 300

    /** Amounts the child can redeem at once. */
    val REDEEM_OPTIONS_MINUTES: List<Int> = listOf(15, 30)

    /** Days in a row with all required tasks confirmed that unlock the streak bonus. */
    const val STREAK_DAYS_FOR_BONUS = 7

    /** Extra minutes on every daily limit while the streak bonus is unlocked. */
    const val STREAK_BONUS_MINUTES = 15

    /**
     * Days of task history kept for the streak and the weekly report. The streak looks back at most
     * this many days (`today - HISTORY_DAYS` .. yesterday); older confirmations are deleted.
     */
    const val HISTORY_DAYS = 90L

    /**
     * Minutes to book when a task worth [taskMinutes] is confirmed, given what this task already
     * holds on the account for the day ([heldByTask]). Confirming twice never pays twice, and the
     * balance never exceeds [MAX_BALANCE_MINUTES].
     */
    fun earnBooking(taskMinutes: Int, heldByTask: Int, balance: Int): Int {
        val missing = (taskMinutes - heldByTask).coerceAtLeast(0)
        val room = (MAX_BALANCE_MINUTES - balance).coerceAtLeast(0)
        return minOf(missing, room)
    }

    /**
     * Minutes to take back (as a positive number) when a confirmation is undone. Only what is still
     * on the account can be taken back, so the balance never turns negative; minutes the child
     * already redeemed stay redeemed and are not paid out again on a new confirmation.
     */
    fun revokeBooking(heldByTask: Int, balance: Int): Int = minOf(heldByTask, balance).coerceAtLeast(0)
}

/** Today's view of the task streak. */
data class TaskStreak(
    /** Successful days in a row, including today once all of today's required tasks are confirmed. */
    val days: Int,
    /** Streak bonus minutes granted today, decided by the days up to yesterday. */
    val bonusMinutesToday: Int,
)
