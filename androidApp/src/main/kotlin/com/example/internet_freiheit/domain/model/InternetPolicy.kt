package com.example.internet_freiheit.domain.model

/** How the local VPN sinkhole has to route traffic. */
sealed interface InternetPolicy {
    data object Unrestricted : InternetPolicy

    /** Every app loses network access except [allowedPackages]. */
    data class BlockAllExcept(val allowedPackages: Set<String>) : InternetPolicy

    /** Only [blockedPackages] lose network access. */
    data class BlockOnly(val blockedPackages: Set<String>) : InternetPolicy
}
