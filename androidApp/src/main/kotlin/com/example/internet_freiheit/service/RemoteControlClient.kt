package com.example.internet_freiheit.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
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
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps one streaming HTTP connection to the ntfy topic and carries out the signed commands that
 * arrive. Missed messages are fetched after a reconnect. Runs while the guard service runs.
 *
 * Uses [ConnectivityManager.registerNetworkCallback] for validated non-VPN networks: reconnects
 * immediately on network switch and pauses with zero traffic when offline.
 */
@Singleton
class RemoteControlClient @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repository: RemoteControlRepository,
    private val handleMessage: HandleRemoteMessageUseCase,
) : RemoteControlLink {
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Uncaught coroutine exception in remote control client", throwable)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + exceptionHandler)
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
                    return@collectLatest
                }
                observeValidatedNetwork().collectLatest { network ->
                    if (network == null) {
                        _connection.value = RemoteConnection.OFFLINE
                    } else {
                        runConnection(config, network)
                    }
                }
            }
        }
    }

    /** Stops listening and tears down any open stream and network callback. */
    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
        _connection.value = RemoteConnection.OFF
    }

    private suspend fun runConnection(config: RemoteConfig, network: Network) {
        var backoff = MIN_BACKOFF_MILLIS
        while (currentCoroutineContext().isActive) {
            _connection.value = RemoteConnection.CONNECTING
            try {
                stream(config, network) { backoff = MIN_BACKOFF_MILLIS }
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

    private suspend fun stream(config: RemoteConfig, network: Network, onConnected: () -> Unit) = withContext(Dispatchers.IO) {
        val sinceParam = repository.lastMessageId() ?: INITIAL_SINCE
        val url = URL("${config.publishUrl}/json?since=${URLEncoder.encode(sinceParam, Charsets.UTF_8.name())}")
        val connection = network.openConnection(url) as HttpURLConnection
        // Blocking reads do not react to cancellation; dispatch disconnect on IO so cancelling
        // from the main thread (e.g. GuardForegroundService.onDestroy) never touches the network there.
        val closer = currentCoroutineContext()[Job]?.invokeOnCompletion {
            scope.launch(Dispatchers.IO) { runCatching { connection.disconnect() } }
        }
        try {
            connection.connectTimeout = CONNECT_TIMEOUT_MILLIS
            // ntfy sends a keepalive every 45 s; silence for longer means the connection is dead.
            connection.readTimeout = READ_TIMEOUT_MILLIS
            connection.setRequestProperty("User-Agent", USER_AGENT)
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode}")
            _connection.value = RemoteConnection.CONNECTED
            onConnected()
            val lineBuffer = ByteArray(MAX_LINE_BYTES)
            var latestServerTime: Long? = null
            BufferedInputStream(connection.inputStream).use { input ->
                while (true) {
                    val line = readBoundedLine(input, lineBuffer) ?: break
                    latestServerTime = handleLine(line, latestServerTime)
                }
            }
        } finally {
            closer?.dispose()
            runCatching { connection.disconnect() }
        }
    }

    /**
     * Reads one LF/CRLF-terminated UTF-8 line up to [buffer].size bytes. Throws [IOException] on
     * oversized lines so the stream is closed and restarted instead of risking OOM.
     */
    private fun readBoundedLine(input: InputStream, buffer: ByteArray): String? {
        var length = 0
        while (true) {
            val byte = input.read()
            if (byte == -1) {
                return if (length == 0) null else String(buffer, 0, length, Charsets.UTF_8)
            }
            if (byte == '\n'.code) {
                val end = if (length > 0 && buffer[length - 1] == '\r'.code.toByte()) length - 1 else length
                return String(buffer, 0, end, Charsets.UTF_8)
            }
            if (length >= buffer.size) {
                throw IOException("Remote event line exceeded ${buffer.size} bytes")
            }
            buffer[length++] = byte.toByte()
        }
    }

    private suspend fun handleLine(line: String, latestServerTime: Long?): Long? {
        val event = try {
            json.decodeFromString<NtfyEvent>(line)
        } catch (e: SerializationException) {
            return latestServerTime
        } catch (e: IllegalArgumentException) {
            return latestServerTime
        }
        val updatedServerTime = listOfNotNull(latestServerTime, event.time?.takeIf { it > 0L }).maxOrNull()
        if (event.event != "message") return updatedServerTime
        event.id?.let { repository.setLastMessageId(it) }
        val command = try {
            handleMessage(event.message.orEmpty(), serverTimeEpochSeconds = updatedServerTime)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Skip this message but keep the stream open for the following ones.
            Log.w(TAG, "Handling remote message failed", e)
            null
        } ?: return updatedServerTime
        _lastCommand.value = command
        notifyChild(command)
        return updatedServerTime
    }

    /** Emits a validated non-VPN network with internet, or null while offline. */
    private fun observeValidatedNetwork(): Flow<Network?> = callbackFlow {
        val manager = connectivity
        if (manager == null) {
            trySend(null)
            awaitClose {}
            return@callbackFlow
        }
        val available = LinkedHashSet<Network>()
        val lock = Any()

        fun emitCurrent() {
            val current = synchronized(lock) { available.firstOrNull() }
            trySend(current)
        }

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            .build()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                synchronized(lock) { available.add(network) }
                emitCurrent()
            }

            override fun onLost(network: Network) {
                synchronized(lock) { available.remove(network) }
                emitCurrent()
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                val valid = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                synchronized(lock) {
                    if (valid) available.add(network) else available.remove(network)
                }
                emitCurrent()
            }
        }

        trySend(null)
        try {
            manager.registerNetworkCallback(request, callback)
        } catch (e: Exception) {
            Log.w(TAG, "Could not register network callback", e)
            close(e)
            return@callbackFlow
        }
        awaitClose {
            try {
                manager.unregisterNetworkCallback(callback)
            } catch (e: IllegalArgumentException) {
                // Already unregistered.
            }
        }
    }.distinctUntilChanged()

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
        val time: Long? = null,
        val event: String? = null,
        val message: String? = null,
    )

    private companion object {
        const val TAG = "RemoteControl"
        const val USER_AGENT = "InternetFreiheit"
        const val CHANNEL_ID = "remote"
        const val NOTIFICATION_ID = 1003
        const val MAX_LINE_BYTES = 16 * 1024
        const val INITIAL_SINCE = "15m"
        const val CONNECT_TIMEOUT_MILLIS = 15_000
        const val READ_TIMEOUT_MILLIS = 100_000
        const val MIN_BACKOFF_MILLIS = 5_000L
        const val MAX_BACKOFF_MILLIS = 5 * 60_000L
    }
}
