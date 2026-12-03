package com.example.internet_freiheit.data.security

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException

/** DataStore serializer that keeps a JSON document encrypted with [KeystoreCipher]. */
class EncryptedJsonSerializer<T>(
    private val cipher: KeystoreCipher,
    private val serializer: KSerializer<T>,
    override val defaultValue: T,
) : Serializer<T> {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun readFrom(input: InputStream): T {
        val payload = input.readBytes()
        if (payload.isEmpty()) return defaultValue
        return try {
            json.decodeFromString(serializer, cipher.decrypt(payload).decodeToString())
        } catch (e: GeneralSecurityException) {
            throw CorruptionException("Cannot decrypt stored data", e)
        } catch (e: IllegalArgumentException) {
            throw CorruptionException("Cannot parse stored data", e)
        }
    }

    override suspend fun writeTo(t: T, output: OutputStream) {
        output.write(cipher.encrypt(json.encodeToString(serializer, t).encodeToByteArray()))
    }
}
