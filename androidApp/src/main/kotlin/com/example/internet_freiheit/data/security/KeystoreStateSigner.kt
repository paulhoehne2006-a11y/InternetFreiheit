package com.example.internet_freiheit.data.security

import android.security.keystore.KeyPermanentlyInvalidatedException
import java.security.UnrecoverableEntryException
import java.security.UnrecoverableKeyException

/** [StateSigner] with a non-exportable HMAC key under [alias] in the Android Keystore. */
class KeystoreStateSigner(private val cipher: KeystoreCipher, private val alias: String) : StateSigner {

    override fun hasKey(): Boolean = cipher.hasHmacKey(alias)

    override fun sign(payload: ByteArray): ByteArray = cipher.signHmac(alias, payload)

    /** A key that can never be used again cannot verify anything: false, not a (temporary) error. */
    override fun verify(payload: ByteArray, signature: ByteArray): Boolean = try {
        cipher.verifyHmac(alias, payload, signature)
    } catch (_: KeyPermanentlyInvalidatedException) {
        false
    } catch (_: UnrecoverableKeyException) {
        false
    } catch (_: UnrecoverableEntryException) {
        false
    }
}
