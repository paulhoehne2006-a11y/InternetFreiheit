package com.example.internet_freiheit.domain.repository

import com.example.internet_freiheit.domain.model.RemoteConfig
import com.example.internet_freiheit.domain.model.RemoteControlPolicy
import com.example.internet_freiheit.domain.model.RemoteParseResult
import kotlinx.coroutines.flow.Flow

/** Pairing with the parent's phone and replay protection of remote commands. */
interface RemoteControlRepository {
    /** null while remote control is off. */
    fun observeConfig(): Flow<RemoteConfig?>

    /** Creates a new topic and secret on the default server; an earlier pairing stops working. */
    suspend fun enable(): RemoteConfig = enable(RemoteControlPolicy.SERVER)

    /** Creates a new topic and secret on [serverUrl]; an earlier pairing stops working. */
    suspend fun enable(serverUrl: String): RemoteConfig = enable()

    /** Updates the HTTPS ntfy server URL of an active pairing; returns null if invalid or disabled. */
    suspend fun updateServerUrl(serverUrl: String): RemoteConfig? = null

    suspend fun disable()

    /** Checks [payload] and, if valid, records it so it cannot be used again. */
    suspend fun verify(payload: String, nowEpochSeconds: Long): RemoteParseResult

    suspend fun lastMessageId(): String?

    suspend fun setLastMessageId(id: String)
}
