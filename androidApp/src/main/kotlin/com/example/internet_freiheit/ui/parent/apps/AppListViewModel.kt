package com.example.internet_freiheit.ui.parent.apps

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.internet_freiheit.R
import com.example.internet_freiheit.di.DefaultDispatcher
import com.example.internet_freiheit.domain.engine.DefaultRules
import com.example.internet_freiheit.domain.model.AccessMode
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.AppRule
import com.example.internet_freiheit.domain.model.InstalledApp
import com.example.internet_freiheit.domain.repository.AppRuleRepository
import com.example.internet_freiheit.domain.repository.EnforcementController
import com.example.internet_freiheit.domain.repository.InstalledAppRepository
import com.example.internet_freiheit.domain.repository.UsageRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.ui.common.UiMessageQueue
import com.example.internet_freiheit.ui.common.WhileUiSubscribed
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/** List filters, each matching exactly the status shown on the rows. */
enum class AppFilter { ALL, BLOCKED, LIMITED, FREE, SYSTEM }

/** Sort orders for the parent app list. */
enum class AppSort { NAME, USAGE_TODAY, STATUS }

data class AppListItemUi(
    val packageName: String,
    val label: String,
    val category: AppCategory,
    val status: AppStatus,
    val usedTodayMillis: Long,
    val internetBlocked: Boolean,
    val isEssential: Boolean = false,
)

data class AppListUiState(
    val isLoading: Boolean = true,
    /** The installed apps could not be read; the screen offers to try again. */
    val loadFailed: Boolean = false,
    val query: String = "",
    val filter: AppFilter = AppFilter.ALL,
    val sort: AppSort = AppSort.NAME,
    val selectedCategory: AppCategory? = null,
    val selectedPackages: Set<String> = emptySet(),
    val items: List<AppListItemUi> = emptyList(),
)

@HiltViewModel
class AppListViewModel @Inject constructor(
    private val installedApps: InstalledAppRepository,
    private val ruleRepository: AppRuleRepository,
    private val usageRepository: UsageRepository,
    private val enforcement: EnforcementController,
    private val clock: ClockSource,
    /** Filtering and sorting hundreds of apps stays off the main thread; injected so tests control it. */
    @param:DefaultDispatcher private val computeDispatcher: CoroutineDispatcher,
) : ViewModel() {

    val messages = UiMessageQueue()

    private val apps = MutableStateFlow<List<InstalledApp>?>(null)
    private val loadFailed = MutableStateFlow(false)
    private val usage = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(AppFilter.ALL)
    private val sort = MutableStateFlow(AppSort.NAME)
    private val selectedCategory = MutableStateFlow<AppCategory?>(null)
    private val selectedPackages = MutableStateFlow<Set<String>>(emptySet())
    private var refreshJob: Job? = null
    private var lastUsageFetchMillis: Long = Long.MIN_VALUE

    @OptIn(FlowPreview::class)
    private val debouncedQuery: Flow<String> = query
        .debounce(SEARCH_DEBOUNCE_MILLIS)
        .onStart { emit(query.value) }
        .distinctUntilChanged()

    private val criteriaFlow: Flow<ListCriteria> = combine(
        debouncedQuery,
        filter,
        sort,
        selectedCategory,
        loadFailed,
        ::ListCriteria,
    )

    private val computedList: Flow<ComputedList> = combine(
        apps,
        ruleRepository.observeRules(),
        usage,
        criteriaFlow,
    ) { installed, rules, usageMap, criteria ->
        if (installed == null) {
            ComputedList(isLoading = !criteria.loadFailed, loadFailed = criteria.loadFailed, items = emptyList())
        } else {
            val rulesByPackage = rules.associateBy { it.packageName }
            val now = clock.currentTimeMillis()
            val filtered = installed
                .filter { app ->
                    criteria.query.isBlank() ||
                        app.label.contains(criteria.query, ignoreCase = true) ||
                        app.packageName.contains(criteria.query, ignoreCase = true)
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
                        isEssential = app.isEssential,
                    )
                    val visible = when (criteria.filter) {
                        AppFilter.ALL -> true
                        AppFilter.BLOCKED -> item.status == AppStatus.BLOCKED
                        AppFilter.LIMITED -> item.status == AppStatus.LIMITED
                        AppFilter.FREE -> item.status in FREE_STATUSES
                        AppFilter.SYSTEM -> app.isSystemApp
                    }
                    val categoryMatches = criteria.category == null || item.category == criteria.category
                    item.takeIf { visible && categoryMatches }
                }
            val sorted = when (criteria.sort) {
                AppSort.NAME -> filtered.sortedBy { it.label.lowercase(Locale.getDefault()) }
                AppSort.USAGE_TODAY -> filtered.sortedWith(
                    compareByDescending<AppListItemUi> { it.usedTodayMillis }
                        .thenBy { it.label.lowercase(Locale.getDefault()) },
                )
                AppSort.STATUS -> filtered.sortedWith(
                    compareBy<AppListItemUi> { it.status.sortRank() }
                        .thenBy { it.label.lowercase(Locale.getDefault()) },
                )
            }
            ComputedList(isLoading = false, loadFailed = false, items = sorted)
        }
    }.flowOn(computeDispatcher)

    val uiState: StateFlow<AppListUiState> = combine(
        computedList,
        combine(query, filter, sort, selectedCategory, selectedPackages, ::UiControls),
    ) { computed, controls ->
        AppListUiState(
            isLoading = computed.isLoading,
            loadFailed = computed.loadFailed,
            query = controls.query,
            filter = controls.filter,
            sort = controls.sort,
            selectedCategory = controls.selectedCategory,
            selectedPackages = controls.selectedPackages,
            items = computed.items,
        )
    }.stateIn(viewModelScope, WhileUiSubscribed, AppListUiState())

    /** Called on every resume (cached) or explicitly by Refresh/Retry with [forceRefresh] = true. */
    fun refresh(forceRefresh: Boolean = false) {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            try {
                val loadedApps = installedApps.getLaunchableApps(forceRefresh = forceRefresh)
                apps.value = loadedApps
                loadFailed.value = false
                val selectablePackages = loadedApps.filterNot { it.isEssential }.mapTo(HashSet()) { it.packageName }
                selectedPackages.update { current -> current.intersect(selectablePackages) }

                val now = clock.currentTimeMillis()
                val elapsed = now - lastUsageFetchMillis
                if (forceRefresh || lastUsageFetchMillis == Long.MIN_VALUE || elapsed < 0L || elapsed >= USAGE_CACHE_MILLIS) {
                    usage.value = usageRepository.usageTodayMillis()
                    lastUsageFetchMillis = now
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Loading apps failed", e)
                if (apps.value == null) loadFailed.value = true
            }
        }
    }

    fun onQueryChange(value: String) {
        query.value = value
    }

    fun onFilterChange(value: AppFilter) {
        filter.value = value
    }

    fun onSortChange(value: AppSort) {
        sort.value = value
    }

    fun onCategoryChange(category: AppCategory?) {
        selectedCategory.value = category
    }

    fun toggleSelection(packageName: String) {
        val app = apps.value?.firstOrNull { it.packageName == packageName }
        if (app?.isEssential == true) return
        selectedPackages.update { current ->
            if (packageName in current) current - packageName else current + packageName
        }
    }

    fun clearSelection() {
        selectedPackages.value = emptySet()
    }

    fun bulkBlock() {
        applyBulkUpdate(
            transform = { rule, now ->
                rule.copy(accessMode = AccessMode.BLOCKED, alwaysAllowed = false, updatedAtMillis = now)
            },
            onSuccess = { count -> messages.show(R.string.apps_bulk_blocked_message, count) },
        )
    }

    fun bulkAllow() {
        applyBulkUpdate(
            transform = { rule, now ->
                rule.copy(
                    accessMode = AccessMode.ALLOWED,
                    dailyLimitMinutes = null,
                    weekendDailyLimitMinutes = null,
                    updatedAtMillis = now,
                )
            },
            onSuccess = { count -> messages.show(R.string.apps_bulk_allowed_message, count) },
        )
    }

    fun bulkSetDailyLimit(minutes: Int?) {
        applyBulkUpdate(
            transform = { rule, now ->
                if (minutes != null) {
                    rule.copy(
                        accessMode = if (rule.accessMode == AccessMode.BLOCKED) AccessMode.ALLOWED else rule.accessMode,
                        alwaysAllowed = false,
                        dailyLimitMinutes = minutes,
                        updatedAtMillis = now,
                    )
                } else {
                    rule.copy(
                        dailyLimitMinutes = null,
                        weekendDailyLimitMinutes = null,
                        updatedAtMillis = now,
                    )
                }
            },
            onSuccess = { count ->
                if (minutes != null) {
                    messages.show(R.string.apps_bulk_limit_set_message, minutes, count)
                } else {
                    messages.show(R.string.apps_bulk_limit_cleared_message, count)
                }
            },
        )
    }

    fun bulkSetInternetBlocked(blocked: Boolean) {
        applyBulkUpdate(
            transform = { rule, now ->
                rule.copy(internetBlocked = blocked, updatedAtMillis = now)
            },
            onSuccess = { count ->
                messages.show(
                    if (blocked) R.string.apps_bulk_internet_blocked_message else R.string.apps_bulk_internet_allowed_message,
                    count,
                )
            },
        )
    }

    private fun applyBulkUpdate(
        transform: (AppRule, Long) -> AppRule,
        onSuccess: (count: Int) -> Unit,
    ) {
        val targets = selectedPackages.value
        if (targets.isEmpty()) return
        viewModelScope.launch {
            try {
                val installedByPackage = apps.value.orEmpty().associateBy { it.packageName }
                val now = clock.currentTimeMillis()
                val updated = targets.mapNotNull { pkg ->
                    val app = installedByPackage[pkg]
                    if (app?.isEssential == true) return@mapNotNull null
                    val existing = ruleRepository.getRule(pkg) ?: DefaultRules.forApp(pkg, app, now)
                    transform(existing, now)
                }
                if (updated.isEmpty()) {
                    clearSelection()
                    return@launch
                }
                ruleRepository.upsertRules(updated)
                enforcement.refresh()
                clearSelection()
                onSuccess(updated.size)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Bulk update failed", e)
                messages.show(R.string.action_failed_message)
            }
        }
    }

    private data class ListCriteria(
        val query: String,
        val filter: AppFilter,
        val sort: AppSort,
        val category: AppCategory?,
        val loadFailed: Boolean,
    )

    private data class ComputedList(
        val isLoading: Boolean,
        val loadFailed: Boolean,
        val items: List<AppListItemUi>,
    )

    private data class UiControls(
        val query: String,
        val filter: AppFilter,
        val sort: AppSort,
        val selectedCategory: AppCategory?,
        val selectedPackages: Set<String>,
    )

    private companion object {
        const val TAG = "AppList"
        const val SEARCH_DEBOUNCE_MILLIS = 150L
        const val USAGE_CACHE_MILLIS = 30_000L
        val FREE_STATUSES = setOf(AppStatus.ALLOWED, AppStatus.ALWAYS_ALLOWED, AppStatus.ESSENTIAL)

        fun AppStatus.sortRank(): Int = when (this) {
            AppStatus.BLOCKED -> 0
            AppStatus.LIMITED -> 1
            AppStatus.ALLOWED -> 2
            AppStatus.ALWAYS_ALLOWED -> 3
            AppStatus.ESSENTIAL -> 4
        }
    }
}
