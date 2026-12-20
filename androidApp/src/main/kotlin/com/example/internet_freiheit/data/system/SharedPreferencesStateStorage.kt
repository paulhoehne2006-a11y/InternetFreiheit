package com.example.internet_freiheit.data.system

import android.content.SharedPreferences
import androidx.core.content.edit
import com.example.internet_freiheit.data.security.SignedStateStorage

/** [SignedStateStorage] in SharedPreferences: values and signature change in one editor commit. */
internal class SharedPreferencesStateStorage(private val prefs: SharedPreferences) : SignedStateStorage {

    override fun readAll(): Map<String, Any?> = prefs.all

    override fun write(
        keys: Collection<String>,
        values: Map<String, Any?>,
        signatureKey: String,
        signature: String,
        clearOthers: Boolean,
        commit: Boolean,
    ) {
        prefs.edit(commit = commit) {
            if (clearOthers) clear()
            for (key in keys) {
                when (val value = values[key]) {
                    null -> remove(key)
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is String -> putString(key, value)
                    else -> error("Unsupported value for $key: ${value::class.java.simpleName}")
                }
            }
            putString(signatureKey, signature)
        }
    }
}
