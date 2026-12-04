package com.example.internet_freiheit.ui.components

import com.example.internet_freiheit.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Shared full-screen layout for PIN setup, PIN lock and recovery code entry. */
@Composable
fun PinEntryLayout(
    icon: ImageVector,
    title: String,
    subtitle: String,
    digitCount: Int,
    filledDigits: Int,
    errorEventId: Long,
    message: String?,
    isMessageError: Boolean,
    keypadEnabled: Boolean,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
    footer: @Composable () -> Unit = {},
) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(72.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(34.dp))
                    }
                }
                Spacer(Modifier.height(24.dp))
                AnimatedContent(
                    targetState = title to subtitle,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "pinHeader",
                ) { (currentTitle, currentSubtitle) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = currentTitle,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.semantics { heading() },
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = currentSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Spacer(Modifier.height(32.dp))
                PinIndicator(
                    length = digitCount,
                    filled = filledDigits,
                    errorEventId = errorEventId,
                    isError = isMessageError && message != null,
                    contentDescription = stringResource(R.string.pin_entered_digits, filledDigits, digitCount),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(top = 16.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    AnimatedContent(
                        targetState = message,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "pinMessage",
                    ) { currentMessage ->
                        if (currentMessage != null) {
                            Text(
                                text = currentMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isMessageError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                // Screen readers announce validation errors and status changes without focus.
                                modifier = Modifier.semantics {
                                    liveRegion = if (isMessageError) LiveRegionMode.Assertive else LiveRegionMode.Polite
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                NumericKeypad(enabled = keypadEnabled, onDigit = onDigit, onBackspace = onBackspace)
                Spacer(Modifier.height(20.dp))
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    footer()
                }
            }
        }
    }
}
