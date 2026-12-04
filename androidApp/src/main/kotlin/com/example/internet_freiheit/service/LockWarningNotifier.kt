package com.example.internet_freiheit.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.example.internet_freiheit.MainActivity
import android.content.Intent
import android.app.PendingIntent
import androidx.core.app.NotificationCompat
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.BlockReason
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Tells the child a few minutes in advance that the app in front is about to be locked. */
@Singleton
class LockWarningNotifier @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private var channelCreated = false

    fun warn(appLabel: String, minutesLeft: Int, reason: BlockReason, timeoutMillis: Long) {
        val manager = manager ?: return
        if (!manager.areNotificationsEnabled()) return
        ensureChannel(manager)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(context.resources.getQuantityString(R.plurals.lock_warning_title, minutesLeft, appLabel, minutesLeft))
            .setContentText(reasonText(reason))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setTimeoutAfter(timeoutMillis)
            // Opens the child's overview: tasks, rewards and what stays open.
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }

    fun cancel() {
        manager?.cancel(NOTIFICATION_ID)
    }

    private fun reasonText(reason: BlockReason): String = context.getString(
        when (reason) {
            is BlockReason.DailyLimitReached, is BlockReason.CategoryLimitReached -> R.string.lock_warning_reason_limit
            is BlockReason.OutsideTimeWindow, BlockReason.NotAllowedToday -> R.string.lock_warning_reason_window
            is BlockReason.Bedtime -> R.string.lock_warning_reason_bedtime
            is BlockReason.ScreenBreak -> R.string.lock_warning_reason_break
            is BlockReason.LearningMode, is BlockReason.Punishment, is BlockReason.TasksOpen, BlockReason.AppBlocked,
            BlockReason.ClockChanged ->
                R.string.lock_warning_reason_other
        },
    )

    private fun ensureChannel(manager: NotificationManager) {
        if (channelCreated) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.lock_warning_channel),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply { description = context.getString(R.string.lock_warning_channel_description) }
        manager.createNotificationChannel(channel)
        channelCreated = true
    }

    private companion object {
        const val CHANNEL_ID = "lock_warning"
        const val NOTIFICATION_ID = 1002
    }
}
