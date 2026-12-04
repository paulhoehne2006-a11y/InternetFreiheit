package com.example.internet_freiheit.ui.parent.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.usecase.WeeklyReport
import com.example.internet_freiheit.ui.common.usageText
import com.example.internet_freiheit.ui.components.AppIcon

private const val DAYS_PER_WEEK = 7

/** Screen time, top apps, confirmed tasks and attempts to get around the rules of the last 7 days. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WeeklyReportCard(report: WeeklyReport, onOpenApp: (String) -> Unit) {
    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (report.hasUsageAccess) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Figure(usageText(report.totalMillis), stringResource(R.string.weekly_report_total))
                    Figure(usageText(report.totalMillis / DAYS_PER_WEEK), stringResource(R.string.weekly_report_daily_average))
                }
                report.topApps.forEach { app ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { onOpenApp(app.packageName) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(app.packageName, size = 28.dp)
                        Spacer(Modifier.size(12.dp))
                        Text(
                            app.label,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.size(12.dp))
                        Text(usageText(app.usedMillis), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                HorizontalDivider()
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                val tasksValue = if (report.dueTasks > 0) {
                    stringResource(R.string.weekly_report_tasks_ratio, report.confirmedTasks, report.dueTasks)
                } else {
                    report.confirmedTasks.toString()
                }
                Figure(tasksValue, stringResource(R.string.weekly_report_tasks))
                Figure(report.specialAllowances.toString(), stringResource(R.string.weekly_report_allowances))
                Figure(
                    report.tamperAttempts.toString(),
                    stringResource(R.string.weekly_report_attempts),
                    highlight = report.tamperAttempts > 0,
                )
            }
        }
    }
}

@Composable
private fun Figure(value: String, label: String, highlight: Boolean = false) {
    Column {
        Text(
            value,
            style = MaterialTheme.typography.titleLarge,
            color = if (highlight) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
