package com.example.internet_freiheit.ui.parent.remote

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.RemoteConfig
import com.example.internet_freiheit.domain.model.RemoteConnection
import com.example.internet_freiheit.domain.model.RemoteControlPolicy
import com.example.internet_freiheit.domain.repository.RemoteControlLink
import com.example.internet_freiheit.domain.usecase.DisableRemoteControlUseCase
import com.example.internet_freiheit.domain.usecase.EnableRemoteControlUseCase
import com.example.internet_freiheit.domain.usecase.ObserveRemoteConfigUseCase
import com.example.internet_freiheit.domain.usecase.UpdateRemoteServerUrlUseCase
import com.example.internet_freiheit.ui.common.WhileUiSubscribed
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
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
    private val updateRemoteServerUrl: UpdateRemoteServerUrlUseCase,
    private val disableRemote: DisableRemoteControlUseCase,
    private val link: RemoteControlLink,
) : ViewModel() {

    val config: StateFlow<RemoteConfig?> = observeConfig().stateIn(viewModelScope, WhileUiSubscribed, null)

    val connection: StateFlow<RemoteConnection> = link.connection

    private val _detailsOpen = MutableStateFlow(false)
    val detailsOpen: StateFlow<Boolean> = _detailsOpen.asStateFlow()

    private val _isPairing = MutableStateFlow(false)
    val isPairing: StateFlow<Boolean> = _isPairing.asStateFlow()

    private val _isSavingServer = MutableStateFlow(false)
    val isSavingServer: StateFlow<Boolean> = _isSavingServer.asStateFlow()

    private val _serverUrlError = MutableStateFlow<Int?>(null)
    val serverUrlError: StateFlow<Int?> = _serverUrlError.asStateFlow()

    private val _serverUrlSaved = MutableStateFlow(false)
    val serverUrlSaved: StateFlow<Boolean> = _serverUrlSaved.asStateFlow()

    /** Creates a new pairing (an earlier one stops working) and shows its data. */
    fun pair(rawServerUrl: String? = null) {
        if (_isPairing.value) return
        val targetServer = if (rawServerUrl == null) {
            config.value?.serverUrl ?: RemoteControlPolicy.SERVER
        } else {
            val normalized = RemoteControlPolicy.normalizeServerUrl(rawServerUrl)
            if (normalized == null) {
                _serverUrlSaved.value = false
                _serverUrlError.value = R.string.remote_server_url_invalid
                return
            }
            normalized
        }
        _isPairing.value = true
        _serverUrlError.value = null
        _serverUrlSaved.value = false
        viewModelScope.launch {
            try {
                enableRemote(targetServer)
                link.start()
                _detailsOpen.value = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Pairing remote control failed", e)
            } finally {
                _isPairing.value = false
            }
        }
    }

    /** Validates and updates the HTTPS ntfy server URL of the active pairing. */
    fun updateServerUrl(rawUrl: String) {
        if (_isSavingServer.value) return
        val normalized = RemoteControlPolicy.normalizeServerUrl(rawUrl)
        if (normalized == null) {
            _serverUrlSaved.value = false
            _serverUrlError.value = R.string.remote_server_url_invalid
            return
        }
        _isSavingServer.value = true
        _serverUrlError.value = null
        _serverUrlSaved.value = false
        viewModelScope.launch {
            try {
                val updated = updateRemoteServerUrl(normalized)
                if (updated != null) {
                    link.start()
                    _serverUrlSaved.value = true
                } else {
                    _serverUrlError.value = R.string.remote_server_url_invalid
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Updating remote server URL failed", e)
                _serverUrlError.value = R.string.action_failed_message
            } finally {
                _isSavingServer.value = false
            }
        }
    }

    fun clearServerUrlFeedback() {
        _serverUrlError.value = null
        _serverUrlSaved.value = false
    }

    fun disable() {
        if (_isPairing.value) return
        viewModelScope.launch {
            try {
                disableRemote()
                _detailsOpen.value = false
                clearServerUrlFeedback()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Disabling remote control failed", e)
            }
        }
    }

    fun showDetails() {
        link.start()
        clearServerUrlFeedback()
        _detailsOpen.value = true
    }

    fun closeDetails() {
        _detailsOpen.value = false
        clearServerUrlFeedback()
    }

    private companion object {
        const val TAG = "RemoteControl"
    }
}
