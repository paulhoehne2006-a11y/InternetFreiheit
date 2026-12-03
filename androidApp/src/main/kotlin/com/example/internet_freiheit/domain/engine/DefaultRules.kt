package com.example.internet_freiheit.domain.engine

import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.AppRule
import com.example.internet_freiheit.domain.model.InstalledApp

object DefaultRules {
    /** Rule used for an app the parent has not configured yet. */
    fun forApp(packageName: String, app: InstalledApp?, nowMillis: Long): AppRule =
        AppRule.default(packageName, app?.inferredCategory ?: AppCategory.OTHER, nowMillis)
            .copy(alwaysAllowed = app?.isDefaultWhitelisted == true)
}
