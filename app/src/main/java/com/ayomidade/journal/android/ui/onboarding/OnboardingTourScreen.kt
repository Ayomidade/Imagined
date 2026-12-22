package com.ayomidade.journal.android.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.ui.components.VeloraGradientButton
import com.ayomidade.journal.android.ui.components.veloraAmbientBackground
import com.ayomidade.journal.android.ui.theme.LocalReducedMotion
import com.ayomidade.journal.android.ui.theme.OutlineDark
import com.ayomidade.journal.android.ui.theme.VeloraAmber
import com.ayomidade.journal.android.ui.theme.VeloraLavender
import com.ayomidade.journal.android.ui.theme.VeloraTextDark
import com.ayomidade.journal.android.ui.theme.VeloraTextMutedDark
import kotlinx.coroutines.launch

data class OnboardingTourCardSpec(
    val titleRes: Int,
    val bodyRes: Int,
    val illustration: TourCardIllustration,
    val illustrationCdRes: Int,
)

val ONBOARDING_TOUR_CARDS: List<OnboardingTourCardSpec> = listOf(
    OnboardingTourCardSpec(
        titleRes = R.string.tour_card_1_title,
        bodyRes = R.string.tour_card_1_body,
        illustration = TourCardIllustration.WRITE,
        illustrationCdRes = R.string.tour_card_1_illustration_cd,
    ),
    OnboardingTourCardSpec(
        titleRes = R.string.tour_card_2_title,
        bodyRes = R.string.tour_card_2_body,
        illustration = TourCardIllustration.FIND,
        illustrationCdRes = R.string.tour_card_2_illustration_cd,
    ),
    OnboardingTourCardSpec(
        titleRes = R.string.tour_card_3_title,
        bodyRes = R.string.tour_card_3_body,
        illustration = TourCardIllustration.PATTERNS,
        illustrationCdRes = R.string.tour_card_3_illustration_cd,
    ),
    OnboardingTourCardSpec(
        titleRes = R.string.tour_card_4_title,
        bodyRes = R.string.tour_card_4_body,
        illustration = TourCardIllustration.LETTERS,
        illustrationCdRes = R.string.tour_card_4_illustration_cd,
    ),
    OnboardingTourCardSpec(
        titleRes = R.string.tour_card_5_title,
        bodyRes = R.string.tour_card_5_body,
        illustration = TourCardIllustration.SAFE,
        illustrationCdRes = R.string.tour_card_5_illustration_cd,
    ),
    OnboardingTourCardSpec(
        titleRes = R.string.tour_card_6_title,
        bodyRes = R.string.tour_card_6_body,
        illustration = TourCardIllustration.PRIVATE,
        illustrationCdRes = R.string.tour_card_6_illustration_cd,
    ),
)

/**
 * Six-card skippable onboarding tour.
 * Shown once on first run after PIN setup and optional restore, replayable anytime from Settings.
 */
@Composable
fun OnboardingTourScreen(
    onSkip: () -> Unit,
    onFinishWriteFirstEntry: () -> Unit,
    onOpenBackupHealth: () -> Unit,
    onOpenPrivacyProof: () -> Unit,
    initialPage: Int = 0,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current
    val pagerState = rememberPagerState(
        initialPage = initialPage.coerceIn(0, ONBOARDING_TOUR_CARDS.lastIndex),
        pageCount = { ONBOARDING_TOUR_CARDS.size },
    )
    val currentPage = pagerState.currentPage
    val isLastPage = currentPage == ONBOARDING_TOUR_CARDS.lastIndex

    BackHandler(onBack = onSkip)

    fun goToPage(target: Int) {
        val safeTarget = target.coerceIn(0, ONBOARDING_TOUR_CARDS.lastIndex)
        scope.launch {
            if (reducedMotion) {
                pagerState.scrollToPage(safeTarget)
            } else {
                pagerState.animateScrollToPage(safeTarget, animationSpec = tween(durationMillis = 260))
            }
        }
    }

    val pageIndicatorCd = stringResource(
        R.string.tour_page_indicator_cd,
        currentPage + 1,
        ONBOARDING_TOUR_CARDS.size,
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .veloraAmbientBackground(animated = !reducedMotion)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("onboarding_tour_screen"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(
                    R.string.tour_step_counter,
                    currentPage + 1,
                    ONBOARDING_TOUR_CARDS.size,
                ),
                style = MaterialTheme.typography.labelLarge,
                color = VeloraLavender,
            )
            TextButton(
                onClick = onSkip,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("tour_skip_button"),
            ) {
                Text(
                    text = stringResource(R.string.tour_action_skip),
                    color = VeloraTextDark,
                )
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) { page ->
            val card = ONBOARDING_TOUR_CARDS[page]
            TourCardContent(
                card = card,
                pageIndex = page,
                onOpenBackupHealth = onOpenBackupHealth,
                onOpenPrivacyProof = onOpenPrivacyProof,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .semantics { contentDescription = pageIndicatorCd }
                    .testTag("tour_page_dots"),
            ) {
                repeat(ONBOARDING_TOUR_CARDS.size) { index ->
                    val active = index == currentPage
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(if (active) 24.dp else 8.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) VeloraAmber else VeloraTextMutedDark.copy(alpha = 0.45f),
                            ),
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (currentPage > 0) {
                    OutlinedButton(
                        onClick = { goToPage(currentPage - 1) },
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, OutlineDark),
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 50.dp)
                            .testTag("tour_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            tint = VeloraTextDark,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.tour_action_back),
                            color = VeloraTextDark,
                        )
                    }
                }

                VeloraGradientButton(
                    text = stringResource(
                        if (isLastPage) R.string.tour_action_write_first_entry else R.string.tour_action_next,
                    ),
                    onClick = {
                        if (isLastPage) {
                            onFinishWriteFirstEntry()
                        } else {
                            goToPage(currentPage + 1)
                        }
                    },
                    leadingIcon = if (isLastPage) null else Icons.AutoMirrored.Rounded.ArrowForward,
                    minHeight = 50.dp,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(if (isLastPage) "tour_finish_button" else "tour_next_button"),
                )
            }
        }
    }
}

@Composable
private fun TourCardContent(
    card: OnboardingTourCardSpec,
    pageIndex: Int,
    onOpenBackupHealth: () -> Unit,
    onOpenPrivacyProof: () -> Unit,
) {
    val illustrationCd = stringResource(card.illustrationCdRes)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = VeloraTextDark.copy(alpha = 0.05f),
            border = BorderStroke(1.dp, VeloraLavender.copy(alpha = 0.16f)),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                OnboardingTourIllustration(
                    kind = card.illustration,
                    size = 168.dp,
                    modifier = Modifier
                        .semantics { contentDescription = illustrationCd }
                        .testTag("tour_card_${pageIndex + 1}_illustration"),
                )
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = stringResource(card.titleRes),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = VeloraTextDark,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .semantics { heading() }
                        .testTag("tour_card_${pageIndex + 1}_title"),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(card.bodyRes),
                    style = MaterialTheme.typography.bodyLarge,
                    color = VeloraTextMutedDark,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("tour_card_${pageIndex + 1}_body"),
                )

                if (pageIndex == 4) {
                    Spacer(modifier = Modifier.height(20.dp))
                    OutlinedButton(
                        onClick = onOpenBackupHealth,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, VeloraLavender.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("tour_open_backup_health_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = VeloraLavender,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.tour_open_backup_health),
                            color = VeloraTextDark,
                        )
                    }
                } else if (pageIndex == 5) {
                    Spacer(modifier = Modifier.height(20.dp))
                    TextButton(
                        onClick = onOpenPrivacyProof,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("tour_open_privacy_proof_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.VerifiedUser,
                            contentDescription = null,
                            tint = VeloraAmber,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.tour_open_privacy_proof),
                            color = VeloraLavender,
                        )
                    }
                }
            }
        }
    }
}
