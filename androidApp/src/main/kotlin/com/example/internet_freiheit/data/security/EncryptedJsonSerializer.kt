package com.example.internet_freiheit.data.security

import android.security.keystore.KeyPermanentlyInvalidatedException
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException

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
        val ivLength = payload[0].toInt()
        if (ivLength <= 0 || payload.size <= 1 + ivLength) {
            throw CorruptionException("Malformed encrypted payload")
        }
        return try {
            json.decodeFromString(serializer, cipher.decrypt(payload).decodeToString())
        } catch (e: AEADBadTagException) {
            throw CorruptionException("Cannot authenticate stored data", e)
        } catch (e: KeyPermanentlyInvalidatedException) {
            throw CorruptionException("Stored encryption key permanently invalidated", e)
        } catch (e: InvalidKeyException) {
            throw CorruptionException("Invalid encryption key for stored data", e)
        } catch (e: UnrecoverableKeyException) {
            throw CorruptionException("Encryption key unrecoverable", e)
        } catch (e: SerializationException) {
            throw CorruptionException("Cannot parse stored data", e)
        } catch (e: GeneralSecurityException) {
            // Do not treat transient KeyStore glitches (e.g. KeyStoreException) as corruption.
            throw IOException("Transient keystore or crypto failure", e)
        } catch (e: ProviderException) {
            throw IOException("Transient keystore provider failure", e)
        }
    }

    override suspend fun writeTo(t: T, output: OutputStream) {
        try {
            output.write(cipher.encrypt(json.encodeToString(serializer, t).encodeToByteArray()))
        } catch (e: GeneralSecurityException) {
            throw IOException("Failed to encrypt stored data", e)
        } catch (e: ProviderException) {
            throw IOException("Transient keystore provider failure", e)
        }
    }
}
