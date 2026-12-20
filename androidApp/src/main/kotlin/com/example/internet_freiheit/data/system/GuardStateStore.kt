package com.example.internet_freiheit.data.system

import android.content.Context
import android.util.Log
import com.example.internet_freiheit.data.security.KeystoreCipher
import com.example.internet_freiheit.data.security.KeystoreStateSigner
import com.example.internet_freiheit.data.security.SignedStateStore
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_ACCESSIBILITY_ENABLED
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_ADMIN_DISABLE_REQ_PENDING
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_BOOT_COUNT
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_BREAK_BOOT_COUNT
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_BREAK_OFF_ELAPSED
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_BREAK_OFF_WALL
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_BREAK_START_ELAPSED
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_BREAK_START_WALL
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_CLOCK_REF_BOOT_COUNT
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_CLOCK_REF_ELAPSED
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_CLOCK_REF_OFFSET
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_DATA_RESET_LOG_PENDING
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_DATA_RESET_NOTICE
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_INTEGRITY_RESET_LOG_PENDING
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_LAST_LOGGED_BOOT
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_PRE_TAMPER_CLOCK_REF_BOOT_COUNT
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_PRE_TAMPER_CLOCK_REF_ELAPSED
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_PRE_TAMPER_CLOCK_REF_OFFSET
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_REJECTION_BOOT_COUNT
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_REJECTION_SUPPRESSED
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_REJECTION_WINDOW_START
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_TIME_ZONE
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_UPTIME
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_VPN_LOCKDOWN
import com.example.internet_freiheit.data.system.GuardStateSchema.KEY_WALL_OFFSET
import com.example.internet_freiheit.domain.model.BreakSnapshot
import com.example.internet_freiheit.domain.model.ClockDriftPolicy
import com.example.internet_freiheit.domain.model.RejectionThrottle
import com.example.internet_freiheit.domain.model.RejectionThrottleSnapshot
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Small state of the guard that must survive restarts. Signed with a Keystore key, so values edited
 * outside the app are noticed: then everything is reset and the guard logs it once (see
 * [guardStateResetLogPending]). Keystore failures never count as such an edit (see [SignedStateStore]).
 */
@Singleton
class GuardStateStore @Inject constructor(
    @ApplicationContext context: Context,
    cipher: KeystoreCipher,
) {
    data class Heartbeat(
        val uptimeMillis: Long,
        val bootCount: Int,
        val wallClockOffsetMillis: Long,
    )

    private val store = SignedStateStore(
        storage = SharedPreferencesStateStorage(context.getSharedPreferences(GuardStateSchema.PREFS_NAME, Context.MODE_PRIVATE)),
        signer = KeystoreStateSigner(cipher, GuardStateSchema.HMAC_KEY_ALIAS),
        keys = GuardStateSchema.KEYS,
        signatureKey = GuardStateSchema.KEY_SIGNATURE,
        payload = GuardStateSchema::payload,
        // Only the guard's bookkeeping was touched, not the PIN or the rules: no setup notice.
        onTampered = { mapOf(KEY_INTEGRITY_RESET_LOG_PENDING to true) },
        log = { message, error -> Log.w(TAG, message, error) },
    )

    fun readHeartbeat(): Heartbeat? {
        val state = store.snapshot()
        val uptime = state.long(KEY_UPTIME) ?: return null
        return Heartbeat(
            uptimeMillis = uptime,
            bootCount = state.int(KEY_BOOT_COUNT) ?: -1,
            wallClockOffsetMillis = state.long(KEY_WALL_OFFSET) ?: 0L,
        )
    }

    fun writeHeartbeat(heartbeat: Heartbeat) = store.edit {
        put(KEY_UPTIME, heartbeat.uptimeMillis)
        put(KEY_BOOT_COUNT, heartbeat.bootCount)
        put(KEY_WALL_OFFSET, heartbeat.wallClockOffsetMillis)
    }

    var accessibilityWasEnabled: Boolean
        get() = store.snapshot().boolean(KEY_ACCESSIBILITY_ENABLED) ?: false
        set(value) = store.edit { put(KEY_ACCESSIBILITY_ENABLED, value) }

    /** Last state reported by the VPN service: Android's "Block connections without VPN" is on. */
    var vpnLockdownEnabled: Boolean
        get() = store.snapshot().boolean(KEY_VPN_LOCKDOWN) ?: false
        set(value) = store.edit { put(KEY_VPN_LOCKDOWN, value) }

    /** Boot whose restart was logged last, so each boot is logged once. */
    var lastLoggedBootCount: Int
        get() = store.snapshot().int(KEY_LAST_LOGGED_BOOT) ?: Int.MIN_VALUE
        set(value) = store.edit { put(KEY_LAST_LOGGED_BOOT, value) }

    var lastTimeZoneId: String?
        get() = store.snapshot()[KEY_TIME_ZONE] as? String
        set(value) = store.edit { put(KEY_TIME_ZONE, value) }

    /**
     * Called when stored protection data could not be read and was replaced by defaults: logged once
     * by the guard and explained on the setup screen.
     */
    fun markProtectedDataReset() = store.edit(commit = true) {
        put(KEY_DATA_RESET_LOG_PENDING, true)
        put(KEY_DATA_RESET_NOTICE, true)
    }

    var protectedDataResetLogPending: Boolean
        get() = store.snapshot().boolean(KEY_DATA_RESET_LOG_PENDING) ?: false
        set(value) = store.edit { put(KEY_DATA_RESET_LOG_PENDING, value) }

    var protectedDataResetNotice: Boolean
        get() = store.snapshot().boolean(KEY_DATA_RESET_NOTICE) ?: false
        set(value) = store.edit { put(KEY_DATA_RESET_NOTICE, value) }

    /** This state was edited outside the app and has been reset; the guard logs that once. */
    var guardStateResetLogPending: Boolean
        get() = store.snapshot().boolean(KEY_INTEGRITY_RESET_LOG_PENDING) ?: false
        // Stored only while set, see GuardStateSchema.ADDED_KEYS.
        set(value) = store.edit { put(KEY_INTEGRITY_RESET_LOG_PENDING, if (value) true else null) }

    /** Synchronously marks a pending device-admin disable request before the broadcast returns. */
    fun markDeviceAdminDisableRequestedPending() = store.edit(commit = true) {
        put(KEY_ADMIN_DISABLE_REQ_PENDING, true)
    }

    var deviceAdminDisableRequestedPending: Boolean
        get() = store.snapshot().boolean(KEY_ADMIN_DISABLE_REQ_PENDING) ?: false
        set(value) = store.edit { put(KEY_ADMIN_DISABLE_REQ_PENDING, value) }

    fun readClockReference(): ClockDriftPolicy.Reference? {
        val state = store.snapshot()
        val offset = state.long(KEY_CLOCK_REF_OFFSET) ?: return null
        return ClockDriftPolicy.Reference(
            offsetMillis = offset,
            bootCount = state.int(KEY_CLOCK_REF_BOOT_COUNT) ?: -1,
            elapsedRealtime = state.long(KEY_CLOCK_REF_ELAPSED) ?: 0L,
        )
    }

    fun writeClockReference(reference: ClockDriftPolicy.Reference) = store.edit {
        put(KEY_CLOCK_REF_OFFSET, reference.offsetMillis)
        put(KEY_CLOCK_REF_BOOT_COUNT, reference.bootCount)
        put(KEY_CLOCK_REF_ELAPSED, reference.elapsedRealtime)
    }

    /** Trusted clock reference saved before a manual clock change, used to verify automatic recovery. */
    fun readPreTamperClockReference(): ClockDriftPolicy.Reference? {
        val state = store.snapshot()
        val offset = state.long(KEY_PRE_TAMPER_CLOCK_REF_OFFSET) ?: return null
        return ClockDriftPolicy.Reference(
            offsetMillis = offset,
            bootCount = state.int(KEY_PRE_TAMPER_CLOCK_REF_BOOT_COUNT) ?: -1,
            elapsedRealtime = state.long(KEY_PRE_TAMPER_CLOCK_REF_ELAPSED) ?: 0L,
        )
    }

    fun writePreTamperClockReference(reference: ClockDriftPolicy.Reference?) = store.edit {
        put(KEY_PRE_TAMPER_CLOCK_REF_OFFSET, reference?.offsetMillis)
        put(KEY_PRE_TAMPER_CLOCK_REF_BOOT_COUNT, reference?.bootCount)
        put(KEY_PRE_TAMPER_CLOCK_REF_ELAPSED, reference?.elapsedRealtime)
    }

    fun readRejectionThrottle(): RejectionThrottleSnapshot? {
        val state = store.snapshot()
        val windowStart = state.long(KEY_REJECTION_WINDOW_START) ?: return null
        return RejectionThrottleSnapshot(
            windowStartElapsed = windowStart,
            windowBootCount = state.int(KEY_REJECTION_BOOT_COUNT) ?: RejectionThrottle.UNKNOWN_BOOT_COUNT,
            suppressed = state.int(KEY_REJECTION_SUPPRESSED) ?: 0,
        )
    }

    fun writeRejectionThrottle(snapshot: RejectionThrottleSnapshot) = store.edit {
        put(KEY_REJECTION_WINDOW_START, snapshot.windowStartElapsed)
        put(KEY_REJECTION_BOOT_COUNT, snapshot.windowBootCount)
        put(KEY_REJECTION_SUPPRESSED, snapshot.suppressed)
    }

    fun readBreakSnapshot(): BreakSnapshot? {
        val state = store.snapshot()
        val bootCount = state.int(KEY_BREAK_BOOT_COUNT) ?: return null
        return BreakSnapshot(
            bootCount = bootCount,
            sessionStartElapsed = state.long(KEY_BREAK_START_ELAPSED),
            screenOffElapsed = state.long(KEY_BREAK_OFF_ELAPSED),
            sessionStartWall = state.long(KEY_BREAK_START_WALL),
            screenOffWall = state.long(KEY_BREAK_OFF_WALL),
        )
    }

    fun writeBreakSnapshot(snapshot: BreakSnapshot) = store.edit {
        put(KEY_BREAK_BOOT_COUNT, snapshot.bootCount)
        put(KEY_BREAK_START_ELAPSED, snapshot.sessionStartElapsed)
        put(KEY_BREAK_OFF_ELAPSED, snapshot.screenOffElapsed)
        put(KEY_BREAK_START_WALL, snapshot.sessionStartWall)
        put(KEY_BREAK_OFF_WALL, snapshot.screenOffWall)
    }

    private fun Map<String, Any?>.boolean(key: String): Boolean? = this[key] as? Boolean

    private fun Map<String, Any?>.int(key: String): Int? = this[key] as? Int

    private fun Map<String, Any?>.long(key: String): Long? = this[key] as? Long

    private companion object {
        const val TAG = "GuardStateStore"
    }
}
