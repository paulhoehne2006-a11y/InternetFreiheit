package com.example.internet_freiheit.domain.model

/**
 * An app installed on the device.
 *
 * @property isEssential never blocked (launcher, phone/emergency, keyboard, system UI, this app).
 * @property isDefaultWhitelisted suggested "always allowed" app (phone, contacts, SMS, camera, clock).
 */
data class InstalledApp(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean,
    val inferredCategory: AppCategory,
    val isEssential: Boolean,
    val isDefaultWhitelisted: Boolean,
)
