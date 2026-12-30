package com.ward.expensetracker.core.presentation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.ui.theme.AppSpacing
import com.ward.expensetracker.ui.theme.LocalBrandColors
import kotlinx.coroutines.launch

/**
 * Branded cold-start splash screen following the approved deep teal/emerald gradient mockup:
 * centered wallet icon mark, brand name, localized tagline, and subtle mint/emerald bottom waves.
 */
@Composable
fun BrandSplashScreen(
    modifier: Modifier = Modifier
) {
    val brandColors = LocalBrandColors.current
    val contentAlpha = remember { Animatable(0f) }
    val logoScale = remember { Animatable(0.90f) }

    LaunchedEffect(Unit) {
        launch {
            contentAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
            )
        }
        launch {
            logoScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        brandColors.splashGradientTop,
                        brandColors.splashGradientMiddle,
                        brandColors.splashGradientBottom
                    )
                )
            )
            .testTag("brand_splash_screen"),
        contentAlignment = Alignment.Center
    ) {
        // Subtle radial glow and curved mint/emerald bottom waves matching reference
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        brandColors.splashWaveSecondary.copy(alpha = 0.16f),
                        brandColors.splashGradientMiddle.copy(alpha = 0f)
                    ),
                    center = Offset(w * 0.5f, h * 0.44f),
                    radius = w * 0.52f
                ),
                center = Offset(w * 0.5f, h * 0.44f),
                radius = w * 0.52f
            )

            // Back subtle curved wave
            val backWave = Path().apply {
                moveTo(0f, h * 0.83f)
                cubicTo(
                    w * 0.28f, h * 0.77f,
                    w * 0.68f, h * 0.89f,
                    w, h * 0.80f
                )
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                path = backWave,
                color = brandColors.splashWavePrimary.copy(alpha = 0.16f)
            )

            // Front lower mint curved wave
            val frontWave = Path().apply {
                moveTo(0f, h * 0.89f)
                cubicTo(
                    w * 0.34f, h * 0.94f,
                    w * 0.70f, h * 0.84f,
                    w, h * 0.89f
                )
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                path = frontWave,
                color = brandColors.splashWaveSecondary.copy(alpha = 0.12f)
            )
        }

        Column(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = AppSpacing.Large)
                .graphicsLayer {
                    alpha = contentAlpha.value
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            BrandWalletLogo(
                size = 112.dp,
                showTileBackground = true,
                contentDescription = stringResource(R.string.splash_logo_cd),
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = logoScale.value
                        scaleY = logoScale.value
                    }
                    .testTag("brand_splash_logo")
            )

            Spacer(modifier = Modifier.height(AppSpacing.Large))

            Text(
                text = stringResource(R.string.splash_brand_name),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = brandColors.splashWordmark,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("brand_splash_title")
            )

            Spacer(modifier = Modifier.height(AppSpacing.Small))

            Text(
                text = stringResource(R.string.splash_tagline),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = brandColors.splashTagline,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("brand_splash_tagline")
            )
        }
    }
}
