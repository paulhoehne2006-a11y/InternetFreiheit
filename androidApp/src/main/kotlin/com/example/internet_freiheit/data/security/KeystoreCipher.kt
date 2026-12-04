package com.example.internet_freiheit.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.UnrecoverableEntryException
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * AES-256-GCM encryption and HMAC-SHA256 integrity authentication with non-exportable keys held in
 * the Android Keystore.
 *
 * Encryption output layout: `[iv length (1 byte)][iv][ciphertext + auth tag]`.
 */
@Singleton
class KeystoreCipher @Inject constructor() {

    private val lock = Any()

    fun encrypt(plaintext: ByteArray): ByteArray = synchronized(lock) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        ByteArray(1 + iv.size + ciphertext.size).also { out ->
            out[0] = iv.size.toByte()
            iv.copyInto(out, destinationOffset = 1)
            ciphertext.copyInto(out, destinationOffset = 1 + iv.size)
        }
    }

    fun decrypt(payload: ByteArray): ByteArray = synchronized(lock) {
        if (payload.isEmpty()) throw GeneralSecurityException("Empty payload")
        val ivLength = payload[0].toInt() and 0xFF
        if (ivLength <= 0 || payload.size <= 1 + ivLength) throw GeneralSecurityException("Malformed payload")
        val iv = payload.copyOfRange(1, 1 + ivLength)
        val ciphertext = payload.copyOfRange(1 + ivLength, payload.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.doFinal(ciphertext)
    }

    /** Returns true if an HMAC key for [alias] already exists in the Android Keystore. */
    fun hasHmacKey(alias: String): Boolean = synchronized(lock) {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        keyStore.containsAlias(alias)
    }

    /** Computes an HMAC-SHA256 tag for [data] using a non-exportable Keystore key under [alias]. */
    fun signHmac(alias: String, data: ByteArray): ByteArray = synchronized(lock) {
        val key = try {
            getOrCreateHmacKey(alias)
        } catch (e: KeyPermanentlyInvalidatedException) {
            recreateHmacKey(alias)
        } catch (e: UnrecoverableKeyException) {
            recreateHmacKey(alias)
        } catch (e: UnrecoverableEntryException) {
            // KeyStore.getEntry reports an unusable key with this type rather than UnrecoverableKeyException.
            recreateHmacKey(alias)
        }
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        try {
            mac.init(key)
        } catch (e: KeyPermanentlyInvalidatedException) {
            mac.init(recreateHmacKey(alias))
        }
        mac.doFinal(data)
    }

    /** Verifies an HMAC-SHA256 [signature] for [data] in constant time without creating a missing key. */
    fun verifyHmac(alias: String, data: ByteArray, signature: ByteArray): Boolean = synchronized(lock) {
        if (signature.isEmpty()) return false
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val entry = keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry ?: return false
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(entry.secretKey)
        MessageDigest.isEqual(mac.doFinal(data), signature)
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_SIZE_BITS)
                .build(),
        )
        return generator.generateKey()
    }

    private fun getOrCreateHmacKey(alias: String): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        return generateHmacKey(alias)
    }

    private fun recreateHmacKey(alias: String): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(alias)) {
            keyStore.deleteEntry(alias)
        }
        return generateHmacKey(alias)
    }

    private fun generateHmacKey(alias: String): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_SIGN,
            )
                .setKeySize(KEY_SIZE_BITS)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "internet_freiheit_security_state_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val HMAC_ALGORITHM = "HmacSHA256"
        const val KEY_SIZE_BITS = 256
        const val GCM_TAG_BITS = 128
    }
}
