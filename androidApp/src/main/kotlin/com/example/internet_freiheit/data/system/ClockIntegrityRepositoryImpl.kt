package com.example.internet_freiheit.data.system

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import com.example.internet_freiheit.data.security.KeystoreCipher
import com.example.internet_freiheit.domain.repository.ClockIntegrityRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ClockIntegrityRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context,
    private val cipher: KeystoreCipher,
) : ClockIntegrityRepository {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val state = MutableStateFlow(loadVerifiedState())

    override val clockChanged: StateFlow<Boolean> = state.asStateFlow()

    override fun markChanged() = set(true)

    override fun clear() = set(false)

    @Synchronized
    private fun set(changed: Boolean) {
        if (state.value == changed) return
        persistSigned(changed)
        state.value = changed
    }

    private fun loadVerifiedState(): Boolean {
        val hasStoredValue = prefs.contains(KEY_CLOCK_CHANGED)
        val storedSig = try {
            prefs.getString(KEY_SIGNATURE, null)
        } catch (_: ClassCastException) {
            persistSigned(true)
            return true
        }
        val storedValue = try {
            prefs.getBoolean(KEY_CLOCK_CHANGED, false)
        } catch (_: ClassCastException) {
            persistSigned(true)
            return true
        }

        val hasKey = try {
            cipher.hasHmacKey(HMAC_KEY_ALIAS)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to query keystore for clock integrity key", e)
            if (storedSig != null) {
                persistSigned(true)
                return true
            }
            return storedValue
        }

        val previouslySigned = hasKey || storedSig != null
        if (!previouslySigned) {
            // Fresh install or upgrade from unsigned preferences: preserve existing value and sign it.
            persistSigned(storedValue)
            return storedValue
        }

        val verified = hasStoredValue && storedSig != null && verifySignature(storedValue, storedSig)
        if (!verified) {
            Log.w(TAG, "Clock integrity state missing or tampered; failing closed")
            persistSigned(true)
            return true
        }
        return storedValue
    }

    private fun persistSigned(changed: Boolean) {
        val signature = try {
            Base64.getEncoder().encodeToString(cipher.signHmac(HMAC_KEY_ALIAS, payloadFor(changed)))
        } catch (e: Exception) {
            Log.w(TAG, "Failed to sign clock integrity state", e)
            null
        }
        prefs.edit(commit = true) {
            putBoolean(KEY_CLOCK_CHANGED, changed)
            if (signature != null) {
                putString(KEY_SIGNATURE, signature)
            }
        }
    }

    private fun verifySignature(changed: Boolean, encodedSig: String): Boolean {
        val sigBytes = try {
            Base64.getDecoder().decode(encodedSig)
        } catch (_: IllegalArgumentException) {
            return false
        }
        return try {
            cipher.verifyHmac(HMAC_KEY_ALIAS, payloadFor(changed), sigBytes)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to verify clock integrity signature", e)
            false
        }
    }

    private fun payloadFor(changed: Boolean): ByteArray =
        "$PAYLOAD_DOMAIN:$changed".toByteArray(Charsets.UTF_8)

    private companion object {
        const val TAG = "ClockIntegrity"
        const val PREFS_NAME = "clock_integrity"
        const val KEY_CLOCK_CHANGED = "clock_changed"
        const val KEY_SIGNATURE = "clock_changed_hmac"
        const val HMAC_KEY_ALIAS = "internet_freiheit_clock_integrity_hmac_v1"
        const val PAYLOAD_DOMAIN = "clock_integrity:v1"
    }
}
