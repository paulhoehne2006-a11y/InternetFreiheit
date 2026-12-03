package com.example.internet_freiheit.domain.model

/** Which system permissions/features required for enforcement are granted. */
data class ProtectionStatus(
    val accessibilityServiceEnabled: Boolean,
    val usageAccessGranted: Boolean,
    val deviceAdminActive: Boolean,
    val overlayPermissionGranted: Boolean,
    val notificationsGranted: Boolean,
    val batteryOptimizationIgnored: Boolean,
    val vpnPermissionGranted: Boolean,
    /**
     * Android's "Block connections without VPN" is on. The sinkhole only routes blocked apps, so in
     * lockdown mode every other app loses its connection as well. Not counted as missing protection.
     */
    val vpnLockdownEnabled: Boolean = false,
) {
    val missingCount: Int
        get() = listOf(
            accessibilityServiceEnabled,
            usageAccessGranted,
            deviceAdminActive,
            overlayPermissionGranted,
            notificationsGranted,
            batteryOptimizationIgnored,
            vpnPermissionGranted,
        ).count { !it }

    val isComplete: Boolean
        get() = missingCount == 0
}
