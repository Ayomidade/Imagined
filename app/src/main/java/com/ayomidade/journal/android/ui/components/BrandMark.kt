package com.ayomidade.journal.android.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Renders the abstract VELORA orbital emblem, preserving existing caller signatures.
 */
@Composable
fun BrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 72.dp,
    framed: Boolean = true,
    decorative: Boolean = false,
) {
    VeloraEmblem(
        modifier = modifier,
        size = size,
        framed = framed,
        decorative = decorative,
    )
}
