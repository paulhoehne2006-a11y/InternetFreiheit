package com.example.internet_freiheit.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.service.GuardForegroundService
import com.example.internet_freiheit.service.WatchdogWorker
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.launch

/** Starts the guard right after a restart and records the restart in the tamper log. */
class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in BOOT_ACTIONS) return
        val entryPoint = EntryPointAccessors.fromApplication(context, ReceiverEntryPoint::class.java)
        GuardForegroundService.start(context)
        WatchdogWorker.schedule(context)
        val pendingResult = goAsync()
        entryPoint.applicationScope().launch {
            try {
                entryPoint.tamperLogRepository().log(TamperEventType.DEVICE_REBOOT)
                entryPoint.guardHousekeeping().runFullMaintenance()
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        val BOOT_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
        )
    }
}
