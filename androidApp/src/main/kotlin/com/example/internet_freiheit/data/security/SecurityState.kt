package com.example.internet_freiheit.data.security

import com.example.internet_freiheit.domain.model.ReleaseMethod
import com.example.internet_freiheit.domain.model.MonotonicTimer
import kotlinx.serialization.Serializable

/** Encrypted on-disk authentication state. Hashes and salts are Base64 encoded. */
@Serializable
data class SecurityState(
    val pinHash: String? = null,
    val pinSalt: String? = null,
    val recoveryHash: String? = null,
    val recoverySalt: String? = null,
    val failedAttempts: Int = 0,
    val lockoutLevel: Int = 0,
    val lockoutDurationMillis: Long = 0L,
    val lockoutConsumedMillis: Long = 0L,
    val lockoutAnchorElapsedRealtime: Long = 0L,
    val lockoutAnchorBootCount: Int = 0,
    /** Release PIN for a remote special allowance; null while none is set. */
    val releasePinHash: String? = null,
    val releasePinSalt: String? = null,
    /** Separate lockout, so guessing the release PIN never locks the parents out. */
    val releaseLockout: StoredLockout = StoredLockout(),
    /** Authenticator (TOTP) secret used instead of the release PIN; Base64, null while not set up. */
    val releaseTotpSecret: String? = null,
    /** Time step of the last accepted authenticator code, so each code works only once. */
    val releaseTotpLastCounter: Long = -1L,
    /** ntfy.sh topic for remote commands from the parent's phone; null while remote control is off. */
    val remoteTopic: String? = null,
    /** Signing secret shared with the parent's phone. */
    val remoteSecret: String? = null,
    /** Optional custom HTTPS ntfy server base URL; null uses the default server. */
    val remoteServerUrl: String? = null,
    /** Timestamp (epoch seconds) of the last accepted remote command, against replays. */
    val remoteLastTimestamp: Long = 0L,
    /** Last ntfy message id seen, to fetch missed messages after a reconnect. */
    val remoteLastMessageId: String? = null,
) {
    val isPinConfigured: Boolean
        get() = pinHash != null && pinSalt != null

    val isReleasePinConfigured: Boolean
        get() = releasePinHash != null && releasePinSalt != null

    val releaseMethod: ReleaseMethod
        get() = when {
            releaseTotpSecret != null -> ReleaseMethod.AUTHENTICATOR
            isReleasePinConfigured -> ReleaseMethod.PIN
            else -> ReleaseMethod.NONE
        }

    /** Lockout of the parent PIN and recovery code; stored flat for compatibility with existing data. */
    val parentLockout: StoredLockout
        get() = StoredLockout(
            failedAttempts = failedAttempts,
            level = lockoutLevel,
            durationMillis = lockoutDurationMillis,
            consumedMillis = lockoutConsumedMillis,
            anchorElapsedRealtime = lockoutAnchorElapsedRealtime,
            anchorBootCount = lockoutAnchorBootCount,
        )

    fun withParentLockout(lockout: StoredLockout): SecurityState = copy(
        failedAttempts = lockout.failedAttempts,
        lockoutLevel = lockout.level,
        lockoutDurationMillis = lockout.durationMillis,
        lockoutConsumedMillis = lockout.consumedMillis,
        lockoutAnchorElapsedRealtime = lockout.anchorElapsedRealtime,
        lockoutAnchorBootCount = lockout.anchorBootCount,
    )
}

/** Failed attempts and running lockout of one secret. */
@Serializable
data class StoredLockout(
    val failedAttempts: Int = 0,
    val level: Int = 0,
    val durationMillis: Long = 0L,
    val consumedMillis: Long = 0L,
    val anchorElapsedRealtime: Long = 0L,
    val anchorBootCount: Int = 0,
) {
    fun timer(): MonotonicTimer? =
        if (durationMillis > 0L) MonotonicTimer(durationMillis, consumedMillis, anchorElapsedRealtime, anchorBootCount) else null

    fun withTimer(timer: MonotonicTimer?): StoredLockout = copy(
        durationMillis = timer?.durationMillis ?: 0L,
        consumedMillis = timer?.consumedMillis ?: 0L,
        anchorElapsedRealtime = timer?.anchorElapsedRealtime ?: 0L,
        anchorBootCount = timer?.anchorBootCount ?: 0,
    )
}
