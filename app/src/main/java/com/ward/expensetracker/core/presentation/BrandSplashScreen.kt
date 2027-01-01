package com.ward.expensetracker.core.presentation

import android.view.View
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.ui.theme.AppSpacing
import com.ward.expensetracker.ui.theme.LocalBrandColors

/**
 * Branded cold-start splash screen following the approved deep teal/emerald gradient mockup:
 * centered wallet icon mark, brand name, localized tagline, and subtle mint/emerald bottom waves.
 *
 * Renders immediately at full visual continuity so Android 12+ system splash exit cross-dissolves
 * smoothly without a second fade-in restart. Fires [onFirstFrameDrawn] strictly once after the
 * first draw pass finishes committing on the host view.
 */
@Composable
fun BrandSplashScreen(
    modifier: Modifier = Modifier,
    onFirstFrameDrawn: () -> Unit = {}
) {
    val brandColors = LocalBrandColors.current
    val hostView = LocalView.current
    val currentOnFirstFrameDrawn by rememberUpdatedState(onFirstFrameDrawn)
    val firstFrameSignal = remember(hostView) { FirstFrameDrawSignal(hostView) }

    DisposableEffect(firstFrameSignal) {
        onDispose {
            firstFrameSignal.cancel()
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
            .drawWithContent {
                drawContent()
                firstFrameSignal.notifyDrawn {
                    currentOnFirstFrameDrawn()
                }
            }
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
                .padding(horizontal = AppSpacing.Large),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            BrandWalletLogo(
                size = 112.dp,
                showTileBackground = true,
                contentDescription = stringResource(R.string.splash_logo_cd),
                modifier = Modifier.testTag("brand_splash_logo")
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

private class FirstFrameDrawSignal(private val hostView: View) {
    private var scheduled = false
    private var completed = false
    private var disposed = false
    private var pendingRunnable: Runnable? = null

    fun notifyDrawn(onCommitted: () -> Unit) {
        if (scheduled || completed || disposed) return
        scheduled = true
        val runnable = Runnable {
            pendingRunnable = null
            if (!disposed && !completed) {
                completed = true
                onCommitted()
            }
        }
        pendingRunnable = runnable
        hostView.post(runnable)
    }

    fun cancel() {
        disposed = true
        pendingRunnable?.let(hostView::removeCallbacks)
        pendingRunnable = null
    }
}
