package com.example.internet_freiheit.ui.auth.lock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class PinLockViewModel @Inject constructor(
    controllerFactory: PinUnlockControllerFactory,
) : ViewModel() {
    val controller: PinUnlockController = controllerFactory.create(viewModelScope)
}
