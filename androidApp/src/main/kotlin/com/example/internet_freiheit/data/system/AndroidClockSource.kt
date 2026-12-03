package com.example.internet_freiheit.data.system

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.example.internet_freiheit.domain.time.ClockSource
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidClockSource @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : ClockSource {
    override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()

    override fun currentTimeMillis(): Long = System.currentTimeMillis()

    override fun bootCount(): Int =
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, UNKNOWN_BOOT_COUNT)

    private companion object {
        const val UNKNOWN_BOOT_COUNT = -1
    }
}
