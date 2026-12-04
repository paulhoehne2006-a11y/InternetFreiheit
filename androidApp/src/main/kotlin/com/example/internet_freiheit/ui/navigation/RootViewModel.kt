package com.example.internet_freiheit.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.domain.repository.ProtectionSettingsRepository
import com.example.internet_freiheit.domain.usecase.ObservePinConfiguredUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Everything the root navigation needs from persisted state, plus the once-resolved start destination. */
data class RootState(
    val isPinConfigured: Boolean,
    val isSetupCompleted: Boolean,
    val startRoute: AppRoute,
)

@HiltViewModel
class RootViewModel @Inject constructor(
    observePinConfigured: ObservePinConfiguredUseCase,
    settings: ProtectionSettingsRepository,
    private val session: ParentSessionRepository,
) : ViewModel() {

    val isParentUnlocked: StateFlow<Boolean> = session.isUnlocked

    @Volatile
    private var resolvedStartRoute: AppRoute? = null

    /** PIN state, setup state and initial route from one source; null until both stores have emitted. */
    val rootState: StateFlow<RootState?> = combine(
        observePinConfigured(),
        settings.settings.map { it.setupCompleted },
    ) { pinConfigured, setupCompleted ->
        val start = resolvedStartRoute ?: resolveStartRoute(pinConfigured, setupCompleted).also {
            resolvedStartRoute = it
        }
        RootState(
            isPinConfigured = pinConfigured,
            isSetupCompleted = setupCompleted,
            startRoute = start,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private fun resolveStartRoute(pinConfigured: Boolean, setupCompleted: Boolean): AppRoute = when {
        !pinConfigured -> AppRoute.Setup
        session.isUnlocked.value -> parentHome(setupCompleted)
        else -> AppRoute.ChildHome
    }

    /** Where an unlocked parent lands: the assistant until it was finished once. */
    fun parentHome(setupCompleted: Boolean = rootState.value?.isSetupCompleted ?: false): AppRoute =
        if (setupCompleted) AppRoute.ParentArea else AppRoute.Setup

    fun lock() = session.lock()
}
