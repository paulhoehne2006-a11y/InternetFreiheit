package com.example.internet_freiheit.domain.usecase

import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.RejectionThrottle
import com.example.internet_freiheit.domain.model.RemoteCommand
import com.example.internet_freiheit.domain.model.RemoteConfig
import com.example.internet_freiheit.domain.model.RemoteControlPolicy
import com.example.internet_freiheit.domain.model.RemoteParseResult
import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.repository.ClockIntegrityRepository
import com.example.internet_freiheit.domain.repository.EnforcementController
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.domain.repository.RemoteControlRepository
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.domain.time.ClockSource
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ObserveRemoteConfigUseCase @Inject constructor(
    private val repository: RemoteControlRepository,
) {
    operator fun invoke(): Flow<RemoteConfig?> = repository.observeConfig()
}

/** Pairs a (new) parent phone; an earlier pairing stops working. */
class EnableRemoteControlUseCase @Inject constructor(
    private val repository: RemoteControlRepository,
) {
    suspend operator fun invoke(serverUrl: String = RemoteControlPolicy.SERVER): RemoteConfig =
        repository.enable(serverUrl)
}

/** Updates the HTTPS ntfy server URL of an active remote-control pairing. */
class UpdateRemoteServerUrlUseCase @Inject constructor(
    private val repository: RemoteControlRepository,
) {
    suspend operator fun invoke(serverUrl: String): RemoteConfig? = repository.updateServerUrl(serverUrl)
}

class DisableRemoteControlUseCase @Inject constructor(
    private val repository: RemoteControlRepository,
) {
    suspend operator fun invoke() = repository.disable()
}

/**
 * Checks a message from the remote topic and carries out a valid command. Returns the command,
 * or null if the message was rejected.
 */
class HandleRemoteMessageUseCase @Inject constructor(
    private val repository: RemoteControlRepository,
    private val session: ParentSessionRepository,
    private val activateQuickMode: ActivateQuickModeUseCase,
    private val deactivateQuickMode: DeactivateQuickModeUseCase,
    private val tamperLog: TamperLogRepository,
    private val enforcement: EnforcementController,
    private val clock: ClockSource,
    private val clockIntegrity: ClockIntegrityRepository,
    private val rejections: RejectionThrottle,
) {
    suspend operator fun invoke(payload: String, serverTimeEpochSeconds: Long? = null): RemoteCommand? {
        val nowEpochSeconds = if (clockIntegrity.clockChanged.value && serverTimeEpochSeconds != null && serverTimeEpochSeconds > 0L) {
            serverTimeEpochSeconds
        } else {
            clock.currentTimeMillis() / MILLIS_PER_SECOND
        }
        val result = repository.verify(payload, nowEpochSeconds)
        if (result is RemoteParseResult.Rejected) {
            val earlier = rejections.onRejected(clock.elapsedRealtime(), clock.bootCount()) ?: return null
            tamperLog.log(TamperEventType.REMOTE_COMMAND_REJECTED, result.reason.name + if (earlier > 0) " (+$earlier)" else "")
            return null
        }
        val command = (result as RemoteParseResult.Valid).command
        when (command) {
            is RemoteCommand.Allow -> session.grantDeviceAllowance(command.minutes * MILLIS_PER_MINUTE)
            RemoteCommand.EndAllowance -> session.endDeviceAllowance()
            is RemoteCommand.Lock -> activateQuickMode(QuickMode.PUNISHMENT, command.minutes * MILLIS_PER_MINUTE)
            RemoteCommand.Unlock -> deactivateQuickMode(QuickMode.PUNISHMENT)
            is RemoteCommand.Learn -> activateQuickMode(QuickMode.LEARNING, command.minutes * MILLIS_PER_MINUTE)
            RemoteCommand.EndLearning -> deactivateQuickMode(QuickMode.LEARNING)
            RemoteCommand.Test -> Unit
        }
        tamperLog.log(TamperEventType.REMOTE_COMMAND, describe(command))
        enforcement.refresh()
        return command
    }

    private fun describe(command: RemoteCommand): String = when (command) {
        is RemoteCommand.Allow -> "Freigabe ${command.minutes} min"
        RemoteCommand.EndAllowance -> "Freigabe beendet"
        is RemoteCommand.Lock -> "Gerätesperre ${command.minutes} min"
        RemoteCommand.Unlock -> "Gerätesperre aufgehoben"
        is RemoteCommand.Learn -> "Lernzeit ${command.minutes} min"
        RemoteCommand.EndLearning -> "Lernzeit beendet"
        RemoteCommand.Test -> "Test"
    }

    private companion object {
        const val MILLIS_PER_SECOND = 1_000L
        const val MILLIS_PER_MINUTE = 60_000L
    }
}
