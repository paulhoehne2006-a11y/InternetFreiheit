package com.example.internet_freiheit.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Log
import com.example.internet_freiheit.MainActivity
import com.example.internet_freiheit.R
import com.example.internet_freiheit.data.system.GuardStateStore
import com.example.internet_freiheit.di.ApplicationScope
import com.example.internet_freiheit.domain.model.InternetPolicy
import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.domain.usecase.ComputeInternetPolicyUseCase
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import javax.inject.Inject

/**
 * Local on-device sinkhole VPN. Only the traffic of blocked apps is routed into the tunnel and
 * dropped (including DNS via blackhole DNS servers); every other app keeps using the normal network
 * directly.
 *
 * When no app is blocked ([InternetPolicy.Unrestricted] or empty [InternetPolicy.BlockOnly]), the
 * tunnel is closed and the service stops cleanly. If Android's always-on VPN is enabled, a minimal
 * keepalive tunnel with a non-default dummy route and this app excluded keeps the always-on status
 * healthy without affecting any app or [RemoteControlClient].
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
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Uncaught coroutine exception in VPN service", throwable)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + exceptionHandler)
    private val mutex = Mutex()
    private val tunnelLock = Any()
    private var tunnel: ParcelFileDescriptor? = null
    private var drainThread: Thread? = null
    private var appliedPolicy: InternetPolicy? = null
    private var appliedAlwaysOn: Boolean? = null
    @Volatile
    private var destroyed = false

    private sealed interface TunnelDecision {
        data object Close : TunnelDecision
        data class Open(val descriptor: ParcelFileDescriptor) : TunnelDecision
        data object Failed : TunnelDecision
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        scope.launch { applyCurrentPolicy() }
        return START_STICKY
    }

    override fun onRevoke() {
        guardState.vpnLockdownEnabled = false
        isUnrestrictedIdle = false
        // Log on ApplicationScope so stopSelf() -> onDestroy() -> scope.cancel() cannot abort it.
        applicationScope.launch { tamperLog.log(TamperEventType.VPN_REVOKED) }
        closeTunnel()
        appliedPolicy = null
        appliedAlwaysOn = null
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        synchronized(tunnelLock) {
            destroyed = true
        }
        closeTunnel()
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun applyCurrentPolicy() = mutex.withLock {
        if (destroyed) return@withLock
        val policy = try {
            computeInternetPolicy()
        } catch (e: Exception) {
            Log.w(TAG, "Cannot compute internet policy", e)
            return@withLock
        }
        val alwaysOn = isAlwaysOn
        if (policy == appliedPolicy && alwaysOn == appliedAlwaysOn && (tunnel != null || isUnrestrictedIdle)) {
            guardState.vpnLockdownEnabled = isLockdownEnabled
            return@withLock
        }
        when (val decision = establishTunnel(policy, alwaysOn)) {
            TunnelDecision.Close -> {
                closeTunnel()
                appliedPolicy = policy
                appliedAlwaysOn = alwaysOn
                isUnrestrictedIdle = true
                guardState.vpnLockdownEnabled = false
                stopSelf()
            }
            is TunnelDecision.Open -> {
                closeTunnel()
                val installed = synchronized(tunnelLock) {
                    if (destroyed) {
                        false
                    } else {
                        tunnel = decision.descriptor
                        isTunnelUp = true
                        isUnrestrictedIdle = false
                        startDrain(decision.descriptor)
                        true
                    }
                }
                if (!installed) {
                    try {
                        decision.descriptor.close()
                    } catch (e: IOException) {
                        Log.w(TAG, "Closing stale tunnel failed", e)
                    }
                    return@withLock
                }
                appliedPolicy = policy
                appliedAlwaysOn = alwaysOn
                guardState.vpnLockdownEnabled = isLockdownEnabled
            }
            TunnelDecision.Failed -> Unit
        }
    }

    private fun establishTunnel(policy: InternetPolicy, alwaysOn: Boolean): TunnelDecision = when (policy) {
        InternetPolicy.Unrestricted -> establishKeepaliveOrClose(alwaysOn)
        is InternetPolicy.BlockAllExcept -> {
            val builder = blockingBuilder()
            ignoreMissing { builder.addDisallowedApplication(packageName) }
            policy.allowedPackages.forEach { pkg -> ignoreMissing { builder.addDisallowedApplication(pkg) } }
            tryEstablish(builder)
        }
        is InternetPolicy.BlockOnly -> {
            val builder = blockingBuilder()
            val added = policy.blockedPackages
                .asSequence()
                .filter { it != packageName }
                .count { pkg -> ignoreMissing { builder.addAllowedApplication(pkg) } }
            if (added == 0) {
                establishKeepaliveOrClose(alwaysOn)
            } else {
                tryEstablish(builder)
            }
        }
    }

    private fun establishKeepaliveOrClose(alwaysOn: Boolean): TunnelDecision {
        if (!alwaysOn) return TunnelDecision.Close
        // Always-on VPN expects an active interface. Use a non-default /32 dummy route and exclude
        // this app so neither blocked/unblocked apps nor RemoteControlClient are blackholed.
        val builder = baseBuilder()
            .addAddress(TUN_ADDRESS_V4, 32)
            .addRoute(BLACKHOLE_DNS_V4, 32)
        ignoreMissing { builder.addDisallowedApplication(packageName) }
        return tryEstablish(builder)
    }

    private fun baseBuilder(): Builder = Builder()
        .setSession(getString(R.string.vpn_session_name))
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

    private fun blockingBuilder(): Builder = baseBuilder()
        .addAddress(TUN_ADDRESS_V4, 32)
        .addRoute("0.0.0.0", 0)
        .addAddress(TUN_ADDRESS_V6, 128)
        .addRoute("::", 0)
        .addDnsServer(BLACKHOLE_DNS_V4)
        .addDnsServer(BLACKHOLE_DNS_V6)

    private fun tryEstablish(builder: Builder): TunnelDecision = try {
        builder.establish()?.let(TunnelDecision::Open) ?: TunnelDecision.Failed
    } catch (e: IllegalStateException) {
        Log.w(TAG, "VPN could not be established", e)
        TunnelDecision.Failed
    } catch (e: SecurityException) {
        Log.w(TAG, "VPN could not be established", e)
        TunnelDecision.Failed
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
                ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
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
        val thread: Thread?
        val currentTunnel: ParcelFileDescriptor?
        synchronized(tunnelLock) {
            thread = drainThread
            drainThread = null
            currentTunnel = tunnel
            tunnel = null
            isTunnelUp = false
        }
        thread?.interrupt()
        try {
            currentTunnel?.close()
        } catch (e: IOException) {
            Log.w(TAG, "Closing tunnel failed", e)
        }
        // Closing the descriptor wakes the blocked read; waiting for the thread must never stall the main thread.
        if (thread != null && thread !== Thread.currentThread() && Looper.myLooper() != Looper.getMainLooper()) {
            try {
                thread.join(DRAIN_JOIN_TIMEOUT_MILLIS)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
    }

    companion object {
        private const val TAG = "InternetBlockerVpn"
        private const val TUN_ADDRESS_V4 = "10.215.173.1"
        private const val TUN_ADDRESS_V6 = "fdcf:7e2b:52a1::1"
        private const val BLACKHOLE_DNS_V4 = "10.215.173.2"
        private const val BLACKHOLE_DNS_V6 = "fdcf:7e2b:52a1::2"
        private const val MTU = 1500
        private const val DRAIN_JOIN_TIMEOUT_MILLIS = 500L

        /** True while a tunnel of this process is established; lets the guard restart a lost VPN quickly. */
        @Volatile
        var isTunnelUp: Boolean = false
            private set

        /** True when the service intentionally closed its tunnel because the policy needs no blocking. */
        @Volatile
        var isUnrestrictedIdle: Boolean = false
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
