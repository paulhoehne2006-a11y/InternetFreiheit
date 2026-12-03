package com.example.internet_freiheit.ui.common

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.TimeWindow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** "1 Std. 05 Min.", "2 Std." or "12 Min."; rounds up to full minutes. Also used outside of Compose. */
fun Resources.durationText(millis: Long): String {
    val totalMinutes = ((millis + 59_999L) / 60_000L).coerceAtLeast(0L)
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours > 0 && minutes > 0 -> getString(R.string.duration_hours_minutes, hours, minutes)
        hours > 0 -> getString(R.string.duration_hours, hours)
        else -> getString(R.string.duration_minutes, minutes)
    }
}

@Composable
fun durationText(millis: Long): String = LocalResources.current.durationText(millis)

/** Usage time, rounded down: "1 Std. 05 Min." or "12 Min.". */
@Composable
fun usageText(millis: Long): String {
    val totalMinutes = (millis / 60_000L).coerceAtLeast(0L)
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) {
        stringResource(R.string.duration_hours_minutes, hours, minutes)
    } else {
        stringResource(R.string.duration_minutes, minutes)
    }
}

fun formatMinuteOfDay(minuteOfDay: Int): String =
    if (minuteOfDay >= TimeWindow.MINUTES_PER_DAY) {
        "24:00"
    } else {
        String.format(Locale.ROOT, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60)
    }

/** Local wall-clock time "HH:mm" of [epochMillis]. */
fun formatClockTime(epochMillis: Long): String =
    CLOCK_FORMAT.withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(epochMillis))

private val CLOCK_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

fun TimeWindow.format(): String = "${formatMinuteOfDay(startMinuteOfDay)} – ${formatMinuteOfDay(endMinuteOfDay)}"

@StringRes
fun AppCategory.labelRes(): Int = when (this) {
    AppCategory.COMMUNICATION -> R.string.category_communication
    AppCategory.LEARNING -> R.string.category_learning
    AppCategory.ENTERTAINMENT -> R.string.category_entertainment
    AppCategory.SOCIAL_MEDIA -> R.string.category_social_media
    AppCategory.BROWSER -> R.string.category_browser
    AppCategory.GAME -> R.string.category_game
    AppCategory.UTILITY -> R.string.category_utility
    AppCategory.SYSTEM -> R.string.category_system
    AppCategory.OTHER -> R.string.category_other
}

@StringRes
fun QuickMode.titleRes(): Int = when (this) {
    QuickMode.LEARNING -> R.string.mode_learning_title
    QuickMode.BEDTIME -> R.string.mode_bedtime_title
    QuickMode.PUNISHMENT -> R.string.mode_punishment_title
}

@StringRes
fun QuickMode.descriptionRes(): Int = when (this) {
    QuickMode.LEARNING -> R.string.mode_learning_description
    QuickMode.BEDTIME -> R.string.mode_bedtime_description
    QuickMode.PUNISHMENT -> R.string.mode_punishment_description
}
