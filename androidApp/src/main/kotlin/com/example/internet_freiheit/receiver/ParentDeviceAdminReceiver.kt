package com.example.internet_freiheit.receiver

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.TamperEventType
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Device admin that prevents uninstalling the app while active and logs deactivation attempts. */
class ParentDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        val entryPoint = EntryPointAccessors.fromApplication(context, ReceiverEntryPoint::class.java)
        // Do not call goAsync() here: DeviceAdminReceiver relies on synchronous getResultExtras().
        // Persist synchronously so GuardHousekeeping logs it even if the process dies first.
        entryPoint.guardStateStore().markDeviceAdminDisableRequestedPending()
        entryPoint.applicationScope().launch {
            try {
                entryPoint.guardHousekeeping().flushPendingDeviceAdminDisableRequest()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed to log device admin disable request", e)
            }
        }
        return context.getString(R.string.device_admin_disable_warning)
    }

    override fun onDisabled(context: Context, intent: Intent) {
        val entryPoint = EntryPointAccessors.fromApplication(context, ReceiverEntryPoint::class.java)
        val pendingResult = goAsync()
        entryPoint.applicationScope().launch {
            try {
                entryPoint.tamperLogRepository().log(TamperEventType.DEVICE_ADMIN_DISABLED)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed to log device admin disabled", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "ParentDeviceAdmin"
    }
}
