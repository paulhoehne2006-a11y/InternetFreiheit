package com.example.internet_freiheit.data.system

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import com.example.internet_freiheit.data.security.KeystoreCipher
import com.example.internet_freiheit.domain.model.BreakSnapshot
import com.example.internet_freiheit.domain.model.ClockDriftPolicy
import com.example.internet_freiheit.domain.model.RejectionThrottle
import com.example.internet_freiheit.domain.model.RejectionThrottleSnapshot
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/** Small persistent bookkeeping for the guard (heartbeat and last observed states). */
@Singleton
class GuardStateStore @Inject constructor(
    @ApplicationContext context: Context,
    private val cipher: KeystoreCipher,
) {
    data class Heartbeat(
        val uptimeMillis: Long,
        val bootCount: Int,
        val wallClockOffsetMillis: Long,
    )

    private val lock = Any()
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var integrityChecked = false

    fun readHeartbeat(): Heartbeat? = synchronized(lock) {
        ensureIntegrityChecked()
        if (!prefs.contains(KEY_UPTIME)) return null
        Heartbeat(
            uptimeMillis = prefs.getLong(KEY_UPTIME, 0L),
            bootCount = prefs.getInt(KEY_BOOT_COUNT, -1),
            wallClockOffsetMillis = prefs.getLong(KEY_WALL_OFFSET, 0L),
        )
    }

    fun writeHeartbeat(heartbeat: Heartbeat) {
        editSigned {
            put(KEY_UPTIME, heartbeat.uptimeMillis)
            put(KEY_BOOT_COUNT, heartbeat.bootCount)
            put(KEY_WALL_OFFSET, heartbeat.wallClockOffsetMillis)
        }
    }

    var accessibilityWasEnabled: Boolean
        get() = synchronized(lock) {
            ensureIntegrityChecked()
            prefs.getBoolean(KEY_ACCESSIBILITY_ENABLED, false)
        }
        set(value) = editSigned { put(KEY_ACCESSIBILITY_ENABLED, value) }

    /** Last state reported by the VPN service: Android's "Block connections without VPN" is on. */
    var vpnLockdownEnabled: Boolean
        get() = synchronized(lock) {
            ensureIntegrityChecked()
            prefs.getBoolean(KEY_VPN_LOCKDOWN, false)
        }
        set(value) = editSigned { put(KEY_VPN_LOCKDOWN, value) }

    /** Boot whose restart was logged last, so each boot is logged once. */
    var lastLoggedBootCount: Int
        get() = synchronized(lock) {
            ensureIntegrityChecked()
            prefs.getInt(KEY_LAST_LOGGED_BOOT, Int.MIN_VALUE)
        }
        set(value) = editSigned { put(KEY_LAST_LOGGED_BOOT, value) }

    var lastTimeZoneId: String?
        get() = synchronized(lock) {
            ensureIntegrityChecked()
            prefs.getString(KEY_TIME_ZONE, null)
        }
        set(value) = editSigned { put(KEY_TIME_ZONE, value) }

    /**
     * Called when stored protection data could not be read and was replaced by defaults: logged once
     * by the guard and explained on the setup screen.
     */
    fun markProtectedDataReset() {
        editSigned(commit = true) {
            put(KEY_DATA_RESET_LOG_PENDING, true)
            put(KEY_DATA_RESET_NOTICE, true)
        }
    }

    var protectedDataResetLogPending: Boolean
        get() = synchronized(lock) {
            ensureIntegrityChecked()
            prefs.getBoolean(KEY_DATA_RESET_LOG_PENDING, false)
        }
        set(value) = editSigned { put(KEY_DATA_RESET_LOG_PENDING, value) }

    var protectedDataResetNotice: Boolean
        get() = synchronized(lock) {
            ensureIntegrityChecked()
            prefs.getBoolean(KEY_DATA_RESET_NOTICE, false)
        }
        set(value) = editSigned { put(KEY_DATA_RESET_NOTICE, value) }

    /** Synchronously marks a pending device-admin disable request before the broadcast returns. */
    fun markDeviceAdminDisableRequestedPending() {
        editSigned(commit = true) { put(KEY_ADMIN_DISABLE_REQ_PENDING, true) }
    }

    var deviceAdminDisableRequestedPending: Boolean
        get() = synchronized(lock) {
            ensureIntegrityChecked()
            prefs.getBoolean(KEY_ADMIN_DISABLE_REQ_PENDING, false)
        }
        set(value) = editSigned { put(KEY_ADMIN_DISABLE_REQ_PENDING, value) }

    fun readClockReference(): ClockDriftPolicy.Reference? = synchronized(lock) {
        ensureIntegrityChecked()
        if (!prefs.contains(KEY_CLOCK_REF_OFFSET)) return null
        ClockDriftPolicy.Reference(
            offsetMillis = prefs.getLong(KEY_CLOCK_REF_OFFSET, 0L),
            bootCount = prefs.getInt(KEY_CLOCK_REF_BOOT_COUNT, -1),
            elapsedRealtime = prefs.getLong(KEY_CLOCK_REF_ELAPSED, 0L),
        )
    }

    fun writeClockReference(reference: ClockDriftPolicy.Reference) {
        editSigned {
            put(KEY_CLOCK_REF_OFFSET, reference.offsetMillis)
            put(KEY_CLOCK_REF_BOOT_COUNT, reference.bootCount)
            put(KEY_CLOCK_REF_ELAPSED, reference.elapsedRealtime)
        }
    }

    /** Trusted clock reference saved before a manual clock change, used to verify automatic recovery. */
    fun readPreTamperClockReference(): ClockDriftPolicy.Reference? = synchronized(lock) {
        ensureIntegrityChecked()
        if (!prefs.contains(KEY_PRE_TAMPER_CLOCK_REF_OFFSET)) return null
        ClockDriftPolicy.Reference(
            offsetMillis = prefs.getLong(KEY_PRE_TAMPER_CLOCK_REF_OFFSET, 0L),
            bootCount = prefs.getInt(KEY_PRE_TAMPER_CLOCK_REF_BOOT_COUNT, -1),
            elapsedRealtime = prefs.getLong(KEY_PRE_TAMPER_CLOCK_REF_ELAPSED, 0L),
        )
    }

    fun writePreTamperClockReference(reference: ClockDriftPolicy.Reference?) {
        editSigned {
            if (reference == null) {
                put(KEY_PRE_TAMPER_CLOCK_REF_OFFSET, null)
                put(KEY_PRE_TAMPER_CLOCK_REF_BOOT_COUNT, null)
                put(KEY_PRE_TAMPER_CLOCK_REF_ELAPSED, null)
            } else {
                put(KEY_PRE_TAMPER_CLOCK_REF_OFFSET, reference.offsetMillis)
                put(KEY_PRE_TAMPER_CLOCK_REF_BOOT_COUNT, reference.bootCount)
                put(KEY_PRE_TAMPER_CLOCK_REF_ELAPSED, reference.elapsedRealtime)
            }
        }
    }

    fun readRejectionThrottle(): RejectionThrottleSnapshot? = synchronized(lock) {
        ensureIntegrityChecked()
        if (!prefs.contains(KEY_REJECTION_WINDOW_START)) return null
        RejectionThrottleSnapshot(
            windowStartElapsed = prefs.getLong(KEY_REJECTION_WINDOW_START, 0L),
            windowBootCount = prefs.getInt(KEY_REJECTION_BOOT_COUNT, RejectionThrottle.UNKNOWN_BOOT_COUNT),
            suppressed = prefs.getInt(KEY_REJECTION_SUPPRESSED, 0),
        )
    }

    fun writeRejectionThrottle(snapshot: RejectionThrottleSnapshot) {
        editSigned {
            put(KEY_REJECTION_WINDOW_START, snapshot.windowStartElapsed)
            put(KEY_REJECTION_BOOT_COUNT, snapshot.windowBootCount)
            put(KEY_REJECTION_SUPPRESSED, snapshot.suppressed)
        }
    }

    fun readBreakSnapshot(): BreakSnapshot? = synchronized(lock) {
        ensureIntegrityChecked()
        if (!prefs.contains(KEY_BREAK_BOOT_COUNT)) return null
        BreakSnapshot(
            bootCount = prefs.getInt(KEY_BREAK_BOOT_COUNT, -1),
            sessionStartElapsed = prefs.getLongOrNull(KEY_BREAK_START_ELAPSED),
            screenOffElapsed = prefs.getLongOrNull(KEY_BREAK_OFF_ELAPSED),
            sessionStartWall = prefs.getLongOrNull(KEY_BREAK_START_WALL),
            screenOffWall = prefs.getLongOrNull(KEY_BREAK_OFF_WALL),
        )
    }

    fun writeBreakSnapshot(snapshot: BreakSnapshot) {
        editSigned {
            put(KEY_BREAK_BOOT_COUNT, snapshot.bootCount)
            put(KEY_BREAK_START_ELAPSED, snapshot.sessionStartElapsed)
            put(KEY_BREAK_OFF_ELAPSED, snapshot.screenOffElapsed)
            put(KEY_BREAK_START_WALL, snapshot.sessionStartWall)
            put(KEY_BREAK_OFF_WALL, snapshot.screenOffWall)
        }
    }

    private fun editSigned(commit: Boolean = false, mutate: MutableMap<String, Any?>.() -> Unit) = synchronized(lock) {
        ensureIntegrityChecked()
        val state = readProtectedMapOrNull() ?: emptyStateMap()
        state.mutate()
        writeSignedState(state, commit = commit)
    }

    private fun ensureIntegrityChecked() {
        if (integrityChecked) return
        integrityChecked = true

        val storedSig = try {
            prefs.getString(KEY_INTEGRITY_SIG, null)
        } catch (_: ClassCastException) {
            resetForTamper()
            return
        }

        val currentState = readProtectedMapOrNull()
        if (currentState == null) {
            resetForTamper()
            return
        }

        val hasKey = try {
            cipher.hasHmacKey(HMAC_KEY_ALIAS)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to query keystore for guard state key", e)
            if (storedSig != null) {
                resetForTamper()
            }
            return
        }

        val previouslySigned = hasKey || storedSig != null
        if (!previouslySigned) {
            // Fresh install or upgrade from legacy unsigned preferences: sign existing values in place.
            writeSignedState(currentState, commit = true)
            return
        }

        if (storedSig == null || !verifySignature(currentState, storedSig)) {
            Log.w(TAG, "Guard state signature missing or invalid; failing closed")
            resetForTamper()
        }
    }

    private fun resetForTamper() {
        val resetState = emptyStateMap().apply {
            put(KEY_DATA_RESET_LOG_PENDING, true)
            put(KEY_DATA_RESET_NOTICE, true)
        }
        writeSignedState(resetState, commit = true, clearAllFirst = true)
    }

    private fun writeSignedState(
        state: Map<String, Any?>,
        commit: Boolean,
        clearAllFirst: Boolean = false,
    ) {
        val signature = try {
            Base64.getEncoder().encodeToString(cipher.signHmac(HMAC_KEY_ALIAS, canonicalPayload(state)))
        } catch (e: Exception) {
            Log.w(TAG, "Failed to sign guard state", e)
            null
        }
        prefs.edit(commit = commit) {
            if (clearAllFirst) clear()
            for ((key, _) in PROTECTED_KEYS) {
                when (val value = state[key]) {
                    null -> remove(key)
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is String -> putString(key, value)
                }
            }
            if (signature != null) {
                putString(KEY_INTEGRITY_SIG, signature)
            }
        }
    }

    private fun verifySignature(state: Map<String, Any?>, encodedSig: String): Boolean {
        val sigBytes = try {
            Base64.getDecoder().decode(encodedSig)
        } catch (_: IllegalArgumentException) {
            return false
        }
        return try {
            cipher.verifyHmac(HMAC_KEY_ALIAS, canonicalPayload(state), sigBytes)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to verify guard state signature", e)
            false
        }
    }

    private fun readProtectedMapOrNull(): MutableMap<String, Any?>? {
        val all = prefs.all
        val result = LinkedHashMap<String, Any?>(PROTECTED_KEYS.size)
        for ((key, kind) in PROTECTED_KEYS) {
            val raw = all[key]
            if (raw == null) {
                result[key] = null
                continue
            }
            val valid = when (kind) {
                ValueKind.BOOLEAN -> raw is Boolean
                ValueKind.INT -> raw is Int
                ValueKind.LONG -> raw is Long
                ValueKind.STRING -> raw is String
            }
            if (!valid) return null
            result[key] = raw
        }
        return result
    }

    private fun emptyStateMap(): MutableMap<String, Any?> = LinkedHashMap<String, Any?>(PROTECTED_KEYS.size).apply {
        for ((key, _) in PROTECTED_KEYS) put(key, null)
    }

    private fun canonicalPayload(state: Map<String, Any?>): ByteArray {
        val sb = StringBuilder(512).append(PAYLOAD_DOMAIN).append('\n')
        for ((key, _) in PROTECTED_KEYS) {
            sb.append(key).append('=')
            when (val value = state[key]) {
                null -> sb.append("<absent>")
                is Boolean -> sb.append("B:").append(value)
                is Int -> sb.append("I:").append(value)
                is Long -> sb.append("L:").append(value)
                is String -> sb.append("S:").append(value.length).append(':').append(value)
            }
            sb.append('\n')
        }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    private fun SharedPreferences.getLongOrNull(key: String): Long? = if (contains(key)) getLong(key, 0L) else null

    private enum class ValueKind { BOOLEAN, INT, LONG, STRING }

    private companion object {
        const val TAG = "GuardStateStore"
        const val PREFS_NAME = "guard_state"
        const val HMAC_KEY_ALIAS = "internet_freiheit_guard_state_hmac_v1"
        const val PAYLOAD_DOMAIN = "guard_state:v1"
        const val KEY_INTEGRITY_SIG = "guard_state_hmac"

        const val KEY_UPTIME = "heartbeat_uptime"
        const val KEY_BOOT_COUNT = "heartbeat_boot_count"
        const val KEY_WALL_OFFSET = "heartbeat_wall_offset"
        const val KEY_ACCESSIBILITY_ENABLED = "accessibility_enabled"
        const val KEY_TIME_ZONE = "time_zone"
        const val KEY_VPN_LOCKDOWN = "vpn_lockdown"
        const val KEY_LAST_LOGGED_BOOT = "last_logged_boot"
        const val KEY_CLOCK_REF_OFFSET = "clock_ref_offset"
        const val KEY_CLOCK_REF_BOOT_COUNT = "clock_ref_boot_count"
        const val KEY_CLOCK_REF_ELAPSED = "clock_ref_elapsed"
        const val KEY_PRE_TAMPER_CLOCK_REF_OFFSET = "pre_tamper_clock_ref_offset"
        const val KEY_PRE_TAMPER_CLOCK_REF_BOOT_COUNT = "pre_tamper_clock_ref_boot_count"
        const val KEY_PRE_TAMPER_CLOCK_REF_ELAPSED = "pre_tamper_clock_ref_elapsed"
        const val KEY_DATA_RESET_LOG_PENDING = "data_reset_log_pending"
        const val KEY_DATA_RESET_NOTICE = "data_reset_notice"
        const val KEY_ADMIN_DISABLE_REQ_PENDING = "admin_disable_req_pending"
        const val KEY_REJECTION_WINDOW_START = "rejection_window_start"
        const val KEY_REJECTION_BOOT_COUNT = "rejection_boot_count"
        const val KEY_REJECTION_SUPPRESSED = "rejection_suppressed"
        const val KEY_BREAK_BOOT_COUNT = "break_boot_count"
        const val KEY_BREAK_START_ELAPSED = "break_start_elapsed"
        const val KEY_BREAK_OFF_ELAPSED = "break_off_elapsed"
        const val KEY_BREAK_START_WALL = "break_start_wall"
        const val KEY_BREAK_OFF_WALL = "break_off_wall"

        val PROTECTED_KEYS: List<Pair<String, ValueKind>> = listOf(
            KEY_UPTIME to ValueKind.LONG,
            KEY_BOOT_COUNT to ValueKind.INT,
            KEY_WALL_OFFSET to ValueKind.LONG,
            KEY_ACCESSIBILITY_ENABLED to ValueKind.BOOLEAN,
            KEY_TIME_ZONE to ValueKind.STRING,
            KEY_VPN_LOCKDOWN to ValueKind.BOOLEAN,
            KEY_LAST_LOGGED_BOOT to ValueKind.INT,
            KEY_CLOCK_REF_OFFSET to ValueKind.LONG,
            KEY_CLOCK_REF_BOOT_COUNT to ValueKind.INT,
            KEY_CLOCK_REF_ELAPSED to ValueKind.LONG,
            KEY_PRE_TAMPER_CLOCK_REF_OFFSET to ValueKind.LONG,
            KEY_PRE_TAMPER_CLOCK_REF_BOOT_COUNT to ValueKind.INT,
            KEY_PRE_TAMPER_CLOCK_REF_ELAPSED to ValueKind.LONG,
            KEY_DATA_RESET_LOG_PENDING to ValueKind.BOOLEAN,
            KEY_DATA_RESET_NOTICE to ValueKind.BOOLEAN,
            KEY_ADMIN_DISABLE_REQ_PENDING to ValueKind.BOOLEAN,
            KEY_REJECTION_WINDOW_START to ValueKind.LONG,
            KEY_REJECTION_BOOT_COUNT to ValueKind.INT,
            KEY_REJECTION_SUPPRESSED to ValueKind.INT,
            KEY_BREAK_BOOT_COUNT to ValueKind.INT,
            KEY_BREAK_START_ELAPSED to ValueKind.LONG,
            KEY_BREAK_OFF_ELAPSED to ValueKind.LONG,
            KEY_BREAK_START_WALL to ValueKind.LONG,
            KEY_BREAK_OFF_WALL to ValueKind.LONG,
        )
    }
}
