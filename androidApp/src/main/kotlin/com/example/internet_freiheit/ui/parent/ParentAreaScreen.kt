package com.example.internet_freiheit.ui.parent

import com.example.internet_freiheit.ui.common.LocalSnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import com.example.internet_freiheit.R
import com.example.internet_freiheit.ui.parent.apps.AppListTab
import com.example.internet_freiheit.ui.parent.dashboard.DashboardTab
import com.example.internet_freiheit.ui.parent.log.TamperLogTab
import com.example.internet_freiheit.ui.parent.protection.ProtectionTab
import com.example.internet_freiheit.ui.parent.tasks.TasksTab

enum class ParentTab(@param:StringRes val titleRes: Int, val icon: ImageVector) {
    OVERVIEW(R.string.tab_overview, Icons.Outlined.Dashboard),
    APPS(R.string.tab_apps, Icons.Outlined.Apps),
    TASKS(R.string.tab_tasks, Icons.Outlined.TaskAlt),
    PROTECTION(R.string.tab_protection, Icons.Outlined.Shield),
    LOG(R.string.tab_log, Icons.Outlined.History),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ParentAreaRoute(
    onOpenApp: (String) -> Unit,
    onChangePin: () -> Unit,
    onLock: () -> Unit,
) {
    var selectedTab by rememberSaveable { mutableStateOf(ParentTab.OVERVIEW) }
    val haptic = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }
    val saveableStateHolder = rememberSaveableStateHolder()
    // Back leads to the overview first instead of leaving the parent area from any tab.
    BackHandler(enabled = selectedTab != ParentTab.OVERVIEW) { selectedTab = ParentTab.OVERVIEW }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(selectedTab.titleRes)) },
                actions = {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            onLock()
                        },
                    ) {
                        Icon(Icons.Outlined.Lock, contentDescription = stringResource(R.string.parent_home_lock))
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                ParentTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = tab == selectedTab,
                        onClick = { selectedTab = tab },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(stringResource(tab.titleRes)) },
                    )
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            CompositionLocalProvider(LocalSnackbarHostState provides snackbarHostState) {
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "parentTab",
            ) { tab ->
                // Keeps scroll positions and other saveable state of each tab while another tab is shown.
                saveableStateHolder.SaveableStateProvider(tab.name) {
                    when (tab) {
                        ParentTab.OVERVIEW -> DashboardTab(
                            onOpenProtection = { selectedTab = ParentTab.PROTECTION },
                            onOpenTasks = { selectedTab = ParentTab.TASKS },
                            onOpenApp = onOpenApp,
                        )
                        ParentTab.APPS -> AppListTab(onOpenApp = onOpenApp)
                        ParentTab.TASKS -> TasksTab()
                        ParentTab.PROTECTION -> ProtectionTab(onChangePin = onChangePin)
                        ParentTab.LOG -> TamperLogTab()
                    }
                }
            }
            }
        }
    }
}
