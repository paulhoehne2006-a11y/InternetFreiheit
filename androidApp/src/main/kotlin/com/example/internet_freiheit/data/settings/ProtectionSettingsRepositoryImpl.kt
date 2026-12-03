package com.example.internet_freiheit.data.settings

import androidx.datastore.core.DataStore
import com.example.internet_freiheit.domain.model.ProtectionSettings
import com.example.internet_freiheit.domain.repository.ProtectionSettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProtectionSettingsRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<StoredProtectionSettings>,
) : ProtectionSettingsRepository {

    override val settings: Flow<ProtectionSettings> =
        dataStore.data.map { it.toDomain() }.distinctUntilChanged()

    override suspend fun update(transform: (ProtectionSettings) -> ProtectionSettings) {
        dataStore.updateData { stored -> StoredProtectionSettings.fromDomain(transform(stored.toDomain())) }
    }
}
