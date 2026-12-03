package com.example.internet_freiheit.ui.navigation

import kotlinx.serialization.Serializable

enum class PinSetupMode { INITIAL, RESET, CHANGE }

@Serializable
sealed interface AppRoute {
    /** [mode] holds a [PinSetupMode] name. */
    @Serializable
    data class PinSetup(val mode: String = PinSetupMode.INITIAL.name) : AppRoute {
        val setupMode: PinSetupMode
            get() = PinSetupMode.valueOf(mode)

        companion object {
            fun of(mode: PinSetupMode) = PinSetup(mode.name)
        }
    }

    /** First-run assistant: welcome, PIN (via [PinSetup]) and permissions. */
    @Serializable
    data object Setup : AppRoute

    /** Start screen for the child; the parent area is reached through [PinLock]. */
    @Serializable
    data object ChildHome : AppRoute

    @Serializable
    data object PinLock : AppRoute

    @Serializable
    data object ParentArea : AppRoute

    @Serializable
    data class AppDetail(val packageName: String) : AppRoute
}
