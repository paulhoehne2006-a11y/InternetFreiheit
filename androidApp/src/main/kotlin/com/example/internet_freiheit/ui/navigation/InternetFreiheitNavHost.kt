package com.example.internet_freiheit.ui.navigation

import androidx.compose.ui.Alignment
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.internet_freiheit.ui.auth.lock.PinLockRoute
import com.example.internet_freiheit.ui.auth.setup.PinSetupRoute
import com.example.internet_freiheit.ui.child.ChildHomeRoute
import com.example.internet_freiheit.ui.parent.ParentAreaRoute
import com.example.internet_freiheit.ui.parent.apps.AppDetailRoute
import com.example.internet_freiheit.ui.setup.SetupRoute

@Composable
fun InternetFreiheitNavHost(
    onRecoveryCodeVisibleChanged: (Boolean) -> Unit = {},
    rootViewModel: RootViewModel = hiltViewModel(),
) {
    val rootState by rootViewModel.rootState.collectAsStateWithLifecycle()
    val state = rootState
    if (state == null) {
        // Reading the encrypted PIN state can take a moment on a cold start.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center,
        ) { CircularProgressIndicator() }
        return
    }

    val navController = rememberNavController()
    val isUnlocked by rootViewModel.isParentUnlocked.collectAsStateWithLifecycle()
    val backStackEntry by navController.currentBackStackEntryAsState()

    // The parent session is the single source of truth for access to the parent area.
    LaunchedEffect(isUnlocked, state.isPinConfigured, state.isSetupCompleted, backStackEntry) {
        val entry = backStackEntry ?: return@LaunchedEffect
        val destination = entry.destination
        val inProtectedArea = destination.hasRoute<AppRoute.ParentArea>() ||
            destination.hasRoute<AppRoute.AppDetail>() ||
            // Before a PIN exists the assistant is open to anyone; afterwards only to the parent.
            (destination.hasRoute<AppRoute.Setup>() && state.isPinConfigured) ||
            (destination.hasRoute<AppRoute.PinSetup>() && entry.toRoute<AppRoute.PinSetup>().setupMode == PinSetupMode.CHANGE)
        when {
            !isUnlocked && inProtectedArea -> navController.navigateClearingBackStack(AppRoute.ChildHome)
            isUnlocked && destination.hasRoute<AppRoute.PinLock>() ->
                navController.navigateClearingBackStack(rootViewModel.parentHome(state.isSetupCompleted))
        }
    }

    NavHost(
        navController = navController,
        startDestination = state.startRoute,
        enterTransition = { fadeIn(animationSpec = tween(durationMillis = 240)) },
        exitTransition = { fadeOut(animationSpec = tween(durationMillis = 180)) },
    ) {
        composable<AppRoute.Setup> {
            // Defensively gate against a 1-frame flash of setup after process death before LaunchedEffect redirects.
            if (state.isPinConfigured && !isUnlocked) {
                ProtectedRoutePlaceholder()
            } else {
                SetupRoute(
                    onCreatePin = { navController.navigate(AppRoute.PinSetup.of(PinSetupMode.INITIAL)) },
                    onFinished = { navController.navigateClearingBackStack(AppRoute.ParentArea) },
                )
            }
        }
        composable<AppRoute.ChildHome> {
            ChildHomeRoute(onOpenParentArea = { navController.navigate(AppRoute.PinLock) { launchSingleTop = true } })
        }
        composable<AppRoute.PinSetup> { entry ->
            val mode = entry.toRoute<AppRoute.PinSetup>().setupMode
            if (mode == PinSetupMode.CHANGE && !isUnlocked) {
                ProtectedRoutePlaceholder()
            } else {
                PinSetupRoute(
                    onCompleted = {
                        when (mode) {
                            PinSetupMode.CHANGE -> navController.popBackStack()
                            PinSetupMode.INITIAL -> navController.navigateClearingBackStack(AppRoute.Setup)
                            PinSetupMode.RESET -> navController.navigateClearingBackStack(
                                rootViewModel.parentHome(state.isSetupCompleted),
                            )
                        }
                    },
                    onAborted = {
                        when (mode) {
                            PinSetupMode.CHANGE, PinSetupMode.INITIAL -> navController.popBackStack()
                            // Back to the PIN screen, where the recovery code can be entered again.
                            PinSetupMode.RESET -> navController.navigateClearingBackStack(AppRoute.PinLock)
                        }
                    },
                    onRecoveryCodeVisibleChanged = onRecoveryCodeVisibleChanged,
                )
            }
        }
        composable<AppRoute.PinLock> {
            PinLockRoute(
                onUnlocked = {},
                onRecoveryVerified = {
                    navController.navigateClearingBackStack(AppRoute.PinSetup.of(PinSetupMode.RESET))
                },
                onCancel = { if (!navController.popBackStack()) navController.navigateClearingBackStack(AppRoute.ChildHome) },
            )
        }
        composable<AppRoute.ParentArea> {
            if (!isUnlocked) {
                ProtectedRoutePlaceholder()
            } else {
                ParentAreaRoute(
                    onOpenApp = { packageName -> navController.navigate(AppRoute.AppDetail(packageName)) },
                    onChangePin = { navController.navigate(AppRoute.PinSetup.of(PinSetupMode.CHANGE)) },
                    onLock = rootViewModel::lock,
                )
            }
        }
        composable<AppRoute.AppDetail> {
            if (!isUnlocked) {
                ProtectedRoutePlaceholder()
            } else {
                AppDetailRoute(onBack = { navController.popBackStack() })
            }
        }
    }
}

/** Neutral placeholder shown on protected routes while the redirect to ChildHome is pending. */
@Composable
private fun ProtectedRoutePlaceholder() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    )
}

private fun NavHostController.navigateClearingBackStack(route: AppRoute) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}
