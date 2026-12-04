package com.example.internet_freiheit.data.system

import com.example.internet_freiheit.data.security.SignedKey
import com.example.internet_freiheit.data.security.StateValueKind

/** Keys of [GuardStateStore] and the bytes its signature covers. */
internal object GuardStateSchema {
    const val PREFS_NAME = "guard_state"
    const val HMAC_KEY_ALIAS = "internet_freiheit_guard_state_hmac_v1"
    const val KEY_SIGNATURE = "guard_state_hmac"
    private const val PAYLOAD_DOMAIN = "guard_state:v1"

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

    /** The guard state was changed outside the app and reset; logged once by the guard. */
    const val KEY_INTEGRITY_RESET_LOG_PENDING = "guard_state_reset_log_pending"

    /** Signed since version 1: always part of the payload, missing ones as `<absent>`. */
    private val VERSION_1_KEYS: List<SignedKey> = listOf(
        SignedKey(KEY_UPTIME, StateValueKind.LONG),
        SignedKey(KEY_BOOT_COUNT, StateValueKind.INT),
        SignedKey(KEY_WALL_OFFSET, StateValueKind.LONG),
        SignedKey(KEY_ACCESSIBILITY_ENABLED, StateValueKind.BOOLEAN),
        SignedKey(KEY_TIME_ZONE, StateValueKind.STRING),
        SignedKey(KEY_VPN_LOCKDOWN, StateValueKind.BOOLEAN),
        SignedKey(KEY_LAST_LOGGED_BOOT, StateValueKind.INT),
        SignedKey(KEY_CLOCK_REF_OFFSET, StateValueKind.LONG),
        SignedKey(KEY_CLOCK_REF_BOOT_COUNT, StateValueKind.INT),
        SignedKey(KEY_CLOCK_REF_ELAPSED, StateValueKind.LONG),
        SignedKey(KEY_PRE_TAMPER_CLOCK_REF_OFFSET, StateValueKind.LONG),
        SignedKey(KEY_PRE_TAMPER_CLOCK_REF_BOOT_COUNT, StateValueKind.INT),
        SignedKey(KEY_PRE_TAMPER_CLOCK_REF_ELAPSED, StateValueKind.LONG),
        SignedKey(KEY_DATA_RESET_LOG_PENDING, StateValueKind.BOOLEAN),
        SignedKey(KEY_DATA_RESET_NOTICE, StateValueKind.BOOLEAN),
        SignedKey(KEY_ADMIN_DISABLE_REQ_PENDING, StateValueKind.BOOLEAN),
        SignedKey(KEY_REJECTION_WINDOW_START, StateValueKind.LONG),
        SignedKey(KEY_REJECTION_BOOT_COUNT, StateValueKind.INT),
        SignedKey(KEY_REJECTION_SUPPRESSED, StateValueKind.INT),
        SignedKey(KEY_BREAK_BOOT_COUNT, StateValueKind.INT),
        SignedKey(KEY_BREAK_START_ELAPSED, StateValueKind.LONG),
        SignedKey(KEY_BREAK_OFF_ELAPSED, StateValueKind.LONG),
        SignedKey(KEY_BREAK_START_WALL, StateValueKind.LONG),
        SignedKey(KEY_BREAK_OFF_WALL, StateValueKind.LONG),
    )

    /**
     * Added after version 1: only part of the payload while set, so the signatures existing
     * installations stored stay valid. New keys go here, never into [VERSION_1_KEYS].
     */
    private val ADDED_KEYS: List<SignedKey> = listOf(
        SignedKey(KEY_INTEGRITY_RESET_LOG_PENDING, StateValueKind.BOOLEAN),
    )

    val KEYS: List<SignedKey> = VERSION_1_KEYS + ADDED_KEYS

    fun payload(state: Map<String, Any?>): ByteArray {
        val sb = StringBuilder(512).append(PAYLOAD_DOMAIN).append('\n')
        for (key in VERSION_1_KEYS) sb.appendEntry(key.name, state[key.name])
        for (key in ADDED_KEYS) state[key.name]?.let { sb.appendEntry(key.name, it) }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    private fun StringBuilder.appendEntry(name: String, value: Any?) {
        append(name).append('=')
        when (value) {
            null -> append("<absent>")
            is Boolean -> append("B:").append(value)
            is Int -> append("I:").append(value)
            is Long -> append("L:").append(value)
            is String -> append("S:").append(value.length).append(':').append(value)
        }
        append('\n')
    }
}
