package com.example.internet_freiheit.data.security

import com.example.internet_freiheit.domain.security.PinPolicy
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Time-based one-time passwords (RFC 6238, HMAC-SHA1, 30 s steps, 6 digits): the parameters every
 * common authenticator app uses by default.
 */
object Totp {
    const val DIGITS = PinPolicy.AUTHENTICATOR_CODE_LENGTH
    const val STEP_MILLIS = 30_000L
    const val SECRET_BYTES = 20

    /** Steps accepted before and after the current one, to tolerate clock drift between the phones. */
    const val DRIFT_STEPS = 1

    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private val POWERS_OF_TEN = intArrayOf(1, 10, 100, 1_000, 10_000, 100_000, 1_000_000, 10_000_000, 100_000_000)

    fun generateSecret(random: SecureRandom = SecureRandom()): ByteArray = ByteArray(SECRET_BYTES).also(random::nextBytes)

    fun counterAt(timeMillis: Long): Long = Math.floorDiv(timeMillis, STEP_MILLIS)

    fun code(secret: ByteArray, counter: Long, digits: Int = DIGITS): String {
        require(digits in 1..8) { "digits out of range: $digits" }
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(secret, "HmacSHA1"))
        val hash = mac.doFinal(ByteBuffer.allocate(Long.SIZE_BYTES).putLong(counter).array())
        val offset = hash.last().toInt() and 0x0f
        val binary = ((hash[offset].toInt() and 0x7f) shl 24) or
            ((hash[offset + 1].toInt() and 0xff) shl 16) or
            ((hash[offset + 2].toInt() and 0xff) shl 8) or
            (hash[offset + 3].toInt() and 0xff)
        return (binary % POWERS_OF_TEN[digits]).toString().padStart(digits, '0')
    }

    /**
     * Returns the counter [input] belongs to, or null if it is wrong, outside the drift window or
     * not newer than [lastUsedCounter] (each code works only once).
     */
    fun verify(secret: ByteArray, input: String, timeMillis: Long, lastUsedCounter: Long): Long? {
        if (input.length != DIGITS || !input.all(Char::isDigit)) return null
        val current = counterAt(timeMillis)
        for (counter in current - DRIFT_STEPS..current + DRIFT_STEPS) {
            if (counter <= lastUsedCounter) continue
            if (constantTimeEquals(code(secret, counter), input)) return counter
        }
        return null
    }

    fun base32(bytes: ByteArray): String {
        val out = StringBuilder((bytes.size * 8 + 4) / 5)
        var buffer = 0
        var bits = 0
        for (byte in bytes) {
            buffer = (buffer shl 8) or (byte.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                out.append(BASE32_ALPHABET[(buffer shr (bits - 5)) and 0x1f])
                bits -= 5
            }
        }
        if (bits > 0) out.append(BASE32_ALPHABET[(buffer shl (5 - bits)) and 0x1f])
        return out.toString()
    }

    fun fromBase32(value: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        value.uppercase().filter { it != ' ' && it != '=' }.forEach { char ->
            val index = BASE32_ALPHABET.indexOf(char)
            require(index >= 0) { "Invalid base32 character: $char" }
            buffer = (buffer shl 5) or index
            bits += 5
            if (bits >= 8) {
                out.write((buffer shr (bits - 8)) and 0xff)
                bits -= 8
            }
        }
        return out.toByteArray()
    }

    /** Setup link that authenticator apps read from a QR code. Contains no personal data. */
    fun otpauthUri(secret: ByteArray, issuer: String, account: String): String {
        val encodedIssuer = uriEncode(issuer)
        return "otpauth://totp/$encodedIssuer:${uriEncode(account)}" +
            "?secret=${base32(secret)}&issuer=$encodedIssuer&algorithm=SHA1&digits=$DIGITS&period=${STEP_MILLIS / 1_000}"
    }

    private fun uriEncode(value: String): String =
        java.net.URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
        return diff == 0
    }
}
