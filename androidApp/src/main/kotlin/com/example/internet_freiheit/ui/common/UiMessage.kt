package com.example.internet_freiheit.ui.common

import androidx.annotation.StringRes
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalResources
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

/**
 * A short confirmation or error shown as snackbar, optionally with an action such as "Undo".
 * Kept as data in the ViewModel, so it survives configuration changes until it was shown.
 */
data class UiMessage(
    val id: Long,
    @param:StringRes val textRes: Int,
    val args: List<Any> = emptyList(),
    @param:StringRes val actionRes: Int? = null,
    val onAction: (() -> Unit)? = null,
)

/** The one message waiting to be shown; a new one replaces an older one that was not shown yet. */
class UiMessageQueue {
    private val ids = AtomicLong()
    private val _current = MutableStateFlow<UiMessage?>(null)
    val current: StateFlow<UiMessage?> = _current.asStateFlow()

    fun show(@StringRes textRes: Int, vararg args: Any, @StringRes actionRes: Int? = null, onAction: (() -> Unit)? = null) {
        _current.value = UiMessage(ids.incrementAndGet(), textRes, args.toList(), actionRes, onAction)
    }

    fun shown(id: Long) {
        _current.update { if (it?.id == id) null else it }
    }
}

/**
 * Shows [message] in [hostState] once and reports it as shown.
 *
 * The message is reported as shown as soon as it is taken over for display, not after the snackbar went away:
 * leaving the screen (e.g. a tab switch) cancels this effect, and a message reported only afterwards would stay
 * in the queue and pop up as a ghost snackbar when the screen returns. Messages arriving while a snackbar is
 * visible are shown afterwards (the newest one wins).
 */
@Composable
fun UiMessageEffect(message: UiMessage?, hostState: SnackbarHostState, onShown: (Long) -> Unit) {
    val resources = LocalResources.current
    val latestMessage by rememberUpdatedState(message)
    val latestOnShown by rememberUpdatedState(onShown)
    val latestResources by rememberUpdatedState(resources)
    LaunchedEffect(hostState) {
        snapshotFlow { latestMessage }
            .filterNotNull()
            .collect { current ->
                latestOnShown(current.id)
                val res = latestResources
                val result = hostState.showSnackbar(
                    message = res.getString(current.textRes, *current.args.toTypedArray()),
                    actionLabel = current.actionRes?.let(res::getString),
                    duration = if (current.onAction != null) SnackbarDuration.Long else SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) current.onAction?.invoke()
            }
    }
}
