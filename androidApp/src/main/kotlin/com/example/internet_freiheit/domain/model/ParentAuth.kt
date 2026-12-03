package com.example.internet_freiheit.domain.model

sealed interface PinVerificationResult {
    data object Success : PinVerificationResult

    /** Wrong secret; [attemptsBeforeLockout] further failures are allowed before a lockout starts. */
    data class Invalid(val attemptsBeforeLockout: Int) : PinVerificationResult

    data class LockedOut(val remainingMillis: Long) : PinVerificationResult
}

/** One-time emergency code shown to the parent exactly once. */
data class RecoveryCode(val digits: String) {
    init {
        require(digits.length == LENGTH && digits.all(Char::isDigit)) { "Recovery code must have $LENGTH digits" }
    }

    /** Grouped for readability, e.g. "1234 5678". */
    val formatted: String
        get() = digits.chunked(4).joinToString(" ")

    companion object {
        const val LENGTH = 8
    }
}
