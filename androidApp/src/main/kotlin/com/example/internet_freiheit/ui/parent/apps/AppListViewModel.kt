package com.example.internet_freiheit.ui.parent.apps

import kotlinx.coroutines.CancellationException
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.internet_freiheit.domain.engine.DefaultRules
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.InstalledApp
import com.example.internet_freiheit.domain.repository.AppRuleRepository
import com.example.internet_freiheit.domain.repository.InstalledAppRepository
import com.example.internet_freiheit.domain.repository.UsageRepository
import com.example.internet_freiheit.domain.time.ClockSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.example.internet_freiheit.ui.common.WhileUiSubscribed
import javax.inject.Inject

/** List filters, each matching exactly the status shown on the rows. */
enum class AppFilter { ALL, BLOCKED, LIMITED, FREE, SYSTEM }

data class AppListItemUi(
    val packageName: String,
    val label: String,
    val category: AppCategory,
    val status: AppStatus,
    val usedTodayMillis: Long,
    val internetBlocked: Boolean,
)

data class AppListUiState(
    val isLoading: Boolean = true,
    /** The installed apps could not be read; the screen offers to try again. */
    val loadFailed: Boolean = false,
    val query: String = "",
    val filter: AppFilter = AppFilter.ALL,
    val items: List<AppListItemUi> = emptyList(),
)

@HiltViewModel
class AppListViewModel @Inject constructor(
    private val installedApps: InstalledAppRepository,
    ruleRepository: AppRuleRepository,
    private val usageRepository: UsageRepository,
    private val clock: ClockSource,
) : ViewModel() {

    private val apps = MutableStateFlow<List<InstalledApp>?>(null)
    private val loadFailed = MutableStateFlow(false)
    private val usage = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(AppFilter.ALL)

    val uiState: StateFlow<AppListUiState> = combine(
        apps,
        ruleRepository.observeRules(),
        usage,
        combine(query, filter, loadFailed, ::Triple),
    ) { installed, rules, usageMap, (currentQuery, currentFilter, failed) ->
        if (installed == null) {
            AppListUiState(isLoading = !failed, loadFailed = failed, query = currentQuery, filter = currentFilter)
        } else {
            val rulesByPackage = rules.associateBy { it.packageName }
            val now = clock.currentTimeMillis()
            val items = installed
                .filter { app ->
                    currentQuery.isBlank() ||
                        app.label.contains(currentQuery, ignoreCase = true) ||
                        app.packageName.contains(currentQuery, ignoreCase = true)
                }
                .mapNotNull { app ->
                    val rule = rulesByPackage[app.packageName] ?: DefaultRules.forApp(app.packageName, app, now)
                    val item = AppListItemUi(
                        packageName = app.packageName,
                        label = app.label,
                        category = rule.category,
                        status = statusOf(rule, app.isEssential),
                        usedTodayMillis = usageMap[app.packageName] ?: 0L,
                        internetBlocked = rule.internetBlocked,
                    )
                    val visible = when (currentFilter) {
                        AppFilter.ALL -> true
                        AppFilter.BLOCKED -> item.status == AppStatus.BLOCKED
                        AppFilter.LIMITED -> item.status == AppStatus.LIMITED
                        AppFilter.FREE -> item.status in FREE_STATUSES
                        AppFilter.SYSTEM -> app.isSystemApp
                    }
                    item.takeIf { visible }
                }
            AppListUiState(isLoading = false, query = currentQuery, filter = currentFilter, items = items)
        }
    }.stateIn(viewModelScope, WhileUiSubscribed, AppListUiState())

    /** Called on every resume of the screen, which also covers the first load. */
    fun refresh() {
        viewModelScope.launch {
            try {
                apps.value = installedApps.getLaunchableApps(forceRefresh = true)
                loadFailed.value = false
                usage.value = usageRepository.usageTodayMillis()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Loading apps failed", e)
                if (apps.value == null) loadFailed.value = true
            }
        }
    }

    private companion object {
        const val TAG = "AppList"
        val FREE_STATUSES = setOf(AppStatus.ALLOWED, AppStatus.ALWAYS_ALLOWED, AppStatus.ESSENTIAL)
    }

    fun onQueryChange(value: String) {
        query.value = value
    }

    fun onFilterChange(value: AppFilter) {
        filter.value = value
    }
}
