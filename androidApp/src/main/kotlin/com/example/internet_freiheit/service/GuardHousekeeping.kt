package com.example.internet_freiheit.service

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import com.example.internet_freiheit.data.system.GuardStateStore
import com.example.internet_freiheit.domain.model.ClockDriftPolicy
import com.example.internet_freiheit.domain.model.RewardPolicy
import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.repository.ClockIntegrityRepository
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.domain.repository.ProtectionStatusRepository
import com.example.internet_freiheit.domain.repository.RewardRepository
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.domain.repository.TaskRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.time.today
import com.example.internet_freiheit.domain.usecase.MaintainQuickModeTimersUseCase
import com.example.internet_freiheit.ui.common.durationText
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/** Periodic integrity checks shared by the guard services, the watchdog and system receivers. */
@Singleton
class GuardHousekeeping @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val stateStore: GuardStateStore,
    private val clock: ClockSource,
    private val tamperLog: TamperLogRepository,
    private val maintainQuickModeTimers: MaintainQuickModeTimersUseCase,
    private val protectionStatus: ProtectionStatusRepository,
    private val tasks: TaskRepository,
    private val rewards: RewardRepository,
    private val clockIntegrity: ClockIntegrityRepository,
    private val session: ParentSessionRepository,
) {
    private val mutex = Mutex()
    private var hasRecordedHeartbeatInProcess = false

    /**
     * Records that the guard is alive. Detects interruptions of the guard (uptime excludes deep sleep,
     * so a sleeping device is no interruption) and jumps of the system clock.
     *
     * A clock set by hand (automatic time off, no parent present) locks the apps until a parent
     * confirms the time, also when moved in small steps (see [ClockDriftPolicy]). A time zone set by
     * hand locks as well; an automatic time zone change, e.g. on holiday, only gets logged.
     */
    suspend fun heartbeat() = mutex.withLock {
        heartbeatLocked()
    }

    /**
     * Regular maintenance pass of the running guard. Restarts the VPN within a minute if it was
     * disconnected (e.g. from the system's VPN settings or notification).
     */
    suspend fun runTick() = mutex.withLock {
        runTickLocked()
    }

    /** [runTick] plus pruning old history and re-applying the VPN policy; runs at start, after boot and from the watchdog. */
    suspend fun runFullMaintenance() = mutex.withLock {
        runFullMaintenanceLocked()
    }

    /** Records a boot broadcast (detecting skipped/unguarded boots) and runs full maintenance. */
    suspend fun onBootCompleted() = mutex.withLock {
        recordBootLocked(fromBootBroadcast = true)
        runFullMaintenanceLocked()
    }

    /** Flushes a pending device-admin disable-requested event persisted by the receiver. */
    suspend fun flushPendingDeviceAdminDisableRequest() = mutex.withLock {
        flushPendingDeviceAdminDisableRequestLocked()
    }

    private suspend fun heartbeatLocked() {
        val uptime = SystemClock.uptimeMillis()
        val elapsed = clock.elapsedRealtime()
        val bootCount = clock.bootCount()
        val wallOffset = clock.currentTimeMillis() - elapsed
        val last = stateStore.readHeartbeat()
        if (last != null && bootCount >= 0 && last.bootCount >= 0 && last.bootCount == bootCount && uptime >= last.uptimeMillis) {
            val gap = uptime - last.uptimeMillis
            val jump = wallOffset - last.wallClockOffsetMillis
            if (gap > GUARD_GAP_THRESHOLD_MILLIS && isAppStopAttempt(elapsed, jump)) {
                tamperLog.log(TamperEventType.APP_STOP_ATTEMPT, context.resources.durationText(gap))
            }
            if (abs(jump) > TIME_JUMP_THRESHOLD_MILLIS) {
                tamperLog.log(TamperEventType.SYSTEM_TIME_CHANGED, (if (jump > 0) "+" else "−") + context.resources.durationText(abs(jump)))
            }
        }
        val parentPresent = session.isUnlocked.value || session.hasSettingsAccess()
        val validatedNetwork = hasValidatedNetwork()
        val previousReference = stateStore.readClockReference()
        val trusted = parentPresent || (!clockIntegrity.clockChanged.value && isAutoTimeEnabled() && validatedNetwork)
        val drift = ClockDriftPolicy.check(
            reference = previousReference,
            wallMillis = wallOffset + elapsed,
            elapsedRealtime = elapsed,
            bootCount = bootCount,
            trusted = trusted,
        )
        stateStore.writeClockReference(drift.reference)
        if (drift.manualChange) {
            if (!clockIntegrity.clockChanged.value && stateStore.readPreTamperClockReference() == null && previousReference != null) {
                stateStore.writePreTamperClockReference(previousReference)
            }
            clockIntegrity.markChanged()
        }

        val zone = ZoneId.systemDefault().id
        val lastZone = stateStore.lastTimeZoneId
        if (lastZone != null && lastZone != zone) {
            tamperLog.log(TamperEventType.SYSTEM_TIME_CHANGED, "$lastZone → $zone")
            if (!isAutoTimeZoneEnabled() && !parentPresent) {
                if (!clockIntegrity.clockChanged.value && stateStore.readPreTamperClockReference() == null && previousReference != null) {
                    stateStore.writePreTamperClockReference(previousReference)
                }
                clockIntegrity.markChanged()
            }
        }
        stateStore.lastTimeZoneId = zone

        // Auto-clear only when automatic time + zone are on with a validated network AND the clock
        // offset actually returned near the pre-tamper reference from this boot; otherwise parents
        // must confirm and clear the lock manually.
        if (clockIntegrity.clockChanged.value) {
            val preTamperRef = stateStore.readPreTamperClockReference()
            if (isAutoTimeEnabled() &&
                isAutoTimeZoneEnabled() &&
                validatedNetwork &&
                ClockDriftPolicy.isWithinThreshold(preTamperRef, wallOffset, bootCount)
            ) {
                clockIntegrity.clear()
                stateStore.writePreTamperClockReference(null)
                stateStore.writeClockReference(ClockDriftPolicy.Reference(wallOffset, bootCount, elapsed))
            }
        } else if (stateStore.readPreTamperClockReference() != null) {
            stateStore.writePreTamperClockReference(null)
        }
        stateStore.writeHeartbeat(GuardStateStore.Heartbeat(uptime, bootCount, wallOffset))
        hasRecordedHeartbeatInProcess = true
    }

    private suspend fun runTickLocked() {
        recordBootLocked(fromBootBroadcast = false)
        heartbeatLocked()
        maintainQuickModeTimers()
        checkAccessibilityService()
        flushPendingDeviceAdminDisableRequestLocked()
        if (stateStore.protectedDataResetLogPending) {
            tamperLog.log(TamperEventType.PROTECTED_DATA_RESET)
            stateStore.protectedDataResetLogPending = false
        }
        if (stateStore.guardStateResetLogPending) {
            tamperLog.log(TamperEventType.GUARD_STATE_RESET)
            stateStore.guardStateResetLogPending = false
        }
        if (!InternetBlockerVpnService.isTunnelUp && !InternetBlockerVpnService.isUnrestrictedIdle) {
            InternetBlockerVpnService.reconcile(context)
        }
    }

    private suspend fun runFullMaintenanceLocked() {
        runTickLocked()
        val today = clock.today()
        val cutoff = today.minusDays(RewardPolicy.HISTORY_DAYS)
        tasks.deleteHistoryBefore(cutoff = cutoff, today = today)
        rewards.compactBefore(cutoff.toEpochDay())
        InternetBlockerVpnService.reconcile(context)
    }

    private suspend fun recordBootLocked(fromBootBroadcast: Boolean) {
        val bootCount = clock.bootCount()
        val elapsed = clock.elapsedRealtime()
        val lastLogged = stateStore.lastLoggedBootCount
        if (bootCount >= 0) {
            if (lastLogged >= 0 && bootCount > lastLogged + 1) {
                val skipped = bootCount - lastLogged - 1
                tamperLog.log(
                    TamperEventType.UNGUARDED_BOOT_DETECTED,
                    if (skipped > 1) "$skipped×" else null,
                )
            }
            if (bootCount != lastLogged) {
                stateStore.lastLoggedBootCount = bootCount
                if (fromBootBroadcast || lastLogged >= 0) {
                    tamperLog.log(TamperEventType.DEVICE_REBOOT)
                }
            }
        } else if (fromBootBroadcast && elapsed < MAX_BOOT_BROADCAST_ELAPSED_MILLIS) {
            tamperLog.log(TamperEventType.DEVICE_REBOOT)
        }
    }

    private suspend fun flushPendingDeviceAdminDisableRequestLocked() {
        if (stateStore.deviceAdminDisableRequestedPending) {
            tamperLog.log(TamperEventType.DEVICE_ADMIN_DISABLE_REQUESTED)
            stateStore.deviceAdminDisableRequestedPending = false
        }
    }

    private fun hasValidatedNetwork(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val active = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun isAutoTimeEnabled(): Boolean =
        Settings.Global.getInt(context.contentResolver, Settings.Global.AUTO_TIME, 1) == 1

    private fun isAutoTimeZoneEnabled(): Boolean =
        Settings.Global.getInt(context.contentResolver, Settings.Global.AUTO_TIME_ZONE, 1) == 1

    private suspend fun checkAccessibilityService() {
        val enabled = protectionStatus.currentStatus().accessibilityServiceEnabled
        if (stateStore.accessibilityWasEnabled && !enabled) {
            tamperLog.log(TamperEventType.ACCESSIBILITY_SERVICE_DISABLED)
        }
        stateStore.accessibilityWasEnabled = enabled
    }

    /**
     * Distinguishes real process kills/force-stops from simple Doze delays inside the same running
     * process. Only a fresh process start after a heartbeat gap can be a stop attempt, and when the
     * system provides exit reasons we confirm it was not a benign crash, update, or low-memory kill.
     */
    private fun isAppStopAttempt(elapsedMillis: Long, wallClockJumpMillis: Long): Boolean {
        if (hasRecordedHeartbeatInProcess) return false
        val currentPid = Process.myPid()
        val exits = runCatching {
            context.getSystemService(ActivityManager::class.java)
                ?.getHistoricalProcessExitReasons(context.packageName, 0, MAX_EXIT_REASONS)
        }.getOrNull().orEmpty()
        val bootStartWall = clock.currentTimeMillis() - elapsedMillis
        val wallClockReliable = abs(wallClockJumpMillis) <= TIME_JUMP_THRESHOLD_MILLIS
        val lastExit = exits.firstOrNull { exit ->
            exit.pid != currentPid &&
                (!wallClockReliable || exit.timestamp >= bootStartWall - EXIT_TIMESTAMP_SKEW_MILLIS)
        } ?: return true
        if (lastExit.reason in STOP_ATTEMPT_EXIT_REASONS) return true
        if (isBenignExitReason(lastExit.reason)) return false
        return true
    }

    private fun isBenignExitReason(reason: Int): Boolean = when (reason) {
        ApplicationExitInfo.REASON_EXIT_SELF,
        ApplicationExitInfo.REASON_LOW_MEMORY,
        ApplicationExitInfo.REASON_CRASH,
        ApplicationExitInfo.REASON_CRASH_NATIVE,
        ApplicationExitInfo.REASON_ANR,
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
        ApplicationExitInfo.REASON_DEPENDENCY_DIED,
        -> true
        else -> (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && reason == ApplicationExitInfo.REASON_FREEZER) ||
            (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                    (reason == ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE || reason == ApplicationExitInfo.REASON_PACKAGE_UPDATED)
                )
    }

    private companion object {
        const val GUARD_GAP_THRESHOLD_MILLIS = 3 * 60_000L
        const val TIME_JUMP_THRESHOLD_MILLIS = 2 * 60_000L
        const val MAX_BOOT_BROADCAST_ELAPSED_MILLIS = 5 * 60_000L
        const val EXIT_TIMESTAMP_SKEW_MILLIS = 60_000L
        const val MAX_EXIT_REASONS = 5
        val STOP_ATTEMPT_EXIT_REASONS = setOf(
            ApplicationExitInfo.REASON_USER_REQUESTED,
            ApplicationExitInfo.REASON_USER_STOPPED,
            ApplicationExitInfo.REASON_SIGNALED,
            // Android kills the app when one of its permissions is revoked, e.g. in the settings.
            ApplicationExitInfo.REASON_PERMISSION_CHANGE,
        )
    }
}
