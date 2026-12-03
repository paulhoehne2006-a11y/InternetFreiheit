package com.example.internet_freiheit.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.RemoteCommand
import com.example.internet_freiheit.domain.model.RemoteConfig
import com.example.internet_freiheit.domain.model.RemoteConnection
import com.example.internet_freiheit.domain.repository.RemoteControlLink
import com.example.internet_freiheit.domain.repository.RemoteControlRepository
import com.example.internet_freiheit.domain.usecase.HandleRemoteMessageUseCase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps one streaming HTTP connection to the ntfy topic and carries out the signed commands that
 * arrive. Missed messages are fetched after a reconnect. Runs while the guard service runs.
 *
 * The connection is bound to the real (non-VPN) network: when no app is routed into the internet
 * blocker, this app itself serves as the VPN's placeholder and would otherwise be offline.
 */
@Singleton
class RemoteControlClient @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repository: RemoteControlRepository,
    private val handleMessage: HandleRemoteMessageUseCase,
) : RemoteControlLink {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = Json { ignoreUnknownKeys = true }
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private var job: Job? = null

    private val _connection = MutableStateFlow(RemoteConnection.OFF)
    override val connection: StateFlow<RemoteConnection> = _connection.asStateFlow()

    private val _lastCommand = MutableStateFlow<RemoteCommand?>(null)

    /** Last command carried out since the app started. */
    val lastCommand: StateFlow<RemoteCommand?> = _lastCommand.asStateFlow()

    @Synchronized
    override fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            repository.observeConfig().collectLatest { config ->
                if (config == null) {
                    _connection.value = RemoteConnection.OFF
                } else {
                    runConnection(config)
                }
            }
        }
    }

    private suspend fun runConnection(config: RemoteConfig) {
        var backoff = MIN_BACKOFF_MILLIS
        while (currentCoroutineContext().isActive) {
            _connection.value = RemoteConnection.CONNECTING
            try {
                stream(config) { backoff = MIN_BACKOFF_MILLIS }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Log.i(TAG, "Remote connection lost: ${e.javaClass.simpleName}")
            } catch (e: Exception) {
                // Never let an unexpected error end remote control until the next app start.
                Log.w(TAG, "Remote connection failed", e)
            }
            _connection.value = RemoteConnection.OFFLINE
            delay(backoff)
            backoff = (backoff * 2).coerceAtMost(MAX_BACKOFF_MILLIS)
        }
    }

    private suspend fun stream(config: RemoteConfig, onConnected: () -> Unit) = withContext(Dispatchers.IO) {
        val since = repository.lastMessageId()?.let { "?since=" + URLEncoder.encode(it, Charsets.UTF_8.name()) }.orEmpty()
        val url = URL("${config.publishUrl}/json$since")
        val connection = (underlyingNetwork()?.openConnection(url) ?: url.openConnection()) as HttpURLConnection
        // Blocking reads do not react to cancellation; closing the connection ends them.
        val closer = currentCoroutineContext()[Job]?.invokeOnCompletion { connection.disconnect() }
        try {
            connection.connectTimeout = CONNECT_TIMEOUT_MILLIS
            // ntfy sends a keepalive every 45 s; silence for longer means the connection is dead.
            connection.readTimeout = READ_TIMEOUT_MILLIS
            connection.setRequestProperty("User-Agent", USER_AGENT)
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode}")
            _connection.value = RemoteConnection.CONNECTED
            onConnected()
            connection.inputStream.bufferedReader().use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    handleLine(line)
                }
            }
        } finally {
            closer?.dispose()
            connection.disconnect()
        }
    }

    private suspend fun handleLine(line: String) {
        val event = try {
            json.decodeFromString<NtfyEvent>(line)
        } catch (e: SerializationException) {
            return
        } catch (e: IllegalArgumentException) {
            return
        }
        if (event.event != "message") return
        event.id?.let { repository.setLastMessageId(it) }
        val command = try {
            handleMessage(event.message.orEmpty())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Skip this message but keep the stream open for the following ones.
            Log.w(TAG, "Handling remote message failed", e)
            null
        } ?: return
        _lastCommand.value = command
        notifyChild(command)
    }

    /** First validated non-VPN network with internet; null lets the system decide. */
    private fun underlyingNetwork(): Network? {
        val manager = connectivity ?: return null
        @Suppress("DEPRECATION")
        val candidates = manager.allNetworks.filter { network ->
            val caps = manager.getNetworkCapabilities(network) ?: return@filter false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        }
        return candidates.firstOrNull {
            manager.getNetworkCapabilities(it)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        } ?: candidates.firstOrNull()
    }

    /** Tells the child what the parents just did, so a sudden lock or allowance is no surprise. */
    private fun notifyChild(command: RemoteCommand) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.remote_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val res = context.resources
        val text = when (command) {
            is RemoteCommand.Allow -> res.getQuantityString(R.plurals.remote_notify_allow, command.minutes, command.minutes)
            RemoteCommand.EndAllowance -> context.getString(R.string.remote_notify_end_allowance)
            is RemoteCommand.Lock -> res.getQuantityString(R.plurals.remote_notify_lock, command.minutes, command.minutes)
            RemoteCommand.Unlock -> context.getString(R.string.remote_notify_unlock)
            is RemoteCommand.Learn -> res.getQuantityString(R.plurals.remote_notify_learn, command.minutes, command.minutes)
            RemoteCommand.EndLearning -> context.getString(R.string.remote_notify_end_learning)
            RemoteCommand.Test -> context.getString(R.string.remote_notify_test)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(context.getString(R.string.remote_notify_title))
            .setContentText(text)
            .setAutoCancel(true)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }

    @Serializable
    private data class NtfyEvent(
        val id: String? = null,
        val event: String? = null,
        val message: String? = null,
    )

    private companion object {
        const val TAG = "RemoteControl"
        const val USER_AGENT = "InternetFreiheit"
        const val CHANNEL_ID = "remote"
        const val NOTIFICATION_ID = 1003
        const val CONNECT_TIMEOUT_MILLIS = 15_000
        const val READ_TIMEOUT_MILLIS = 100_000
        const val MIN_BACKOFF_MILLIS = 5_000L
        const val MAX_BACKOFF_MILLIS = 5 * 60_000L
    }
}
