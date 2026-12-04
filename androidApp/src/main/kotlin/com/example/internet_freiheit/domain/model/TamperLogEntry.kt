package com.example.internet_freiheit.domain.model

enum class TamperEventType {
    WRONG_PIN,
    WRONG_RECOVERY_CODE,
    PIN_LOCKOUT,
    RECOVERY_CODE_USED,
    SETTINGS_ACCESS_BLOCKED,
    DEVICE_ADMIN_DISABLE_REQUESTED,
    DEVICE_ADMIN_DISABLED,
    ACCESSIBILITY_SERVICE_DISABLED,
    VPN_REVOKED,
    APP_STOP_ATTEMPT,
    DEVICE_REBOOT,
    SYSTEM_TIME_CHANGED,
    MULTI_WINDOW_BLOCKED,
    WRONG_RELEASE_PIN,
    SPECIAL_ALLOWANCE_GRANTED,

    /** A signed command from the parent's phone was carried out. */
    REMOTE_COMMAND,

    /** A message on the remote topic was rejected (forged, expired or replayed). */
    REMOTE_COMMAND_REJECTED,

    /** Stored PIN or protection settings were unreadable and had to be reset. */
    PROTECTED_DATA_RESET,

    /** A PIN was disabled after too many wrong attempts in a row. */
    PIN_DISABLED,

    /** One or more boots happened without the guard running (e.g. safe mode). */
    UNGUARDED_BOOT_DETECTED,

    /** The guard's own bookkeeping (clock references, boot counter) was edited outside the app and reset. */
    GUARD_STATE_RESET,
}

data class TamperLogEntry(
    val id: Long,
    val type: TamperEventType,
    val wallClockMillis: Long,
    val elapsedRealtimeMillis: Long,
    val bootCount: Int,
    val details: String?,
)
