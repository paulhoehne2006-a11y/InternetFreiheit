package com.example.internet_freiheit.ui.common

import kotlinx.coroutines.flow.SharingStarted

/** Keeps UI flows alive across configuration changes, stops them shortly after the screen is gone. */
val WhileUiSubscribed: SharingStarted = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L)
