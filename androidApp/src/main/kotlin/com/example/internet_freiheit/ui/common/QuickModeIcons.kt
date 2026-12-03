package com.example.internet_freiheit.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Block
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.internet_freiheit.domain.model.QuickMode

fun QuickMode.icon(): ImageVector = when (this) {
    QuickMode.LEARNING -> Icons.AutoMirrored.Outlined.MenuBook
    QuickMode.BEDTIME -> Icons.Outlined.Bedtime
    QuickMode.PUNISHMENT -> Icons.Outlined.Block
}
