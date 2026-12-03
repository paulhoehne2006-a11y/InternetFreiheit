package com.example.internet_freiheit.domain.security

object PinPolicy {
    const val PIN_LENGTH = 4

    /** Digits of an authenticator (TOTP) code, the default of all common authenticator apps. */
    const val AUTHENTICATOR_CODE_LENGTH = 6

    fun isValidPin(pin: String): Boolean = pin.length == PIN_LENGTH && pin.all(Char::isDigit)
}

/** Exponential lockout after repeated wrong PIN or recovery code attempts. */
object LockoutPolicy {
    const val ATTEMPTS_PER_LEVEL = 3

    private const val SECOND = 1_000L
    private const val MINUTE = 60 * SECOND

    /** Lockout duration for [level] (1-based): 30 s, 2 min, 10 min, then 30 min. */
    fun durationForLevel(level: Int): Long {
        require(level >= 1) { "level must be >= 1" }
        return when (level) {
            1 -> 30 * SECOND
            2 -> 2 * MINUTE
            3 -> 10 * MINUTE
            else -> 30 * MINUTE
        }
    }
}
