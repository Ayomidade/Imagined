package com.ayomidade.journal.android.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.ui.theme.BrandInk

/**
 * Renders the Ayomidade cream-page and amber-ribbon mark, optionally framed on a deep ink tile.
 */
@Composable
fun BrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 72.dp,
    framed: Boolean = true,
    decorative: Boolean = false,
) {
    val contentDescription = if (decorative) null else stringResource(R.string.brand_mark_cd)
    if (framed) {
        Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(size * 0.26f))
                .background(BrandInk),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = contentDescription,
                modifier = Modifier.size(size * 1.15f),
            )
        }
    } else {
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = contentDescription,
            modifier = modifier.size(size),
        )
    }
}
