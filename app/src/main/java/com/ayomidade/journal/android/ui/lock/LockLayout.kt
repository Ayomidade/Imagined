package com.ayomidade.journal.android.ui.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.ui.theme.BrandInk
import com.ayomidade.journal.android.ui.theme.InkContainerHigh
import com.ayomidade.journal.android.ui.theme.InkDeepest

/**
 * Calm deep-ink backdrop shared by onboarding, PIN setup, and the lock gate so the transition
 * from the splash screen feels seamless.
 */
fun Modifier.inkSanctuaryBackground(): Modifier = this
    .background(BrandInk)
    .drawBehind {
        val radius = size.maxDimension * 0.85f
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    InkContainerHigh.copy(alpha = 0.55f),
                    BrandInk,
                    InkDeepest.copy(alpha = 0.85f),
                ),
                center = Offset(size.width * 0.5f, size.height * 0.18f),
                radius = radius,
            ),
        )
    }

/**
 * Places the prompt and keypad vertically on portrait screens and side-by-side on short landscape
 * screens. Both layouts scroll smoothly for up to 200 percent font scaling.
 */
@Composable
fun AdaptivePinScaffold(
    modifier: Modifier = Modifier,
    backgroundColor: Color? = null,
    applyTopSafePadding: Boolean = true,
    header: @Composable ColumnScope.() -> Unit,
    keypad: @Composable (keySize: Dp) -> Unit,
) {
    val baseModifier = if (backgroundColor != null) {
        modifier.fillMaxSize().background(backgroundColor)
    } else {
        modifier.fillMaxSize().inkSanctuaryBackground()
    }
    val insetModifier = if (applyTopSafePadding) {
        Modifier.safeDrawingPadding()
    } else {
        Modifier.navigationBarsPadding()
    }

    BoxWithConstraints(
        modifier = baseModifier
            .then(insetModifier)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        val availableHeight = maxHeight
        val isWideCompactHeight = maxWidth >= 560.dp && availableHeight < 560.dp
        val keySize = if (availableHeight < 640.dp || isWideCompactHeight) 56.dp else 68.dp

        if (isWideCompactHeight) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 820.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f).widthIn(max = 360.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    content = header,
                )
                Spacer(modifier = Modifier.width(32.dp))
                Column(
                    modifier = Modifier.weight(1f).widthIn(max = 320.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    keypad(keySize)
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                header()
                Spacer(modifier = Modifier.height(if (availableHeight < 700.dp) 24.dp else 36.dp))
                keypad(keySize)
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}
