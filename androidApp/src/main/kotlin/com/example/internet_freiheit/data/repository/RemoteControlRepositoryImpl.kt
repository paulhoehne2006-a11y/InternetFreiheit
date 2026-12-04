package com.example.internet_freiheit.data.repository

import androidx.datastore.core.DataStore
import com.example.internet_freiheit.data.security.SecurityState
import com.example.internet_freiheit.data.security.Totp
import com.example.internet_freiheit.domain.model.RemoteCommandCodec
import com.example.internet_freiheit.domain.model.RemoteConfig
import com.example.internet_freiheit.domain.model.RemoteControlPolicy
import com.example.internet_freiheit.domain.model.RemoteParseResult
import com.example.internet_freiheit.domain.model.RemoteRejection
import com.example.internet_freiheit.domain.repository.RemoteControlRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RemoteControlRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<SecurityState>,
) : RemoteControlRepository {

    private val mutex = Mutex()
    private val random = SecureRandom()

    override fun observeConfig(): Flow<RemoteConfig?> = dataStore.data.map { it.remoteConfig() }.distinctUntilChanged()

    override suspend fun enable(): RemoteConfig = enable(RemoteControlPolicy.SERVER)

    override suspend fun enable(serverUrl: String): RemoteConfig = mutex.withLock {
        val normalizedServer = requireNotNull(RemoteControlPolicy.normalizeServerUrl(serverUrl)) {
            "Invalid remote server URL"
        }
        val config = RemoteConfig(
            topic = TOPIC_PREFIX + Totp.base32(randomBytes(TOPIC_BYTES)).lowercase(),
            secret = Totp.base32(randomBytes(SECRET_BYTES)),
            serverUrl = normalizedServer,
        )
        dataStore.updateData {
            it.copy(
                remoteTopic = config.topic,
                remoteSecret = config.secret,
                remoteServerUrl = normalizedServer,
                remoteLastTimestamp = 0L,
                remoteLastMessageId = null,
            )
        }
        config
    }

    override suspend fun updateServerUrl(serverUrl: String): RemoteConfig? = mutex.withLock {
        val normalizedServer = RemoteControlPolicy.normalizeServerUrl(serverUrl) ?: return@withLock null
        var updated: RemoteConfig? = null
        dataStore.updateData { state ->
            val topic = state.remoteTopic ?: return@updateData state
            val secret = state.remoteSecret ?: return@updateData state
            updated = RemoteConfig(topic = topic, secret = secret, serverUrl = normalizedServer)
            state.copy(remoteServerUrl = normalizedServer, remoteLastMessageId = null)
        }
        updated
    }

    override suspend fun disable() {
        mutex.withLock {
            dataStore.updateData {
                it.copy(
                    remoteTopic = null,
                    remoteSecret = null,
                    remoteServerUrl = null,
                    remoteLastTimestamp = 0L,
                    remoteLastMessageId = null,
                )
            }
        }
    }

    override suspend fun verify(payload: String, nowEpochSeconds: Long): RemoteParseResult = mutex.withLock {
        var result: RemoteParseResult = RemoteParseResult.Rejected(RemoteRejection.MALFORMED)
        dataStore.updateData { state ->
            val secret = state.remoteSecret ?: return@updateData state
            result = RemoteCommandCodec.parse(payload, secret, nowEpochSeconds, state.remoteLastTimestamp)
            val valid = result as? RemoteParseResult.Valid ?: return@updateData state
            state.copy(remoteLastTimestamp = valid.timestampSeconds)
        }
        result
    }

    override suspend fun lastMessageId(): String? = dataStore.data.first().remoteLastMessageId

    override suspend fun setLastMessageId(id: String) {
        mutex.withLock { dataStore.updateData { it.copy(remoteLastMessageId = id) } }
    }

    private fun randomBytes(count: Int) = ByteArray(count).also(random::nextBytes)

    private fun SecurityState.remoteConfig(): RemoteConfig? {
        val topic = remoteTopic ?: return null
        val secret = remoteSecret ?: return null
        val server = remoteServerUrl?.let(RemoteControlPolicy::normalizeServerUrl) ?: RemoteControlPolicy.SERVER
        return RemoteConfig(topic = topic, secret = secret, serverUrl = server)
    }

    private companion object {
        const val TOPIC_PREFIX = "if-"

        /** 100 bits; the topic need not stay secret, but should not collide. */
        const val TOPIC_BYTES = 13

        /** 120 bits, 24 base32 characters. */
        const val SECRET_BYTES = 15
    }
}
