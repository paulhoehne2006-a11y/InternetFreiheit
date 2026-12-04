package com.example.internet_freiheit.ui.common

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.staticCompositionLocalOf

/** Snackbar host of the surrounding screen, so tabs can report results without their own scaffold. */
val LocalSnackbarHostState = staticCompositionLocalOf { SnackbarHostState() }
