package com.example.internet_freiheit.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Row of dots showing how many digits were entered.
 * Shakes whenever [errorEventId] changes to a value > 0.
 */
@Composable
fun PinIndicator(
    length: Int,
    filled: Int,
    errorEventId: Long,
    contentDescription: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
) {
    val shake = remember { Animatable(0f) }
    val shakePx = with(LocalDensity.current) { 12.dp.toPx() }
    LaunchedEffect(errorEventId) {
        if (errorEventId > 0) {
            shake.snapTo(0f)
            shake.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 420
                    -1f at 50
                    1f at 110
                    -0.8f at 170
                    0.8f at 230
                    -0.4f at 290
                    0.4f at 350
                },
            )
        }
    }

    Row(
        modifier = modifier
            .graphicsLayer { translationX = shake.value * shakePx }
            .semantics { this.contentDescription = contentDescription },
        horizontalArrangement = Arrangement.spacedBy(if (length > 4) 10.dp else 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(length) { index ->
            PinDot(isFilled = index < filled, isError = isError, isCompact = length > 4)
        }
    }
}

@Composable
private fun PinDot(isFilled: Boolean, isError: Boolean, isCompact: Boolean) {
    val colors = MaterialTheme.colorScheme
    val targetColor = when {
        isError -> colors.error
        isFilled -> colors.primary
        else -> colors.surfaceContainerHighest
    }
    val color by animateColorAsState(targetValue = targetColor, label = "pinDotColor")
    val scale by animateFloatAsState(
        targetValue = if (isFilled) 1f else 0.82f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 600f),
        label = "pinDotScale",
    )
    Box(
        modifier = Modifier
            .size(if (isCompact) 14.dp else 18.dp)
            .scale(scale)
            .background(color = color, shape = CircleShape)
            // Empty dots need a border that is clearly visible against the background (WCAG 1.4.11, >= 3:1).
            .border(width = 1.5.dp, color = colors.outline.copy(alpha = if (isFilled) 0f else 1f), shape = CircleShape),
    )
}

/**
 * Whether [current] is a wrong entry not yet answered with a shake and a vibration. [lastHandled]
 * survives a rotation, so an old error is not repeated; it may also be higher than [current] when a
 * fresh controller counts from zero again (e.g. after the app process was restored).
 */
fun isNewErrorEvent(lastHandled: Long, current: Long): Boolean = current > 0 && current != lastHandled
