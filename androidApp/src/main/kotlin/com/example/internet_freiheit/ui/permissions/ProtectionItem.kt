package com.example.internet_freiheit.ui.permissions

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.VpnLock
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.ProtectionStatus

/**
 * A system permission or feature the protection depends on, in setup order.
 *
 * @property isRequired the setup assistant cannot be finished without it.
 */
enum class ProtectionItem(
    @param:StringRes val titleRes: Int,
    @param:StringRes val descriptionRes: Int,
    val isRequired: Boolean,
    val isGranted: (ProtectionStatus) -> Boolean,
) {
    ACCESSIBILITY(
        R.string.protection_accessibility_title,
        R.string.protection_accessibility_body,
        isRequired = true,
        isGranted = ProtectionStatus::accessibilityServiceEnabled,
    ),
    USAGE_ACCESS(
        R.string.protection_usage_title,
        R.string.protection_usage_body,
        isRequired = true,
        isGranted = ProtectionStatus::usageAccessGranted,
    ),
    OVERLAY(
        R.string.protection_overlay_title,
        R.string.protection_overlay_body,
        isRequired = true,
        isGranted = ProtectionStatus::overlayPermissionGranted,
    ),
    NOTIFICATIONS(
        R.string.protection_notifications_title,
        R.string.protection_notifications_body,
        isRequired = false,
        isGranted = ProtectionStatus::notificationsGranted,
    ),
    BATTERY(
        R.string.protection_battery_title,
        R.string.protection_battery_body,
        isRequired = false,
        isGranted = ProtectionStatus::batteryOptimizationIgnored,
    ),
    VPN(
        R.string.protection_vpn_title,
        R.string.protection_vpn_body,
        isRequired = false,
        isGranted = ProtectionStatus::vpnPermissionGranted,
    ),
    DEVICE_ADMIN(
        R.string.protection_device_admin_title,
        R.string.protection_device_admin_body,
        isRequired = false,
        isGranted = ProtectionStatus::deviceAdminActive,
    ),
}

/** Where to find the switch in Android's settings once the button opened them. */
@get:StringRes
val ProtectionItem.howToRes: Int
    get() = when (this) {
        ProtectionItem.ACCESSIBILITY -> R.string.protection_howto_accessibility
        ProtectionItem.USAGE_ACCESS -> R.string.protection_howto_usage
        ProtectionItem.OVERLAY -> R.string.protection_howto_overlay
        ProtectionItem.NOTIFICATIONS -> R.string.protection_howto_notifications
        ProtectionItem.BATTERY -> R.string.protection_howto_battery
        ProtectionItem.VPN -> R.string.protection_howto_vpn
        ProtectionItem.DEVICE_ADMIN -> R.string.protection_howto_device_admin
    }

/** Kept out of the enum so the setup flow logic stays free of Compose types. */
val ProtectionItem.icon: ImageVector
    get() = when (this) {
        ProtectionItem.ACCESSIBILITY -> Icons.Outlined.AccessibilityNew
        ProtectionItem.USAGE_ACCESS -> Icons.Outlined.QueryStats
        ProtectionItem.OVERLAY -> Icons.Outlined.Layers
        ProtectionItem.NOTIFICATIONS -> Icons.Outlined.Notifications
        ProtectionItem.BATTERY -> Icons.Outlined.BatteryChargingFull
        ProtectionItem.VPN -> Icons.Outlined.VpnLock
        ProtectionItem.DEVICE_ADMIN -> Icons.Outlined.AdminPanelSettings
    }
