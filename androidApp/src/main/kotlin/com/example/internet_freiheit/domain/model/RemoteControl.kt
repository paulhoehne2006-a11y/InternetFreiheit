package com.example.internet_freiheit.domain.model

import java.security.MessageDigest
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** Pairing data shared with the parent's phone: where commands are posted and the signing secret. */
data class RemoteConfig(
    /** ntfy.sh topic; anyone may post to it, so only signed commands are accepted. */
    val topic: String,
    val secret: String,
) {
    val publishUrl: String
        get() = "${RemoteControlPolicy.SERVER}/$topic"
}

/** What a parent can do from afar. */
sealed interface RemoteCommand {
    /** Pauses every lock for [minutes], like a special allowance. */
    data class Allow(val minutes: Int) : RemoteCommand

    data object EndAllowance : RemoteCommand

    /** Device lock (punishment mode) for [minutes]. */
    data class Lock(val minutes: Int) : RemoteCommand

    data object Unlock : RemoteCommand

    /** Learning mode for [minutes]. */
    data class Learn(val minutes: Int) : RemoteCommand

    data object EndLearning : RemoteCommand

    /** Changes nothing; confirms that the pairing works. */
    data object Test : RemoteCommand
}

sealed interface RemoteParseResult {
    /** [timestampSeconds] must be stored so the command cannot be replayed. */
    data class Valid(val command: RemoteCommand, val timestampSeconds: Long) : RemoteParseResult

    data class Rejected(val reason: RemoteRejection) : RemoteParseResult
}

enum class RemoteRejection { MALFORMED, BAD_SIGNATURE, EXPIRED, REPLAYED }

enum class RemoteConnection { OFF, CONNECTING, CONNECTED, OFFLINE }

object RemoteControlPolicy {
    const val SERVER = "https://ntfy.sh"
    const val VERSION = "v1"

    /** Commands older than this are ignored, e.g. when the child's phone was offline for long. */
    const val MAX_AGE_SECONDS = 15 * 60L

    /** Tolerated clock difference between the phones in the other direction. */
    const val MAX_FUTURE_SECONDS = 2 * 60L
    const val MIN_MINUTES = 1
    const val MAX_MINUTES = 240

    /** Command words the parent picks in the iPhone shortcut. */
    const val ALLOW = "FREI"
    const val END_ALLOWANCE = "FREI-ENDE"
    const val LOCK = "SPERRE"
    const val UNLOCK = "SPERRE-ENDE"
    const val LEARN = "LERNEN"
    const val END_LEARNING = "LERNEN-ENDE"
    const val TEST = "TEST"

    /** In the order the shortcut's list shows them. */
    val WORDS = listOf(ALLOW, END_ALLOWANCE, LOCK, UNLOCK, LEARN, END_LEARNING, TEST)
}

/**
 * Wire format, chosen so an iPhone shortcut can build it with built-in actions only:
 * `v1;<WORD>;<minutes>;<ISO-8601 time>;<sha256hex(secret + ";" + first four fields)>`.
 *
 * The plain hash (instead of an HMAC) is a concession to the shortcut, which offers no HMAC action.
 * It still resists length extension here: the secret comes first and a forged message would need
 * extra bytes after the four fields, which the strict field parsing rejects.
 */
object RemoteCommandCodec {

    fun parse(payload: String, secret: String, nowEpochSeconds: Long, lastTimestampSeconds: Long): RemoteParseResult {
        val parts = payload.trim().split(';')
        if (parts.size != FIELD_COUNT || parts[0] != RemoteControlPolicy.VERSION) return rejected(RemoteRejection.MALFORMED)
        val message = parts.take(FIELD_COUNT - 1).joinToString(";")
        if (!constantTimeEquals(sign(secret, message), parts[4].trim().lowercase())) return rejected(RemoteRejection.BAD_SIGNATURE)

        val timestamp = parseTimestamp(parts[3].trim()) ?: return rejected(RemoteRejection.MALFORMED)
        if (nowEpochSeconds - timestamp > RemoteControlPolicy.MAX_AGE_SECONDS) return rejected(RemoteRejection.EXPIRED)
        if (timestamp - nowEpochSeconds > RemoteControlPolicy.MAX_FUTURE_SECONDS) return rejected(RemoteRejection.EXPIRED)
        if (timestamp <= lastTimestampSeconds) return rejected(RemoteRejection.REPLAYED)

        val command = command(parts[1].trim().uppercase(), parseMinutes(parts[2])) ?: return rejected(RemoteRejection.MALFORMED)
        return RemoteParseResult.Valid(command, timestamp)
    }

    /** Builds a payload; the app itself only needs it for tests and the self-test. */
    fun encode(word: String, minutes: Int, time: OffsetDateTime, secret: String): String {
        val message = listOf(RemoteControlPolicy.VERSION, word, minutes.toString(), time.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
            .joinToString(";")
        return "$message;${sign(secret, message)}"
    }

    fun sign(secret: String, message: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("$secret;$message".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun command(word: String, minutes: Int?): RemoteCommand? {
        val validMinutes = minutes?.takeIf { it in RemoteControlPolicy.MIN_MINUTES..RemoteControlPolicy.MAX_MINUTES }
        return when (word) {
            RemoteControlPolicy.ALLOW -> validMinutes?.let(RemoteCommand::Allow)
            RemoteControlPolicy.END_ALLOWANCE -> RemoteCommand.EndAllowance
            RemoteControlPolicy.LOCK -> validMinutes?.let(RemoteCommand::Lock)
            RemoteControlPolicy.UNLOCK -> RemoteCommand.Unlock
            RemoteControlPolicy.LEARN -> validMinutes?.let(RemoteCommand::Learn)
            RemoteControlPolicy.END_LEARNING -> RemoteCommand.EndLearning
            RemoteControlPolicy.TEST -> RemoteCommand.Test
            else -> null
        }
    }

    /** "30", "30.0" or "30,0" as the shortcut's number input may render it. */
    private fun parseMinutes(value: String): Int? = value.trim().substringBefore('.').substringBefore(',').toIntOrNull()

    private fun parseTimestamp(value: String): Long? {
        value.toLongOrNull()?.let { return it }
        for (formatter in TIME_FORMATS) {
            try {
                return OffsetDateTime.parse(value, formatter).toEpochSecond()
            } catch (e: DateTimeParseException) {
                // Try the next format.
            }
        }
        return null
    }

    private fun rejected(reason: RemoteRejection) = RemoteParseResult.Rejected(reason)

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
        return diff == 0
    }

    private const val FIELD_COUNT = 5

    private val TIME_FORMATS = listOf(
        DateTimeFormatter.ISO_OFFSET_DATE_TIME,
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXX"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX"),
    )
}
