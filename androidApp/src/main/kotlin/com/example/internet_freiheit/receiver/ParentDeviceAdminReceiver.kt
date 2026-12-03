package com.example.internet_freiheit.receiver

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.TamperEventType
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.launch

/** Device admin that prevents uninstalling the app while active and logs deactivation attempts. */
class ParentDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        log(context, TamperEventType.DEVICE_ADMIN_DISABLE_REQUESTED)
        return context.getString(R.string.device_admin_disable_warning)
    }

    override fun onDisabled(context: Context, intent: Intent) {
        log(context, TamperEventType.DEVICE_ADMIN_DISABLED)
    }

    private fun log(context: Context, type: TamperEventType) {
        val entryPoint = EntryPointAccessors.fromApplication(context, ReceiverEntryPoint::class.java)
        entryPoint.applicationScope().launch { entryPoint.tamperLogRepository().log(type) }
    }
}
