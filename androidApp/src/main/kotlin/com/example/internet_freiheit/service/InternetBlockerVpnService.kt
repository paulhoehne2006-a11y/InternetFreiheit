package com.example.internet_freiheit.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import com.example.internet_freiheit.MainActivity
import com.example.internet_freiheit.R
import com.example.internet_freiheit.data.system.GuardStateStore
import com.example.internet_freiheit.domain.model.InternetPolicy
import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.domain.usecase.ComputeInternetPolicyUseCase
import dagger.hilt.android.AndroidEntryPoint
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.FileInputStream
import java.io.IOException
import javax.inject.Inject

/**
 * Local on-device sinkhole VPN. Only the traffic of blocked apps is routed into the tunnel and
 * dropped; every other app keeps using the normal network directly. Without restrictions only this
 * app is routed, which keeps an always-on VPN connected without affecting other apps.
 *
 * Android's "Block connections without VPN" (lockdown) cuts every app that is not routed through
 * the VPN off the network, which contradicts this split routing. It is detected and reported so
 * the parent can switch it off.
 */
@AndroidEntryPoint
class InternetBlockerVpnService : VpnService() {

    @Inject
    lateinit var computeInternetPolicy: ComputeInternetPolicyUseCase

    @Inject
    lateinit var tamperLog: TamperLogRepository

    @Inject
    lateinit var guardState: GuardStateStore

    @Inject
    lateinit var session: ParentSessionRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()
    private var tunnel: ParcelFileDescriptor? = null
    private var drainThread: Thread? = null
    private var appliedPolicy: InternetPolicy? = null
    private var allowanceEndJob: Job? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        scope.launch { applyCurrentPolicy() }
        return START_STICKY
    }

    override fun onRevoke() {
        guardState.vpnLockdownEnabled = false
        scope.launch { tamperLog.log(TamperEventType.VPN_REVOKED) }
        closeTunnel()
        appliedPolicy = null
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        closeTunnel()
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun applyCurrentPolicy() = mutex.withLock {
        val policy = try {
            computeInternetPolicy()
        } catch (e: Exception) {
            Log.w(TAG, "Cannot compute internet policy", e)
            return@withLock
        }
        if (policy != appliedPolicy || tunnel == null) {
            val newTunnel = establishTunnel(policy) ?: return@withLock
            closeTunnel()
            tunnel = newTunnel
            isTunnelUp = true
            startDrain(newTunnel)
            appliedPolicy = policy
        }
        guardState.vpnLockdownEnabled = isLockdownEnabled
        scheduleAllowanceEnd()
    }

    /** A special allowance lifts the internet locks; restore them exactly when it ends. */
    private fun scheduleAllowanceEnd() {
        allowanceEndJob?.cancel()
        val remaining = session.deviceAllowanceRemainingMillis()
        if (remaining <= 0L) return
        allowanceEndJob = scope.launch {
            delay(remaining + ALLOWANCE_END_SLACK_MILLIS)
            applyCurrentPolicy()
        }
    }

    private fun establishTunnel(policy: InternetPolicy): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession(getString(R.string.vpn_session_name))
            .addAddress(TUN_ADDRESS_V4, 32)
            .addRoute("0.0.0.0", 0)
            .addAddress(TUN_ADDRESS_V6, 128)
            .addRoute("::", 0)
            .setMtu(MTU)
            .setBlocking(true)
            .setConfigureIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        when (policy) {
            InternetPolicy.Unrestricted -> builder.addAllowedApplication(packageName)
            is InternetPolicy.BlockAllExcept -> {
                builder.addDisallowedApplication(packageName)
                policy.allowedPackages.forEach { pkg -> ignoreMissing { builder.addDisallowedApplication(pkg) } }
            }
            is InternetPolicy.BlockOnly -> {
                val added = policy.blockedPackages.count { pkg -> ignoreMissing { builder.addAllowedApplication(pkg) } }
                if (added == 0) builder.addAllowedApplication(packageName)
            }
        }
        return try {
            builder.establish()
        } catch (e: IllegalStateException) {
            Log.w(TAG, "VPN could not be established", e)
            null
        } catch (e: SecurityException) {
            Log.w(TAG, "VPN could not be established", e)
            null
        }
    }

    private inline fun ignoreMissing(block: () -> Unit): Boolean = try {
        block()
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /** Reads and discards every packet so blocked connections simply time out. */
    private fun startDrain(descriptor: ParcelFileDescriptor) {
        drainThread = Thread({
            val buffer = ByteArray(MTU)
            try {
                FileInputStream(descriptor.fileDescriptor).use { input ->
                    while (!Thread.currentThread().isInterrupted) {
                        if (input.read(buffer) < 0) break
                    }
                }
            } catch (e: IOException) {
                // Tunnel closed.
            }
        }, "vpn-sinkhole").apply {
            isDaemon = true
            start()
        }
    }

    private fun closeTunnel() {
        drainThread?.interrupt()
        drainThread = null
        try {
            tunnel?.close()
        } catch (e: IOException) {
            Log.w(TAG, "Closing tunnel failed", e)
        }
        tunnel = null
        isTunnelUp = false
    }

    companion object {
        private const val TAG = "InternetBlockerVpn"
        private const val TUN_ADDRESS_V4 = "10.215.173.1"
        private const val TUN_ADDRESS_V6 = "fdcf:7e2b:52a1::1"
        private const val MTU = 1500
        private const val ALLOWANCE_END_SLACK_MILLIS = 500L

        /** True while a tunnel of this process is established; lets the guard restart a lost VPN quickly. */
        @Volatile
        var isTunnelUp: Boolean = false
            private set

        /** Starts or updates the VPN if the user has granted VPN permission. */
        fun reconcile(context: Context) {
            if (prepare(context) != null) return
            try {
                context.startService(Intent(context, InternetBlockerVpnService::class.java))
            } catch (e: IllegalStateException) {
                Log.w(TAG, "VPN service could not be started", e)
            } catch (e: SecurityException) {
                Log.w(TAG, "VPN service could not be started", e)
            }
        }
    }
}
