package com.example.internet_freiheit.ui.parent.remote

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.internet_freiheit.domain.model.RemoteConfig
import com.example.internet_freiheit.domain.model.RemoteConnection
import com.example.internet_freiheit.domain.repository.RemoteControlLink
import com.example.internet_freiheit.domain.usecase.DisableRemoteControlUseCase
import com.example.internet_freiheit.domain.usecase.EnableRemoteControlUseCase
import com.example.internet_freiheit.domain.usecase.ObserveRemoteConfigUseCase
import com.example.internet_freiheit.ui.common.WhileUiSubscribed
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Pairing with the parent's iPhone; used in the setup assistant and on the protection tab. */
@HiltViewModel
class RemoteControlViewModel @Inject constructor(
    observeConfig: ObserveRemoteConfigUseCase,
    private val enableRemote: EnableRemoteControlUseCase,
    private val disableRemote: DisableRemoteControlUseCase,
    private val link: RemoteControlLink,
) : ViewModel() {

    val config: StateFlow<RemoteConfig?> = observeConfig().stateIn(viewModelScope, WhileUiSubscribed, null)

    val connection: StateFlow<RemoteConnection> = link.connection

    private val _detailsOpen = MutableStateFlow(false)
    val detailsOpen: StateFlow<Boolean> = _detailsOpen.asStateFlow()

    /** Creates a new pairing (an earlier one stops working) and shows its data. */
    fun pair() {
        viewModelScope.launch {
            enableRemote()
            link.start()
            _detailsOpen.value = true
        }
    }

    fun disable() {
        viewModelScope.launch { disableRemote() }
    }

    fun showDetails() {
        link.start()
        _detailsOpen.value = true
    }

    fun closeDetails() {
        _detailsOpen.value = false
    }
}
