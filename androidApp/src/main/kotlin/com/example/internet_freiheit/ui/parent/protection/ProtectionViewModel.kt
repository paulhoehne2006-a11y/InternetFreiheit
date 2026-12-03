package com.example.internet_freiheit.ui.parent.protection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.internet_freiheit.domain.model.ProtectionStatus
import com.example.internet_freiheit.domain.repository.EnforcementController
import com.example.internet_freiheit.domain.repository.ProtectionStatusRepository
import com.example.internet_freiheit.domain.usecase.AllowSystemScreenVisitUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProtectionViewModel @Inject constructor(
    private val statusRepository: ProtectionStatusRepository,
    private val allowSystemScreenVisit: AllowSystemScreenVisitUseCase,
    private val enforcement: EnforcementController,
) : ViewModel() {

    private val _status = MutableStateFlow<ProtectionStatus?>(null)
    private var refreshJob: Job? = null
    val status: StateFlow<ProtectionStatus?> = _status.asStateFlow()

    fun refresh() {
        _status.value = statusRepository.currentStatus()
        enforcement.refresh()
        // The VPN service reports its lockdown state asynchronously after being (re)started.
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            delay(VPN_STATE_SETTLE_MILLIS)
            _status.value = statusRepository.currentStatus()
        }
    }

    fun onOpeningSystemScreen() = allowSystemScreenVisit()

    private companion object {
        const val VPN_STATE_SETTLE_MILLIS = 1_500L
    }
}
