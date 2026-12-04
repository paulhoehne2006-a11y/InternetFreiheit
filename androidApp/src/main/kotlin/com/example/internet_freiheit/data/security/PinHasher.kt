package com.example.internet_freiheit.data.security

import com.example.internet_freiheit.di.DefaultDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/** Salted, iterated SHA-256 (PBKDF2-HMAC-SHA256) hashing for parent PIN and recovery code. */
@Singleton
class PinHasher @Inject constructor(
    @param:DefaultDispatcher private val dispatcher: CoroutineDispatcher,
) {
    constructor() : this(Dispatchers.Default)

    private val secureRandom = SecureRandom()

    fun generateSalt(): ByteArray = ByteArray(SALT_BYTES).also(secureRandom::nextBytes)

    fun generateDigits(length: Int): String =
        buildString(length) { repeat(length) { append(secureRandom.nextInt(10)) } }

    suspend fun hash(secret: String, salt: ByteArray): ByteArray = withContext(dispatcher) {
        val chars = secret.toCharArray()
        val spec = PBEKeySpec(chars, salt, ITERATIONS, KEY_LENGTH_BITS)
        try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    suspend fun verify(secret: String, salt: ByteArray, expectedHash: ByteArray): Boolean =
        MessageDigest.isEqual(hash(secret, salt), expectedHash)

    private companion object {
        const val ALGORITHM = "PBKDF2WithHmacSHA256"
        const val ITERATIONS = 100_000
        const val KEY_LENGTH_BITS = 256
        const val SALT_BYTES = 16
    }
}
