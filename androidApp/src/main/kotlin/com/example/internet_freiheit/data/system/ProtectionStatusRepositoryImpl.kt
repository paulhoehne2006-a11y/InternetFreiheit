package com.example.internet_freiheit.data.system

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.net.VpnService
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.example.internet_freiheit.di.IoDispatcher
import com.example.internet_freiheit.domain.model.ProtectionStatus
import com.example.internet_freiheit.domain.repository.ProtectionStatusRepository
import com.example.internet_freiheit.domain.repository.UsageRepository
import com.example.internet_freiheit.service.GuardAccessibilityService
import com.example.internet_freiheit.receiver.ParentDeviceAdminReceiver
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProtectionStatusRepositoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val usageRepository: UsageRepository,
    private val guardState: GuardStateStore,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ProtectionStatusRepository {

    override suspend fun fetchStatus(): ProtectionStatus = withContext(ioDispatcher) {
        currentStatus()
    }

    override fun currentStatus(): ProtectionStatus {
        val vpnPermissionGranted = VpnService.prepare(context) == null
        return ProtectionStatus(
            accessibilityServiceEnabled = isAccessibilityServiceEnabled(),
            usageAccessGranted = usageRepository.hasUsageAccess(),
            deviceAdminActive = context.getSystemService(DevicePolicyManager::class.java)
                ?.isAdminActive(ComponentName(context, ParentDeviceAdminReceiver::class.java)) == true,
            overlayPermissionGranted = Settings.canDrawOverlays(context),
            notificationsGranted = NotificationManagerCompat.from(context).areNotificationsEnabled(),
            batteryOptimizationIgnored = context.getSystemService(PowerManager::class.java)
                ?.isIgnoringBatteryOptimizations(context.packageName) == true,
            vpnPermissionGranted = vpnPermissionGranted,
            vpnLockdownEnabled = vpnPermissionGranted && guardState.vpnLockdownEnabled,
        )
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expected = ComponentName(context, GuardAccessibilityService::class.java)
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: return false
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
    }
}
