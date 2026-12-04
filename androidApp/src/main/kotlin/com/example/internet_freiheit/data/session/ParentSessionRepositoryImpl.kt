package com.example.internet_freiheit.data.session

import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.domain.time.ClockSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ParentSessionRepositoryImpl @Inject constructor(
    private val clock: ClockSource,
) : ParentSessionRepository {

    private val _isUnlocked = MutableStateFlow(false)
    override val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    @Volatile
    private var leaveAllowedUntil: Long = NONE

    @Volatile
    private var settingsAccessUntil: Long = NONE

    private val appAllowances = ConcurrentHashMap<String, Long>()

    override fun unlock() {
        _isUnlocked.value = true
    }

    override fun lock() {
        leaveAllowedUntil = NONE
        settingsAccessUntil = NONE
        _isUnlocked.value = false
    }

    override fun allowLeavingApp(durationMillis: Long) {
        leaveAllowedUntil = clock.elapsedRealtime() + durationMillis
    }

    override fun onAppLeft() {
        if (clock.elapsedRealtime() > leaveAllowedUntil) lock()
    }

    override fun grantSettingsAccess(durationMillis: Long) {
        settingsAccessUntil = clock.elapsedRealtime() + durationMillis
    }

    override fun revokeSettingsAccess() {
        settingsAccessUntil = NONE
    }

    override fun hasSettingsAccess(): Boolean = clock.elapsedRealtime() <= settingsAccessUntil

    override fun grantAppAllowance(packageName: String, durationMillis: Long) {
        if (durationMillis <= 0L) return
        val proposedEndsAt = clock.elapsedRealtime() + durationMillis
        appAllowances.merge(packageName, proposedEndsAt) { existingEndsAt, proposed ->
            maxOf(existingEndsAt, proposed)
        }
    }

    override fun endAppAllowances() {
        appAllowances.clear()
    }

    override fun appAllowanceRemainingMillis(packageName: String): Long {
        val until = appAllowances[packageName] ?: return 0L
        val remaining = until - clock.elapsedRealtime()
        if (remaining > 0L) return remaining
        appAllowances.remove(packageName, until)
        return 0L
    }

    private val _deviceAllowanceEndsAt = MutableStateFlow<Long?>(null)
    override val deviceAllowanceEndsAt: StateFlow<Long?> = _deviceAllowanceEndsAt.asStateFlow()

    override fun grantDeviceAllowance(durationMillis: Long) {
        if (durationMillis <= 0L) return
        val proposedEndsAt = clock.elapsedRealtime() + durationMillis
        _deviceAllowanceEndsAt.update { existingEndsAt ->
            if (existingEndsAt != null) maxOf(existingEndsAt, proposedEndsAt) else proposedEndsAt
        }
    }

    override fun endDeviceAllowance() {
        _deviceAllowanceEndsAt.value = null
    }

    override fun deviceAllowanceRemainingMillis(): Long {
        val endsAt = _deviceAllowanceEndsAt.value ?: return 0L
        val remaining = endsAt - clock.elapsedRealtime()
        if (remaining > 0L) return remaining
        _deviceAllowanceEndsAt.compareAndSet(endsAt, null)
        return 0L
    }

    private companion object {
        const val NONE = Long.MIN_VALUE
    }
}
