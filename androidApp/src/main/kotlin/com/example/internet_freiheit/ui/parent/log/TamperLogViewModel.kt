package com.example.internet_freiheit.ui.parent.log

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.domain.usecase.ObserveTamperLogUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import com.example.internet_freiheit.ui.common.WhileUiSubscribed
import javax.inject.Inject

data class TamperLogItemUi(
    val id: Long,
    val type: TamperEventType,
    val timestamp: String,
    val details: String?,
)

data class TamperLogUiState(
    val isLoading: Boolean = true,
    val entries: List<TamperLogItemUi> = emptyList(),
)

@HiltViewModel
class TamperLogViewModel @Inject constructor(
    observeTamperLog: ObserveTamperLogUseCase,
    private val repository: TamperLogRepository,
) : ViewModel() {

    private val formatter: DateTimeFormatter =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withZone(ZoneId.systemDefault())

    val uiState: StateFlow<TamperLogUiState> = observeTamperLog(LIMIT)
        .map { entries ->
            TamperLogUiState(
                isLoading = false,
                entries = entries.map { entry ->
                    TamperLogItemUi(
                        id = entry.id,
                        type = entry.type,
                        timestamp = formatter.format(Instant.ofEpochMilli(entry.wallClockMillis)),
                        details = entry.details,
                    )
                },
            )
        }
        .stateIn(viewModelScope, WhileUiSubscribed, TamperLogUiState())

    fun clear() {
        viewModelScope.launch { repository.clear() }
    }

    private companion object {
        const val LIMIT = 300
    }
}
