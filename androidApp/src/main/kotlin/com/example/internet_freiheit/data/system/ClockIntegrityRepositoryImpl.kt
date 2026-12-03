package com.example.internet_freiheit.data.system

import android.content.Context
import androidx.core.content.edit
import com.example.internet_freiheit.domain.repository.ClockIntegrityRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ClockIntegrityRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context,
) : ClockIntegrityRepository {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val state = MutableStateFlow(prefs.getBoolean(KEY_CLOCK_CHANGED, false))

    override val clockChanged: StateFlow<Boolean> = state.asStateFlow()

    override fun markChanged() = set(true)

    override fun clear() = set(false)

    @Synchronized
    private fun set(changed: Boolean) {
        if (state.value == changed) return
        prefs.edit(commit = true) { putBoolean(KEY_CLOCK_CHANGED, changed) }
        state.value = changed
    }

    private companion object {
        const val PREFS_NAME = "clock_integrity"
        const val KEY_CLOCK_CHANGED = "clock_changed"
    }
}
