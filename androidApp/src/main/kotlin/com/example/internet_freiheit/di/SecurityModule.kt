package com.example.internet_freiheit.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import com.example.internet_freiheit.data.security.EncryptedJsonSerializer
import com.example.internet_freiheit.data.security.KeystoreCipher
import com.example.internet_freiheit.data.security.SecurityState
import com.example.internet_freiheit.data.settings.StoredProtectionSettings
import com.example.internet_freiheit.data.system.GuardStateStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SecurityModule {
    private const val SECURITY_STATE_FILE = "security_state.enc"
    private const val PROTECTION_SETTINGS_FILE = "protection_settings.enc"

    @Provides
    @Singleton
    fun provideSecurityStateDataStore(
        @ApplicationContext context: Context,
        cipher: KeystoreCipher,
        guardState: GuardStateStore,
    ): DataStore<SecurityState> = DataStoreFactory.create(
        serializer = EncryptedJsonSerializer(cipher, SecurityState.serializer(), SecurityState()),
        // Unreadable data (e.g. a lost Keystore key) cannot be recovered; reset it, but never silently.
        corruptionHandler = ReplaceFileCorruptionHandler {
            guardState.markProtectedDataReset()
            SecurityState()
        },
        produceFile = { context.dataStoreFile(SECURITY_STATE_FILE) },
    )

    @Provides
    @Singleton
    fun provideProtectionSettingsDataStore(
        @ApplicationContext context: Context,
        cipher: KeystoreCipher,
        guardState: GuardStateStore,
    ): DataStore<StoredProtectionSettings> = DataStoreFactory.create(
        serializer = EncryptedJsonSerializer(cipher, StoredProtectionSettings.serializer(), StoredProtectionSettings()),
        corruptionHandler = ReplaceFileCorruptionHandler {
            guardState.markProtectedDataReset()
            StoredProtectionSettings()
        },
        produceFile = { context.dataStoreFile(PROTECTION_SETTINGS_FILE) },
    )
}
