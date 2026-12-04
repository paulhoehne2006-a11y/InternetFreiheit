package com.example.internet_freiheit.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.internet_freiheit.MainActivity
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.engine.QuickModeEvaluator
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.repository.QuickModeRepository
import com.example.internet_freiheit.domain.repository.UsageRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.time.evaluationTime
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Persistent guard with an ongoing notification. Runs housekeeping once a minute and, only while
 * the accessibility service is disconnected and the screen is on, enforces rules as a fallback
 * through usage events.
 */
@AndroidEntryPoint
class GuardForegroundService : Service() {

    @Inject
    lateinit var housekeeping: GuardHousekeeping

    @Inject
    lateinit var usageRepository: UsageRepository

    @Inject
    lateinit var quickModes: QuickModeRepository

    @Inject
    lateinit var clock: ClockSource

    @Inject
    lateinit var blockOverlay: BlockOverlayManager

    @Inject
    lateinit var screenState: ScreenStateMonitor

    @Inject
    lateinit var remoteControl: RemoteControlClient

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Uncaught coroutine exception in guard service", throwable)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + exceptionHandler)
    private var loopStarted = false
    private var lastNotificationText: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        remoteControl.start()
        createChannel()
        val notification = buildNotification(getString(R.string.guard_notification_text_default))
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!loopStarted) {
            loopStarted = true
            scope.launch { housekeepingLoop() }
            scope.launch { fallbackLoop() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        remoteControl.stop()
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun housekeepingLoop() {
        while (currentCoroutineContext().isActive) {
            runCatching { housekeeping.runTick() }.onFailure { Log.w(TAG, "Housekeeping failed", it) }
            runCatching { updateNotification() }.onFailure { Log.w(TAG, "Notification update failed", it) }
            delay(HOUSEKEEPING_INTERVAL_MILLIS)
        }
    }

    /** Polls the foreground app only while the accessibility guard is missing and the device is unlocked. */
    private suspend fun fallbackLoop() {
        combine(blockOverlay.accessibilityConnected, screenState.unlockedAndInteractive) { connected, unlocked ->
            !connected && unlocked
        }
            .distinctUntilChanged()
            .collectLatest { active ->
                if (!active) return@collectLatest
                while (true) {
                    runCatching { fallbackEnforcement() }.onFailure { Log.w(TAG, "Fallback enforcement failed", it) }
                    delay(FALLBACK_TICK_MILLIS)
                }
            }
    }

    /** Needs usage access, overlay permission and an unlocked screen so we never cover the keyguard. */
    private suspend fun fallbackEnforcement() {
        if (screenState.isKeyguardLocked()) return
        if (!usageRepository.hasUsageAccess() || !Settings.canDrawOverlays(this)) return
        val packageName = usageRepository.currentForegroundPackage() ?: return
        blockOverlay.onActivityForeground(packageName)
    }

    private suspend fun updateNotification() {
        val active = QuickModeEvaluator.activeModes(quickModes.observeStates().first(), clock.evaluationTime())
        val text = when {
            QuickMode.PUNISHMENT in active -> getString(R.string.guard_notification_text_punishment)
            QuickMode.BEDTIME in active -> getString(R.string.guard_notification_text_bedtime)
            QuickMode.LEARNING in active -> getString(R.string.guard_notification_text_learning)
            else -> getString(R.string.guard_notification_text_default)
        }
        if (text == lastNotificationText) return
        lastNotificationText = text
        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.guard_notification_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.guard_notification_channel_description)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(getString(R.string.guard_notification_title))
            .setContentText(text)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val TAG = "GuardForegroundService"
        private const val CHANNEL_ID = "guard"
        private const val NOTIFICATION_ID = 1001
        private const val HOUSEKEEPING_INTERVAL_MILLIS = 60_000L
        private const val FALLBACK_TICK_MILLIS = 3_000L

        /** Starts the guard; returns false if the system does not allow it right now. */
        fun start(context: Context): Boolean = try {
            ContextCompat.startForegroundService(context, Intent(context, GuardForegroundService::class.java))
            true
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Guard service could not be started", e)
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "Guard service could not be started", e)
            false
        }
    }
}
