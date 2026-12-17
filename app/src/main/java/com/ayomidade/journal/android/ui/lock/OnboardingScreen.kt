package com.ayomidade.journal.android.ui.lock

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.ui.components.VeloraEmblem
import com.ayomidade.journal.android.ui.components.VeloraGradientButton
import com.ayomidade.journal.android.ui.components.VeloraIllustration
import com.ayomidade.journal.android.ui.components.VeloraIllustrationKind
import com.ayomidade.journal.android.ui.components.VeloraWordmark
import com.ayomidade.journal.android.ui.components.veloraAmbientBackground
import com.ayomidade.journal.android.ui.theme.LocalReducedMotion
import com.ayomidade.journal.android.ui.theme.VeloraLavender
import com.ayomidade.journal.android.ui.theme.VeloraTextDark
import com.ayomidade.journal.android.ui.theme.VeloraTextMutedDark
import kotlinx.coroutines.launch

private data class OnboardingPageData(
    val illustration: VeloraIllustrationKind,
    @StringRes val titleRes: Int,
    @StringRes val bodyRes: Int,
    @StringRes val footnoteRes: Int? = null,
)

private val OnboardingPages = listOf(
    OnboardingPageData(
        illustration = VeloraIllustrationKind.ONBOARDING_SPACE,
        titleRes = R.string.onboarding_page1_title,
        bodyRes = R.string.onboarding_page1_body,
    ),
    OnboardingPageData(
        illustration = VeloraIllustrationKind.ONBOARDING_CHAPTERS,
        titleRes = R.string.onboarding_page2_title,
        bodyRes = R.string.onboarding_page2_body,
    ),
    OnboardingPageData(
        illustration = VeloraIllustrationKind.ONBOARDING_PRIVACY,
        titleRes = R.string.onboarding_page3_title,
        bodyRes = R.string.onboarding_page3_body,
        footnoteRes = R.string.onboarding_page3_note,
    ),
)

@Composable
fun OnboardingScreen(
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pagerState = rememberPagerState(pageCount = { OnboardingPages.size })
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current
    val isLastPage = pagerState.currentPage == OnboardingPages.lastIndex

    Box(
        modifier = modifier
            .fillMaxSize()
            .veloraAmbientBackground(animated = true)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    VeloraEmblem(size = 28.dp, framed = false, decorative = true)
                    Spacer(modifier = Modifier.width(8.dp))
                    VeloraWordmark(
                        fontSize = 15.sp,
                        letterSpacing = 3.sp,
                        color = VeloraTextDark,
                    )
                }
                if (!isLastPage) {
                    TextButton(
                        onClick = onContinue,
                        modifier = Modifier.testTag("onboarding_skip_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_skip),
                            color = VeloraLavender,
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.height(48.dp))
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("onboarding_pager"),
            ) { pageIndex ->
                val page = OnboardingPages[pageIndex]
                OnboardingPageContent(page = page)
            }

            Spacer(modifier = Modifier.height(12.dp))

            val indicatorCd = stringResource(
                R.string.onboarding_page_indicator_cd,
                pagerState.currentPage + 1,
                OnboardingPages.size,
            )
            Row(
                modifier = Modifier
                    .semantics(mergeDescendants = true) { contentDescription = indicatorCd }
                    .testTag("onboarding_page_indicators"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(OnboardingPages.size) { index ->
                    val selected = index == pagerState.currentPage
                    val width by animateDpAsState(
                        targetValue = if (selected) 26.dp else 8.dp,
                        animationSpec = if (reducedMotion) snap() else spring(),
                        label = "indicator_width_$index",
                    )
                    val color by animateColorAsState(
                        targetValue = if (selected) VeloraLavender else VeloraTextMutedDark.copy(alpha = 0.35f),
                        animationSpec = if (reducedMotion) snap() else spring(),
                        label = "indicator_color_$index",
                    )
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(width)
                            .clip(CircleShape)
                            .background(color),
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            VeloraGradientButton(
                text = stringResource(
                    if (isLastPage) R.string.onboarding_cta else R.string.onboarding_continue,
                ),
                onClick = {
                    if (isLastPage) {
                        onContinue()
                    } else {
                        scope.launch {
                            val next = pagerState.currentPage + 1
                            if (reducedMotion) {
                                pagerState.scrollToPage(next)
                            } else {
                                pagerState.animateScrollToPage(next)
                            }
                        }
                    }
                },
                minHeight = 54.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .testTag("onboarding_continue_button"),
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun OnboardingPageContent(
    page: OnboardingPageData,
) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        val isWideShort = maxWidth >= 560.dp && maxHeight < 520.dp
        val illustrationSize = when {
            isWideShort -> 196.dp
            maxHeight < 480.dp -> 160.dp
            else -> 228.dp
        }

        if (isWideShort) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                VeloraIllustration(
                    kind = page.illustration,
                    size = illustrationSize,
                )
                Spacer(modifier = Modifier.width(32.dp))
                Column(
                    modifier = Modifier.weight(1f).widthIn(max = 380.dp),
                    horizontalAlignment = Alignment.Start,
                ) {
                    Text(
                        text = stringResource(page.titleRes),
                        style = MaterialTheme.typography.headlineLarge,
                        color = VeloraTextDark,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(page.bodyRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = VeloraTextMutedDark,
                    )
                    if (page.footnoteRes != null) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.brand_privacy_line),
                            style = MaterialTheme.typography.labelLarge,
                            color = VeloraLavender,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(page.footnoteRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = VeloraTextMutedDark.copy(alpha = 0.85f),
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 440.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                VeloraIllustration(
                    kind = page.illustration,
                    size = illustrationSize,
                )
                Spacer(modifier = Modifier.height(28.dp))
                Text(
                    text = stringResource(page.titleRes),
                    style = MaterialTheme.typography.displaySmall,
                    color = VeloraTextDark,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = stringResource(page.bodyRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = VeloraTextMutedDark,
                    textAlign = TextAlign.Center,
                )
                if (page.footnoteRes != null) {
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = stringResource(R.string.brand_privacy_line),
                        style = MaterialTheme.typography.labelLarge,
                        color = VeloraLavender,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(page.footnoteRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = VeloraTextMutedDark.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
