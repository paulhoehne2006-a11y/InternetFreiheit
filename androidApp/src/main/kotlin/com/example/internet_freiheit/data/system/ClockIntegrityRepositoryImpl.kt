package com.example.internet_freiheit.data.system

import android.content.Context
import android.util.Log
import com.example.internet_freiheit.data.security.KeystoreCipher
import com.example.internet_freiheit.data.security.KeystoreStateSigner
import com.example.internet_freiheit.data.security.SignedKey
import com.example.internet_freiheit.data.security.SignedStateStore
import com.example.internet_freiheit.data.security.StateValueKind
import com.example.internet_freiheit.domain.repository.ClockIntegrityRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether the clock was set by hand, signed with a Keystore key. Fails closed: a value edited
 * outside the app, or one the Keystore cannot check right now, counts as "changed" until a parent
 * confirms the time. Only the edited value is stored that way; an unavailable Keystore just locks
 * for now (see [SignedStateStore]).
 */
@Singleton
class ClockIntegrityRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context,
    cipher: KeystoreCipher,
) : ClockIntegrityRepository {

    private val store = SignedStateStore(
        storage = SharedPreferencesStateStorage(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)),
        signer = KeystoreStateSigner(cipher, HMAC_KEY_ALIAS),
        keys = listOf(SignedKey(KEY_CLOCK_CHANGED, StateValueKind.BOOLEAN)),
        signatureKey = KEY_SIGNATURE,
        // Same bytes as before the shared store existed, so stored signatures stay valid.
        payload = { state -> "$PAYLOAD_DOMAIN:${state[KEY_CLOCK_CHANGED] as? Boolean ?: false}".toByteArray(Charsets.UTF_8) },
        onTampered = { mapOf(KEY_CLOCK_CHANGED to true) },
        log = { message, error -> Log.w(TAG, message, error) },
    )

    private val state = MutableStateFlow(load())

    override val clockChanged: StateFlow<Boolean> = state.asStateFlow()

    override fun markChanged() = set(true)

    override fun clear() = set(false)

    private fun load(): Boolean {
        val stored = store.snapshot()[KEY_CLOCK_CHANGED] as? Boolean ?: false
        return stored || !store.isVerified
    }

    @Synchronized
    private fun set(changed: Boolean) {
        if (state.value == changed) return
        store.edit(commit = true) { put(KEY_CLOCK_CHANGED, changed) }
        state.value = changed
    }

    private companion object {
        const val TAG = "ClockIntegrity"
        const val PREFS_NAME = "clock_integrity"
        const val KEY_CLOCK_CHANGED = "clock_changed"
        const val KEY_SIGNATURE = "clock_changed_hmac"
        const val HMAC_KEY_ALIAS = "internet_freiheit_clock_integrity_hmac_v1"
        const val PAYLOAD_DOMAIN = "clock_integrity:v1"
    }
}
