package com.example.internet_freiheit.domain.usecase

import com.example.internet_freiheit.domain.model.TamperLogEntry
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ObserveTamperLogUseCase @Inject constructor(
    private val repository: TamperLogRepository,
) {
    operator fun invoke(limit: Int): Flow<List<TamperLogEntry>> {
        require(limit > 0) { "limit must be > 0: $limit" }
        return repository.observeRecent(limit)
    }
}
