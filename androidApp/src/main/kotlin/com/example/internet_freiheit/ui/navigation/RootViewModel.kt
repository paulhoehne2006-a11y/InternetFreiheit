package com.example.internet_freiheit.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.domain.repository.ProtectionSettingsRepository
import com.example.internet_freiheit.domain.usecase.ObservePinConfiguredUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class RootViewModel @Inject constructor(
    observePinConfigured: ObservePinConfiguredUseCase,
    settings: ProtectionSettingsRepository,
    private val session: ParentSessionRepository,
) : ViewModel() {

    val isParentUnlocked: StateFlow<Boolean> = session.isUnlocked

    val isPinConfigured: StateFlow<Boolean> =
        observePinConfigured().stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val isSetupCompleted: StateFlow<Boolean> =
        settings.settings.map { it.setupCompleted }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Start destination, resolved once per activity lifetime; null while loading. */
    val startRoute: StateFlow<AppRoute?> = flow {
        val pinConfigured = observePinConfigured().first()
        val setupCompleted = settings.settings.first().setupCompleted
        emit(
            when {
                !pinConfigured -> AppRoute.Setup
                session.isUnlocked.value -> parentHome(setupCompleted)
                else -> AppRoute.ChildHome
            },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Where an unlocked parent lands: the assistant until it was finished once. */
    fun parentHome(setupCompleted: Boolean = isSetupCompleted.value): AppRoute =
        if (setupCompleted) AppRoute.ParentArea else AppRoute.Setup

    fun lock() = session.lock()
}
