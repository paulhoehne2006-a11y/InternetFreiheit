package com.example.internet_freiheit.data.system

import android.content.Context
import androidx.core.content.edit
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

    var lastTimeZoneId: String?
        get() = prefs.getString(KEY_TIME_ZONE, null)
        set(value) = prefs.edit { putString(KEY_TIME_ZONE, value) }

    private companion object {
        const val PREFS_NAME = "guard_state"
        const val KEY_UPTIME = "heartbeat_uptime"
        const val KEY_BOOT_COUNT = "heartbeat_boot_count"
        const val KEY_WALL_OFFSET = "heartbeat_wall_offset"
        const val KEY_ACCESSIBILITY_ENABLED = "accessibility_enabled"
        const val KEY_TIME_ZONE = "time_zone"
        const val KEY_VPN_LOCKDOWN = "vpn_lockdown"
    }
}
