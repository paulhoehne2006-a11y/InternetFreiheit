package com.example.internet_freiheit.domain.security

object PinPolicy {
    const val PIN_LENGTH = 4

    /** Digits of an authenticator (TOTP) code, the default of all common authenticator apps. */
    const val AUTHENTICATOR_CODE_LENGTH = 6

    fun isValidPin(pin: String): Boolean = pin.length == PIN_LENGTH && pin.all(Char::isDigit)

    /** Easily guessed PINs (1111, 1234, 9876, …), refused when a new PIN is chosen. */
    fun isTrivialPin(pin: String): Boolean {
        if (pin.length < 2) return true
        val steps = pin.zipWithNext { a, b -> b - a }.toSet()
        return steps == setOf(0) || steps == setOf(1) || steps == setOf(-1)
    }

    /** A PIN that may be chosen as new parent or release PIN. */
    fun isAcceptableNewPin(pin: String): Boolean = isValidPin(pin) && !isTrivialPin(pin)
}

/**
 * Exponential lockout after repeated wrong PIN or recovery code attempts. After [DISABLE_LEVEL]
 * levels in a row (15 wrong attempts) a PIN is disabled for good: the parent PIN then only opens
 * with the 8-digit recovery code, the release PIN only after the parents logged in again.
 */
object LockoutPolicy {
    const val ATTEMPTS_PER_LEVEL = 3

    /** Lockout level at which a 4-digit PIN stops being accepted. */
    const val DISABLE_LEVEL = 5

    /** Wrong attempts in a row that disable a PIN. */
    const val ATTEMPTS_UNTIL_DISABLED = ATTEMPTS_PER_LEVEL * DISABLE_LEVEL

    fun isDisabled(level: Int): Boolean = level >= DISABLE_LEVEL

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
