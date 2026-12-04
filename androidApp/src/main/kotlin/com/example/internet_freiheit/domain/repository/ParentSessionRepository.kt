package com.example.internet_freiheit.domain.repository

import kotlinx.coroutines.flow.StateFlow

/** In-memory parent authorizations. A process restart revokes everything. */
interface ParentSessionRepository {
    val isUnlocked: StateFlow<Boolean>

    fun unlock()

    fun lock()

    /** Keeps the parent session open while the parent visits system screens launched from the app. */
    fun allowLeavingApp(durationMillis: Long)

    /** Called when the parent area goes to the background; locks unless leaving was allowed. */
    fun onAppLeft()

    /** Lets the settings guard ignore protected system settings for [durationMillis]. */
    fun grantSettingsAccess(durationMillis: Long)

    fun revokeSettingsAccess()

    fun hasSettingsAccess(): Boolean

    /** Lets the child use [packageName] despite its rules for [durationMillis]. */
    fun grantAppAllowance(packageName: String, durationMillis: Long)

    /** Ends all active per-app temporary allowances. */
    fun endAppAllowances()

    /** Remaining allowance time for [packageName]; 0 if there is none. */
    fun appAllowanceRemainingMillis(packageName: String): Long

    /** elapsedRealtime at which the device-wide special allowance ends; null while none is active. */
    val deviceAllowanceEndsAt: StateFlow<Long?>

    /** Pauses all app and internet locks for [durationMillis]; protected settings stay guarded. */
    fun grantDeviceAllowance(durationMillis: Long)

    fun endDeviceAllowance()

    /** Remaining time of the device-wide special allowance; 0 if there is none. */
    fun deviceAllowanceRemainingMillis(): Long
}
