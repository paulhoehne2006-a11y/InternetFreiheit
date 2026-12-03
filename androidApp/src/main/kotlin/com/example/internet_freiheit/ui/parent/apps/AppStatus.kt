package com.example.internet_freiheit.ui.parent.apps

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.AccessMode
import com.example.internet_freiheit.domain.model.AppRule
import com.example.internet_freiheit.ui.components.StatusBadge
import com.example.internet_freiheit.ui.theme.InternetFreiheitThemeExtras

enum class AppStatus { ESSENTIAL, ALWAYS_ALLOWED, ALLOWED, LIMITED, BLOCKED }

fun statusOf(rule: AppRule, isEssential: Boolean): AppStatus = when {
    isEssential -> AppStatus.ESSENTIAL
    rule.alwaysAllowed -> AppStatus.ALWAYS_ALLOWED
    rule.accessMode == AccessMode.BLOCKED -> AppStatus.BLOCKED
    rule.accessMode == AccessMode.TIME_WINDOW || rule.dailyLimitMinutes != null -> AppStatus.LIMITED
    else -> AppStatus.ALLOWED
}

@Composable
fun AppStatusBadge(status: AppStatus) {
    val colors = InternetFreiheitThemeExtras.statusColors
    when (status) {
        AppStatus.ESSENTIAL -> StatusBadge(
            text = stringResource(R.string.app_status_essential),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AppStatus.ALWAYS_ALLOWED -> StatusBadge(
            text = stringResource(R.string.app_status_always_allowed),
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        AppStatus.ALLOWED -> StatusBadge(
            text = stringResource(R.string.app_status_allowed),
            containerColor = colors.allowedContainer,
            contentColor = colors.onAllowedContainer,
        )
        AppStatus.LIMITED -> StatusBadge(
            text = stringResource(R.string.app_status_limited),
            containerColor = colors.limitedContainer,
            contentColor = colors.onLimitedContainer,
        )
        AppStatus.BLOCKED -> StatusBadge(
            text = stringResource(R.string.app_status_blocked),
            containerColor = colors.blockedContainer,
            contentColor = colors.onBlockedContainer,
        )
    }
}
