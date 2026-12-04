package com.example.internet_freiheit.domain.engine

import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.AppRule
import com.example.internet_freiheit.domain.model.InstalledApp

object DefaultRules {
    /**
     * Whether a tool app (phone, SMS, contacts, clock, camera) is "always allowed" before the parent
     * set anything. Distracting apps never are, even when they also register as such a tool
     * (Snapchat opens as camera, messengers as SMS app); only pre-installed apps count as camera.
     */
    fun suggestsAlwaysAllowed(category: AppCategory, isToolApp: Boolean, isPreinstalledCamera: Boolean): Boolean =
        (isToolApp || isPreinstalledCamera) && category !in AccessPolicyEngine.LEARNING_BLOCKED_CATEGORIES

    /** Rule used for an app the parent has not configured yet. */
    fun forApp(packageName: String, app: InstalledApp?, nowMillis: Long): AppRule =
        AppRule.default(packageName, app?.inferredCategory ?: AppCategory.OTHER, nowMillis)
            .copy(alwaysAllowed = app?.isDefaultWhitelisted == true)
}
