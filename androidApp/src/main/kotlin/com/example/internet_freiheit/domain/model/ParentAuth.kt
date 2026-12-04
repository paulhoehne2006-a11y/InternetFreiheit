package com.example.internet_freiheit.domain.model

sealed interface PinVerificationResult {
    data object Success : PinVerificationResult

    /** Wrong secret; [attemptsBeforeLockout] further failures are allowed before a lockout starts. */
    data class Invalid(val attemptsBeforeLockout: Int) : PinVerificationResult

    data class LockedOut(val remainingMillis: Long) : PinVerificationResult

    /**
     * Too many wrong attempts in a row: the PIN is not accepted any more. The parent PIN opens again
     * with the recovery code, the release PIN after the parents logged in.
     */
    data object Disabled : PinVerificationResult
}

/** How the child redeems a special allowance. */
enum class ReleaseMethod {
    NONE,

    /** Fixed 4-digit release PIN the parents pass on. */
    PIN,

    /** Changing 6-digit code from the parents' authenticator app; each code works once. */
    AUTHENTICATOR,
}

/** Data for adding the release authenticator to an authenticator app. */
data class AuthenticatorSetup(
    /** Base32 key for manual entry. */
    val key: String,
    /** otpauth:// link shown as QR code. */
    val uri: String,
) {
    /** Grouped for readability, e.g. "ABCD EFGH …". */
    val formattedKey: String
        get() = key.chunked(4).joinToString(" ")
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
