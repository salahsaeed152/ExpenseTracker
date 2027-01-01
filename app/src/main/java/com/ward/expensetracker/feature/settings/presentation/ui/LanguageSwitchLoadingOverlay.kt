package com.ward.expensetracker.feature.settings.presentation.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.BrandWalletLogo
import com.ward.expensetracker.ui.theme.AppBorder
import com.ward.expensetracker.ui.theme.AppElevation
import com.ward.expensetracker.ui.theme.AppShapes
import com.ward.expensetracker.ui.theme.AppSpacing
import com.ward.expensetracker.ui.theme.LocalBrandColors

/**
 * Native Jetpack Compose animated loading overlay shown while switching app language.
 * Follows the approved loading card design (light white/mint and matching dark teal/emerald variants):
 * centered wallet logo inside a rotating emerald-mint progress ring, localized message, and
 * animated horizontal progress bar underneath.
 */
@OptIn(ExperimentalAnimationApi::class)
@Composable
fun LanguageSwitchLoadingOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier,
    onOverlayEntered: () -> Unit = {}
) {
    BackHandler(enabled = visible) {}

    val currentOnOverlayEntered by rememberUpdatedState(onOverlayEntered)
    val visibilityTransition = updateTransition(
        targetState = visible,
        label = "language_switch_overlay_visibility"
    )

    LaunchedEffect(
        visibilityTransition.currentState,
        visibilityTransition.targetState,
        visibilityTransition.isRunning
    ) {
        if (visibilityTransition.targetState &&
            visibilityTransition.currentState &&
            !visibilityTransition.isRunning
        ) {
            currentOnOverlayEntered()
        }
    }

    visibilityTransition.AnimatedVisibility(
        visible = { it },
        enter = fadeIn(animationSpec = tween(durationMillis = 160)),
        exit = fadeOut(animationSpec = tween(durationMillis = 200)),
        modifier = modifier
    ) {
        val brandColors = LocalBrandColors.current
        val changingCd = stringResource(R.string.settings_changing_language_cd)
        val blockingInteractionSource = remember { MutableInteractionSource() }
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

        val infiniteTransition = rememberInfiniteTransition(label = "language_switch_loading")
        val ringRotation by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1100, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ring_rotation"
        )
        val auraScale by infiniteTransition.animateFloat(
            initialValue = 0.94f,
            targetValue = 1.04f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "aura_scale"
        )
        val barTravel by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1150, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "linear_travel"
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = changingCd
                }
                .testTag("language_switch_loading_overlay"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(brandColors.loadingScrim)
                    .clickable(
                        interactionSource = blockingInteractionSource,
                        indication = null,
                        onClick = {}
                    )
                    .clearAndSetSemantics {}
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = AppSpacing.Large),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier
                        .widthIn(min = 260.dp, max = 320.dp)
                        .fillMaxWidth()
                        .testTag("language_switch_loading_card"),
                    shape = AppShapes.Dialog,
                    shadowElevation = AppElevation.High,
                    border = BorderStroke(AppBorder.Thin, brandColors.loadingCardBorder)
                ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    brandColors.loadingCardTop,
                                    brandColors.loadingCardBottom
                                )
                            )
                        )
                        .padding(
                            horizontal = AppSpacing.Large,
                            vertical = AppSpacing.ExtraLarge
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier.size(92.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = auraScale
                                    scaleY = auraScale
                                }
                                .testTag("language_switch_circular_indicator")
                        ) {
                            val strokePx = 4.dp.toPx()
                            val diameter = size.minDimension - strokePx
                            val topLeft = Offset(
                                (size.width - diameter) / 2f,
                                (size.height - diameter) / 2f
                            )
                            val arcSize = Size(diameter, diameter)

                            drawCircle(
                                color = brandColors.loadingAura,
                                radius = size.minDimension * 0.44f
                            )

                            drawCircle(
                                color = brandColors.loadingTrack,
                                radius = diameter / 2f,
                                style = Stroke(width = strokePx)
                            )

                            rotate(degrees = ringRotation) {
                                drawArc(
                                    brush = Brush.sweepGradient(
                                        colors = listOf(
                                            brandColors.loadingAccentStart.copy(alpha = 0.08f),
                                            brandColors.loadingAccentStart,
                                            brandColors.loadingAccentEnd
                                        )
                                    ),
                                    startAngle = 0f,
                                    sweepAngle = 250f,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                                )
                            }
                        }

                        BrandWalletLogo(
                            size = 56.dp,
                            showTileBackground = true,
                            modifier = Modifier.testTag("language_switch_loading_logo")
                        )
                    }

                    Spacer(modifier = Modifier.height(AppSpacing.Large))

                    Text(
                        text = stringResource(R.string.settings_changing_language_message),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = brandColors.loadingMessage,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("language_switch_loading_message")
                    )

                    Spacer(modifier = Modifier.height(AppSpacing.Standard))

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(AppShapes.Pill)
                            .testTag("language_switch_linear_indicator")
                    ) {
                        val radius = size.height / 2f
                        drawRoundRect(
                            color = brandColors.loadingTrack,
                            cornerRadius = CornerRadius(radius, radius)
                        )

                        val segmentWidth = size.width * 0.42f
                        val startX = if (isRtl) {
                            size.width - (-segmentWidth + (size.width + segmentWidth) * barTravel) - segmentWidth
                        } else {
                            -segmentWidth + (size.width + segmentWidth) * barTravel
                        }
                        val clampedLeft = startX.coerceIn(0f, size.width)
                        val clampedRight = (startX + segmentWidth).coerceIn(0f, size.width)
                        val visibleWidth = clampedRight - clampedLeft

                        if (visibleWidth > 0f) {
                            drawRoundRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        brandColors.loadingAccentStart,
                                        brandColors.loadingAccentEnd
                                    ),
                                    startX = clampedLeft,
                                    endX = clampedRight
                                ),
                                topLeft = Offset(clampedLeft, 0f),
                                size = Size(visibleWidth, size.height),
                                cornerRadius = CornerRadius(radius, radius)
                            )
                        }
                    }
                }
            }
            }
        }
    }
}
