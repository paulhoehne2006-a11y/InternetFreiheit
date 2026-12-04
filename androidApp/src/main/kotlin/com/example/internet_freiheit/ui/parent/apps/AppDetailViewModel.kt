package com.example.internet_freiheit.ui.parent.apps

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.engine.DefaultRules
import com.example.internet_freiheit.domain.model.AccessMode
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.AppRule
import com.example.internet_freiheit.domain.model.InstalledApp
import com.example.internet_freiheit.domain.model.TimeWindow
import com.example.internet_freiheit.domain.repository.AppRuleRepository
import com.example.internet_freiheit.domain.repository.EnforcementController
import com.example.internet_freiheit.domain.repository.InstalledAppRepository
import com.example.internet_freiheit.domain.repository.ProtectionSettingsRepository
import com.example.internet_freiheit.domain.repository.UsageRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.ui.common.UiMessage
import com.example.internet_freiheit.ui.common.UiMessageQueue
import com.example.internet_freiheit.ui.navigation.AppRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

data class AppDetailUiState(
    val isLoading: Boolean = true,
    val packageName: String,
    val app: InstalledApp? = null,
    val rule: AppRule? = null,
    val usedTodayMillis: Long = 0L,
    /** "Block all internet" is on: only always-allowed apps stay online. */
    val blockAllInternet: Boolean = false,
    val loadFailed: Boolean = false,
)

@HiltViewModel
class AppDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val installedApps: InstalledAppRepository,
    private val ruleRepository: AppRuleRepository,
    private val usageRepository: UsageRepository,
    private val enforcement: EnforcementController,
    private val protectionSettings: ProtectionSettingsRepository,
    private val clock: ClockSource,
) : ViewModel() {

    private val packageName: String = savedStateHandle.get<String>("packageName")
        ?: savedStateHandle.toRoute<AppRoute.AppDetail>().packageName
    private val writeMutex = Mutex()
    private val messageQueue = UiMessageQueue()

    val messages: StateFlow<UiMessage?> = messageQueue.current

    private val _uiState = MutableStateFlow(AppDetailUiState(packageName = packageName))
    val uiState: StateFlow<AppDetailUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        load()
        viewModelScope.launch {
            protectionSettings.settings.collect { settings ->
                _uiState.update { it.copy(blockAllInternet = settings.blockAllInternet) }
            }
        }
    }

    fun onMessageShown(id: Long) = messageQueue.shown(id)

    fun retry() {
        if (loadJob?.isActive == true) return
        _uiState.update { it.copy(isLoading = true, loadFailed = false) }
        load()
    }

    private fun load() {
        loadJob = viewModelScope.launch {
            try {
                val app = installedApps.getApp(packageName)
                val used = usageRepository.usageTodayMillis()[packageName] ?: 0L
                val defaultCreatedAt = clock.currentTimeMillis()
                ruleRepository.observeRule(packageName).collect { stored ->
                    val rule = stored ?: DefaultRules.forApp(packageName, app, defaultCreatedAt)
                    _uiState.update { state ->
                        if (writeMutex.isLocked && state.rule != null) {
                            state.copy(isLoading = false, loadFailed = false, app = app, usedTodayMillis = used)
                        } else {
                            state.copy(isLoading = false, loadFailed = false, app = app, rule = rule, usedTodayMillis = used)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Loading $packageName failed", e)
                _uiState.update { it.copy(isLoading = false, loadFailed = true) }
            }
        }
    }

    fun setAccessMode(mode: AccessMode) = updateRule { rule ->
        if (mode == AccessMode.TIME_WINDOW && rule.weekdayWindow == null && rule.weekendWindow == null) {
            rule.copy(accessMode = mode, weekdayWindow = DEFAULT_WEEKDAY_WINDOW, weekendWindow = DEFAULT_WEEKEND_WINDOW)
        } else {
            rule.copy(accessMode = mode)
        }
    }

    fun setWeekdayWindow(window: TimeWindow?) = updateRule { it.copy(weekdayWindow = window) }

    fun setWeekendWindow(window: TimeWindow?) = updateRule { it.copy(weekendWindow = window) }

    /** Turning the limit off also drops the weekend limit, which only refines it. */
    fun setDailyLimit(minutes: Int?) = updateRule {
        it.copy(dailyLimitMinutes = minutes, weekendDailyLimitMinutes = if (minutes == null) null else it.weekendDailyLimitMinutes)
    }

    fun setWeekendDailyLimit(minutes: Int?) = updateRule { it.copy(weekendDailyLimitMinutes = minutes) }

    fun setAlwaysAllowed(allowed: Boolean) = updateRule { it.copy(alwaysAllowed = allowed) }

    fun setInternetBlocked(blocked: Boolean) = updateRule { it.copy(internetBlocked = blocked) }

    fun setCategory(category: AppCategory) = updateRule { it.copy(category = category) }

    private fun updateRule(transform: (AppRule) -> AppRule) {
        viewModelScope.launch {
            writeMutex.withLock {
                val previous = _uiState.value.rule ?: return@withLock
                try {
                    val base = ruleRepository.getRule(packageName) ?: previous
                    val updated = transform(base).copy(updatedAtMillis = clock.currentTimeMillis())
                    _uiState.update { it.copy(rule = updated) }
                    ruleRepository.upsertRule(updated)
                    enforcement.refresh()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Updating rule for $packageName failed", e)
                    val restored = runCatching { ruleRepository.getRule(packageName) }.getOrNull() ?: previous
                    _uiState.update { it.copy(rule = restored) }
                    messageQueue.show(R.string.action_failed_message)
                }
            }
        }
    }

    companion object {
        private const val TAG = "AppDetail"
        val DEFAULT_WEEKDAY_WINDOW = TimeWindow.of(15, 0, 18, 0)
        val DEFAULT_WEEKEND_WINDOW = TimeWindow.of(10, 0, 19, 0)
        const val DEFAULT_DAILY_LIMIT_MINUTES = 60
    }
}
