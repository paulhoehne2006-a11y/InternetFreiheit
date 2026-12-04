package com.example.internet_freiheit.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.internet_freiheit.service.GuardForegroundService
import com.example.internet_freiheit.service.WatchdogWorker
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Starts the guard right after a restart and records the restart in the tamper log, once per boot:
 * a forged boot broadcast from another app neither fakes a log entry nor does any harm.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in BOOT_ACTIONS) return
        val entryPoint = EntryPointAccessors.fromApplication(context, ReceiverEntryPoint::class.java)
        // QUICKBOOT_POWERON is not a protected system broadcast on stock Android; ignore forged late broadcasts.
        if (action == ACTION_QUICKBOOT_POWERON && entryPoint.clockSource().elapsedRealtime() >= MAX_BOOT_BROADCAST_ELAPSED_MILLIS) {
            return
        }
        GuardForegroundService.start(context)
        WatchdogWorker.schedule(context)
        val pendingResult = goAsync()
        entryPoint.applicationScope().launch {
            try {
                entryPoint.guardHousekeeping().onBootCompleted()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Boot handling failed", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "BootCompletedReceiver"
        const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
        const val MAX_BOOT_BROADCAST_ELAPSED_MILLIS = 5 * 60_000L

        val BOOT_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            ACTION_QUICKBOOT_POWERON,
        )
    }
}
