package com.ayomidade.journal.android.ui.lock

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.ui.components.VeloraPortraitAvatar
import com.ayomidade.journal.android.ui.components.VeloraWordmark
import com.ayomidade.journal.android.ui.components.veloraAmbientBackground
import com.ayomidade.journal.android.ui.theme.LocalReducedMotion
import com.ayomidade.journal.android.ui.theme.VeloraTextDark
import com.ayomidade.journal.android.ui.theme.VeloraTextMutedDark
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Brief animated cold-launch overlay shown right after the Android system splash screen.
 * Transitions smoothly into the active lock gate or onboarding screen and never reveals
 * unlocked journal content.
 */
@Composable
fun VeloraSplashOverlay(
    isReady: Boolean,
    onDismissed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = LocalReducedMotion.current
    val contentAlpha = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val contentScale = remember { Animatable(if (reducedMotion) 1f else 0.93f) }
    val overlayAlpha = remember { Animatable(1f) }
    var minDurationElapsed by remember { mutableStateOf(reducedMotion) }
    var skipRequested by remember { mutableStateOf(false) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            minDurationElapsed = true
            return@LaunchedEffect
        }
        launch {
            contentAlpha.animateTo(1f, animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing))
        }
        launch {
            contentScale.animateTo(1f, animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing))
        }
        delay(680L)
        minDurationElapsed = true
    }

    LaunchedEffect(isReady, minDurationElapsed, skipRequested, reducedMotion) {
        if (isReady && (minDurationElapsed || skipRequested)) {
            if (!reducedMotion) {
                overlayAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                )
            }
            onDismissed()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha.value }
            .veloraAmbientBackground(animated = true)
            .safeDrawingPadding()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { if (isReady) skipRequested = true },
            )
            .padding(horizontal = 32.dp)
            .testTag("velora_splash_overlay"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.graphicsLayer {
                alpha = contentAlpha.value
                scaleX = contentScale.value
                scaleY = contentScale.value
            },
        ) {
            VeloraPortraitAvatar(
                size = 112.dp,
                showGlowRing = true,
                decorative = false,
            )
            Spacer(modifier = Modifier.height(24.dp))
            VeloraWordmark(
                fontSize = 30.sp,
                letterSpacing = 6.sp,
                color = VeloraTextDark,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.brand_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = VeloraTextMutedDark,
                textAlign = TextAlign.Center,
            )
        }
    }
}
