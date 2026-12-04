package com.example.internet_freiheit.ui.parent.dashboard

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.internet_freiheit.R
import com.example.internet_freiheit.ui.common.usageText
import com.example.internet_freiheit.ui.components.AppIcon
import com.example.internet_freiheit.ui.theme.InternetFreiheitThemeExtras

private const val MINUTE = 60_000L
private const val WARNING_FRACTION = 0.8f

@Composable
internal fun UsageCard(usage: UsageSnapshot?, onOpenProtection: () -> Unit, onOpenApp: (String) -> Unit) {
    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when {
                usage == null -> CircularProgressIndicator(
                    modifier = Modifier
                        .size(28.dp)
                        .align(Alignment.CenterHorizontally),
                )
                !usage.hasAccess -> {
                    Text(stringResource(R.string.usage_access_missing), style = MaterialTheme.typography.bodyMedium)
                    FilledTonalButton(onClick = onOpenProtection) { Text(stringResource(R.string.action_set_up)) }
                }
                else -> UsageContent(usage, onOpenApp)
            }
        }
    }
}

@Composable
private fun UsageContent(usage: UsageSnapshot, onOpenApp: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(12.dp))
        Column {
            Text(stringResource(R.string.usage_screen_time_today), style = MaterialTheme.typography.bodyMedium)
            Text(usageText(usage.totalMillis), style = MaterialTheme.typography.headlineSmall)
        }
    }
    if (usage.topApps.isEmpty()) {
        Text(
            stringResource(R.string.usage_none_today),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    Text(
        stringResource(R.string.usage_chart_title),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    // One shared scale for all bars, so lengths are comparable; limits extend the scale if larger.
    val scaleMillis = usage.topApps.maxOf { item -> maxOf(item.usedMillis, (item.limitMinutes ?: 0) * MINUTE) }.coerceAtLeast(1L)
    usage.topApps.forEach { item -> UsageBarRow(item, scaleMillis, onClick = { onOpenApp(item.packageName) }) }
}

@Composable
private fun UsageBarRow(item: UsageItemUi, scaleMillis: Long, onClick: () -> Unit) {
    val limit = item.limitMinutes
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(item.packageName, size = 32.dp)
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row {
                Text(
                    item.label,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (limit != null) {
                        stringResource(R.string.usage_of_limit, usageText(item.usedMillis), limit)
                    } else {
                        usageText(item.usedMillis)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            UsageBar(
                fraction = item.usedMillis.toFloat() / scaleMillis,
                limitFraction = limit?.let { (it * MINUTE).toFloat() / scaleMillis },
                color = barColor(item),
            )
        }
    }
}

/** Thin bar with rounded data end on a recessive track; a tick marks the daily limit. */
@Composable
private fun UsageBar(fraction: Float, limitFraction: Float?, color: Color) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(BAR_HEIGHT),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .clip(BAR_SHAPE)
                .background(trackColor),
        )
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(BAR_SHAPE)
                .background(color),
        )
        if (limitFraction != null && limitFraction in 0f..1f) {
            Box(
                Modifier
                    .offset(x = (maxWidth - TICK_WIDTH) * limitFraction)
                    .width(TICK_WIDTH)
                    .fillMaxHeight()
                    .background(tickColor),
            )
        }
    }
}

@Composable
private fun barColor(item: UsageItemUi): Color {
    val colors = InternetFreiheitThemeExtras.statusColors
    val limit = item.limitMinutes ?: return MaterialTheme.colorScheme.primary
    if (limit == 0) return colors.blocked
    val used = item.usedMillis.toFloat() / (limit * MINUTE)
    return when {
        used >= 1f -> colors.blocked
        used >= WARNING_FRACTION -> colors.limited
        else -> colors.allowed
    }
}

private val BAR_HEIGHT = 8.dp
private val TICK_WIDTH = 2.dp
private val BAR_SHAPE = RoundedCornerShape(4.dp)
