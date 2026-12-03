package com.example.internet_freiheit.ui.permissions

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import com.example.internet_freiheit.R
import com.example.internet_freiheit.receiver.ParentDeviceAdminReceiver

/**
 * Opens the system screen or dialog that grants a [ProtectionItem].
 *
 * @param onBeforeSystemScreen called before leaving the app, to keep the parent session open.
 * @param onResult called when an in-app dialog (VPN, notifications) returns; system screens are
 *   re-checked by the caller on resume.
 */
@Composable
fun rememberProtectionItemLauncher(
    onBeforeSystemScreen: () -> Unit,
    onResult: () -> Unit,
): (ProtectionItem) -> Unit {
    val context = LocalContext.current
    val deviceAdminExplanation = stringResource(R.string.device_admin_description)
    val beforeSystemScreen by rememberUpdatedState(onBeforeSystemScreen)
    val result by rememberUpdatedState(onResult)

    val vpnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result() }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) {
            beforeSystemScreen()
            context.openSystemScreen(appNotificationSettings(context))
        }
        result()
    }

    return { item ->
        beforeSystemScreen()
        when (item) {
            ProtectionItem.ACCESSIBILITY -> context.openSystemScreen(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            ProtectionItem.USAGE_ACCESS -> context.openSystemScreen(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            ProtectionItem.OVERLAY -> context.openSystemScreen(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri()),
            )
            ProtectionItem.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                context.openSystemScreen(appNotificationSettings(context))
            }
            ProtectionItem.BATTERY -> context.openSystemScreen(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri()),
            )
            ProtectionItem.VPN -> {
                val prepare = VpnService.prepare(context)
                if (prepare != null) vpnLauncher.launch(prepare) else result()
            }
            ProtectionItem.DEVICE_ADMIN -> context.openSystemScreen(
                Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ComponentName(context, ParentDeviceAdminReceiver::class.java))
                    .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, deviceAdminExplanation),
            )
        }
    }
}

private fun appNotificationSettings(context: Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

/** Starts a system screen; falls back to the main settings if the device does not offer it. */
fun Context.openSystemScreen(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}
