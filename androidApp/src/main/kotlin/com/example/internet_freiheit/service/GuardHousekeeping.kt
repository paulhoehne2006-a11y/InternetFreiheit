package com.example.internet_freiheit.service

import android.content.Context
import android.os.SystemClock
import com.example.internet_freiheit.data.system.GuardStateStore
import com.example.internet_freiheit.domain.model.RewardPolicy
import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.repository.ProtectionStatusRepository
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.domain.repository.TaskRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.time.today
import com.example.internet_freiheit.domain.usecase.MaintainQuickModeTimersUseCase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.example.internet_freiheit.ui.common.durationText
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
) {
    private val mutex = Mutex()

    /**
     * Records that the guard is alive. Detects interruptions of the guard (uptime excludes deep sleep,
     * so a sleeping device is no interruption) and jumps of the system clock.
     */
    suspend fun heartbeat() = mutex.withLock {
        val uptime = SystemClock.uptimeMillis()
        val elapsed = clock.elapsedRealtime()
        val bootCount = clock.bootCount()
        val wallOffset = clock.currentTimeMillis() - elapsed
        val last = stateStore.readHeartbeat()
        if (last != null && last.bootCount == bootCount && uptime >= last.uptimeMillis) {
            val gap = uptime - last.uptimeMillis
            if (gap > GUARD_GAP_THRESHOLD_MILLIS) {
                tamperLog.log(TamperEventType.APP_STOP_ATTEMPT, context.resources.durationText(gap))
            }
            val jump = wallOffset - last.wallClockOffsetMillis
            if (abs(jump) > TIME_JUMP_THRESHOLD_MILLIS) {
                tamperLog.log(TamperEventType.SYSTEM_TIME_CHANGED, (if (jump > 0) "+" else "−") + context.resources.durationText(abs(jump)))
            }
        }
        val zone = ZoneId.systemDefault().id
        val lastZone = stateStore.lastTimeZoneId
        if (lastZone != null && lastZone != zone) {
            tamperLog.log(TamperEventType.SYSTEM_TIME_CHANGED, "$lastZone → $zone")
        }
        stateStore.lastTimeZoneId = zone
        stateStore.writeHeartbeat(GuardStateStore.Heartbeat(uptime, bootCount, wallOffset))
    }

    /** Regular maintenance pass of the running guard. */
    suspend fun runTick() {
        heartbeat()
        maintainQuickModeTimers()
        checkAccessibilityService()
    }

    /**
     * [runTick] plus restarting the VPN if it was stopped. Rule changes already update the VPN
     * directly, so this only runs at start, after boot and from the 15-minute watchdog.
     */
    suspend fun runFullMaintenance() {
        runTick()
        val today = clock.today()
        tasks.deleteHistoryBefore(cutoff = today.minusDays(RewardPolicy.HISTORY_DAYS), today = today)
        InternetBlockerVpnService.reconcile(context)
    }

    private suspend fun checkAccessibilityService() {
        val enabled = protectionStatus.currentStatus().accessibilityServiceEnabled
        if (stateStore.accessibilityWasEnabled && !enabled) {
            tamperLog.log(TamperEventType.ACCESSIBILITY_SERVICE_DISABLED)
        }
        stateStore.accessibilityWasEnabled = enabled
    }

    private companion object {
        const val GUARD_GAP_THRESHOLD_MILLIS = 3 * 60_000L
        const val TIME_JUMP_THRESHOLD_MILLIS = 2 * 60_000L
    }
}
