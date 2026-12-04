package com.example.internet_freiheit.ui.common

import androidx.annotation.StringRes
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalResources
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

/** Shows [message] in [hostState] once and reports it as shown. */
@Composable
fun UiMessageEffect(message: UiMessage?, hostState: SnackbarHostState, onShown: (Long) -> Unit) {
    val resources = LocalResources.current
    LaunchedEffect(message?.id) {
        val current = message ?: return@LaunchedEffect
        val text = resources.getString(current.textRes, *current.args.toTypedArray())
        val result = hostState.showSnackbar(
            message = text,
            actionLabel = current.actionRes?.let(resources::getString),
            duration = if (current.onAction != null) SnackbarDuration.Long else SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed) current.onAction?.invoke()
        onShown(current.id)
    }
}
