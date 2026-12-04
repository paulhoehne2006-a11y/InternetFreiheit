package com.example.internet_freiheit.domain.engine

import com.example.internet_freiheit.domain.model.AppRule
import com.example.internet_freiheit.domain.model.InternetPolicy

object InternetPolicyEngine {

    /**
     * Network access follows only what the parent sees in the app: the global switch and each
     * app's own internet switch. Quick modes block apps from being opened but never silently change
     * network access. Always-allowed apps are never cut off.
     *
     * @param rules effective rules of all known apps.
     * @param essentialPackages essential system apps; like always-allowed apps they keep their network.
     */
    fun compute(
        blockAllInternet: Boolean,
        rules: Collection<AppRule>,
        essentialPackages: Set<String> = emptySet(),
    ): InternetPolicy {
        val alwaysAllowed = rules.filter { it.alwaysAllowed }.mapTo(mutableSetOf()) { it.packageName }
        alwaysAllowed += essentialPackages
        if (blockAllInternet) return InternetPolicy.BlockAllExcept(alwaysAllowed)

        val blocked = rules
            .filter { rule -> rule.internetBlocked && !rule.alwaysAllowed && rule.packageName !in essentialPackages }
            .mapTo(mutableSetOf()) { it.packageName }
        return if (blocked.isEmpty()) InternetPolicy.Unrestricted else InternetPolicy.BlockOnly(blocked)
    }
}
