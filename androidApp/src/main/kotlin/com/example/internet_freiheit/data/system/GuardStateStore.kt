package com.example.internet_freiheit.data.system

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.example.internet_freiheit.domain.model.BreakSnapshot
import com.example.internet_freiheit.domain.model.ClockDriftPolicy
import com.example.internet_freiheit.domain.model.RejectionThrottle
import com.example.internet_freiheit.domain.model.RejectionThrottleSnapshot
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Small persistent bookkeeping for the guard (heartbeat and last observed states). */
@Singleton
class GuardStateStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    data class Heartbeat(
        val uptimeMillis: Long,
        val bootCount: Int,
        val wallClockOffsetMillis: Long,
    )

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun readHeartbeat(): Heartbeat? {
        if (!prefs.contains(KEY_UPTIME)) return null
        return Heartbeat(
            uptimeMillis = prefs.getLong(KEY_UPTIME, 0L),
            bootCount = prefs.getInt(KEY_BOOT_COUNT, -1),
            wallClockOffsetMillis = prefs.getLong(KEY_WALL_OFFSET, 0L),
        )
    }

    fun writeHeartbeat(heartbeat: Heartbeat) {
        prefs.edit {
            putLong(KEY_UPTIME, heartbeat.uptimeMillis)
            putInt(KEY_BOOT_COUNT, heartbeat.bootCount)
            putLong(KEY_WALL_OFFSET, heartbeat.wallClockOffsetMillis)
        }
    }

    var accessibilityWasEnabled: Boolean
        get() = prefs.getBoolean(KEY_ACCESSIBILITY_ENABLED, false)
        set(value) = prefs.edit { putBoolean(KEY_ACCESSIBILITY_ENABLED, value) }

    /** Last state reported by the VPN service: Android's "Block connections without VPN" is on. */
    var vpnLockdownEnabled: Boolean
        get() = prefs.getBoolean(KEY_VPN_LOCKDOWN, false)
        set(value) = prefs.edit { putBoolean(KEY_VPN_LOCKDOWN, value) }

    /** Boot whose restart was logged last, so each boot is logged once. */
    var lastLoggedBootCount: Int
        get() = prefs.getInt(KEY_LAST_LOGGED_BOOT, Int.MIN_VALUE)
        set(value) = prefs.edit { putInt(KEY_LAST_LOGGED_BOOT, value) }

    var lastTimeZoneId: String?
        get() = prefs.getString(KEY_TIME_ZONE, null)
        set(value) = prefs.edit { putString(KEY_TIME_ZONE, value) }

    /**
     * Called when stored protection data could not be read and was replaced by defaults: logged once
     * by the guard and explained on the setup screen.
     */
    fun markProtectedDataReset() {
        prefs.edit(commit = true) {
            putBoolean(KEY_DATA_RESET_LOG_PENDING, true)
            putBoolean(KEY_DATA_RESET_NOTICE, true)
        }
    }

    var protectedDataResetLogPending: Boolean
        get() = prefs.getBoolean(KEY_DATA_RESET_LOG_PENDING, false)
        set(value) = prefs.edit { putBoolean(KEY_DATA_RESET_LOG_PENDING, value) }

    var protectedDataResetNotice: Boolean
        get() = prefs.getBoolean(KEY_DATA_RESET_NOTICE, false)
        set(value) = prefs.edit { putBoolean(KEY_DATA_RESET_NOTICE, value) }

    /** Synchronously marks a pending device-admin disable request before the broadcast returns. */
    fun markDeviceAdminDisableRequestedPending() {
        prefs.edit(commit = true) { putBoolean(KEY_ADMIN_DISABLE_REQ_PENDING, true) }
    }

    var deviceAdminDisableRequestedPending: Boolean
        get() = prefs.getBoolean(KEY_ADMIN_DISABLE_REQ_PENDING, false)
        set(value) = prefs.edit { putBoolean(KEY_ADMIN_DISABLE_REQ_PENDING, value) }

    fun readClockReference(): ClockDriftPolicy.Reference? {
        if (!prefs.contains(KEY_CLOCK_REF_OFFSET)) return null
        return ClockDriftPolicy.Reference(
            offsetMillis = prefs.getLong(KEY_CLOCK_REF_OFFSET, 0L),
            bootCount = prefs.getInt(KEY_CLOCK_REF_BOOT_COUNT, -1),
            elapsedRealtime = prefs.getLong(KEY_CLOCK_REF_ELAPSED, 0L),
        )
    }

    fun writeClockReference(reference: ClockDriftPolicy.Reference) {
        prefs.edit {
            putLong(KEY_CLOCK_REF_OFFSET, reference.offsetMillis)
            putInt(KEY_CLOCK_REF_BOOT_COUNT, reference.bootCount)
            putLong(KEY_CLOCK_REF_ELAPSED, reference.elapsedRealtime)
        }
    }

    /** Trusted clock reference saved before a manual clock change, used to verify automatic recovery. */
    fun readPreTamperClockReference(): ClockDriftPolicy.Reference? {
        if (!prefs.contains(KEY_PRE_TAMPER_CLOCK_REF_OFFSET)) return null
        return ClockDriftPolicy.Reference(
            offsetMillis = prefs.getLong(KEY_PRE_TAMPER_CLOCK_REF_OFFSET, 0L),
            bootCount = prefs.getInt(KEY_PRE_TAMPER_CLOCK_REF_BOOT_COUNT, -1),
            elapsedRealtime = prefs.getLong(KEY_PRE_TAMPER_CLOCK_REF_ELAPSED, 0L),
        )
    }

    fun writePreTamperClockReference(reference: ClockDriftPolicy.Reference?) {
        prefs.edit {
            if (reference == null) {
                remove(KEY_PRE_TAMPER_CLOCK_REF_OFFSET)
                remove(KEY_PRE_TAMPER_CLOCK_REF_BOOT_COUNT)
                remove(KEY_PRE_TAMPER_CLOCK_REF_ELAPSED)
            } else {
                putLong(KEY_PRE_TAMPER_CLOCK_REF_OFFSET, reference.offsetMillis)
                putInt(KEY_PRE_TAMPER_CLOCK_REF_BOOT_COUNT, reference.bootCount)
                putLong(KEY_PRE_TAMPER_CLOCK_REF_ELAPSED, reference.elapsedRealtime)
            }
        }
    }

    fun readRejectionThrottle(): RejectionThrottleSnapshot? {
        if (!prefs.contains(KEY_REJECTION_WINDOW_START)) return null
        return RejectionThrottleSnapshot(
            windowStartElapsed = prefs.getLong(KEY_REJECTION_WINDOW_START, 0L),
            windowBootCount = prefs.getInt(KEY_REJECTION_BOOT_COUNT, RejectionThrottle.UNKNOWN_BOOT_COUNT),
            suppressed = prefs.getInt(KEY_REJECTION_SUPPRESSED, 0),
        )
    }

    fun writeRejectionThrottle(snapshot: RejectionThrottleSnapshot) {
        prefs.edit {
            if (snapshot.windowStartElapsed == null) {
                remove(KEY_REJECTION_WINDOW_START)
            } else {
                putLong(KEY_REJECTION_WINDOW_START, snapshot.windowStartElapsed)
            }
            putInt(KEY_REJECTION_BOOT_COUNT, snapshot.windowBootCount)
            putInt(KEY_REJECTION_SUPPRESSED, snapshot.suppressed)
        }
    }

    fun readBreakSnapshot(): BreakSnapshot? {
        if (!prefs.contains(KEY_BREAK_BOOT_COUNT)) return null
        return BreakSnapshot(
            bootCount = prefs.getInt(KEY_BREAK_BOOT_COUNT, -1),
            sessionStartElapsed = prefs.getLongOrNull(KEY_BREAK_START_ELAPSED),
            screenOffElapsed = prefs.getLongOrNull(KEY_BREAK_OFF_ELAPSED),
            sessionStartWall = prefs.getLongOrNull(KEY_BREAK_START_WALL),
            screenOffWall = prefs.getLongOrNull(KEY_BREAK_OFF_WALL),
        )
    }

    fun writeBreakSnapshot(snapshot: BreakSnapshot) {
        prefs.edit {
            putInt(KEY_BREAK_BOOT_COUNT, snapshot.bootCount)
            putLongOrRemove(KEY_BREAK_START_ELAPSED, snapshot.sessionStartElapsed)
            putLongOrRemove(KEY_BREAK_OFF_ELAPSED, snapshot.screenOffElapsed)
            putLongOrRemove(KEY_BREAK_START_WALL, snapshot.sessionStartWall)
            putLongOrRemove(KEY_BREAK_OFF_WALL, snapshot.screenOffWall)
        }
    }

    private fun SharedPreferences.getLongOrNull(key: String): Long? = if (contains(key)) getLong(key, 0L) else null

    private fun SharedPreferences.Editor.putLongOrRemove(key: String, value: Long?) {
        if (value == null) remove(key) else putLong(key, value)
    }

    private companion object {
        const val PREFS_NAME = "guard_state"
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
    }
}
