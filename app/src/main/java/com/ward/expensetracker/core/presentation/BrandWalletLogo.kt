package com.ward.expensetracker.core.presentation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.ui.theme.LocalBrandColors

/**
 * Vector-crisp fintech brand wallet mark matching the approved ExpenseTracker visual identity:
 * white rounded wallet, metallic gold coins, emerald growth chart arrow, on a deep teal-emerald
 * rounded tile (no embedded text).
 */
@Composable
fun BrandWalletLogo(
    modifier: Modifier = Modifier,
    size: Dp = 104.dp,
    showTileBackground: Boolean = true,
    contentDescription: String? = null
) {
    val brandColors = LocalBrandColors.current
    val semanticsModifier = if (contentDescription != null) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else {
        modifier
    }

    Box(
        modifier = semanticsModifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height

            if (showTileBackground) {
                val corner = w * 0.24f
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(brandColors.walletTileHighlight, brandColors.walletTileBg),
                        start = Offset.Zero,
                        end = Offset(w, h)
                    ),
                    cornerRadius = CornerRadius(corner, corner)
                )
                drawRoundRect(
                    color = brandColors.walletTileBorder.copy(alpha = 0.28f),
                    cornerRadius = CornerRadius(corner, corner),
                    style = Stroke(width = w * 0.018f)
                )
            }

            // Artwork coordinate space centered with generous margin inside tile
            val pad = if (showTileBackground) w * 0.19f else w * 0.08f
            val artLeft = pad
            val artTop = pad
            val artSize = w - pad * 2f

            // Back coin (right, slightly larger/higher)
            val rightCoinCenter = Offset(artLeft + artSize * 0.56f, artTop + artSize * 0.26f)
            val rightCoinRadius = artSize * 0.155f
            drawCircle(
                color = brandColors.coinGoldOuter,
                radius = rightCoinRadius,
                center = rightCoinCenter
            )
            drawCircle(
                color = brandColors.coinGoldInner,
                radius = rightCoinRadius * 0.74f,
                center = rightCoinCenter
            )
            drawCircle(
                color = brandColors.coinGoldRim,
                radius = rightCoinRadius,
                center = rightCoinCenter,
                style = Stroke(width = artSize * 0.018f)
            )

            // Front coin (left, slightly lower)
            val leftCoinCenter = Offset(artLeft + artSize * 0.37f, artTop + artSize * 0.30f)
            val leftCoinRadius = artSize * 0.145f
            drawCircle(
                color = brandColors.coinGoldOuter,
                radius = leftCoinRadius,
                center = leftCoinCenter
            )
            drawCircle(
                color = brandColors.coinGoldInner,
                radius = leftCoinRadius * 0.74f,
                center = leftCoinCenter
            )
            drawCircle(
                color = brandColors.coinGoldRim,
                radius = leftCoinRadius,
                center = leftCoinCenter,
                style = Stroke(width = artSize * 0.018f)
            )

            // Wallet outer shadow/fold depth
            val walletLeft = artLeft + artSize * 0.08f
            val walletTop = artTop + artSize * 0.28f
            val walletWidth = artSize * 0.76f
            val walletHeight = artSize * 0.58f
            val walletCorner = artSize * 0.10f

            // Dark teal pocket slit along top edge behind wallet front face
            drawRoundRect(
                color = brandColors.walletTileBg,
                topLeft = Offset(walletLeft + artSize * 0.07f, walletTop - artSize * 0.01f),
                size = Size(walletWidth - artSize * 0.16f, artSize * 0.08f),
                cornerRadius = CornerRadius(artSize * 0.03f, artSize * 0.03f)
            )

            // Subtle bottom shading under wallet body
            drawRoundRect(
                color = brandColors.walletShade,
                topLeft = Offset(walletLeft, walletTop + artSize * 0.025f),
                size = Size(walletWidth, walletHeight),
                cornerRadius = CornerRadius(walletCorner, walletCorner)
            )

            // Main white wallet body
            drawRoundRect(
                color = brandColors.walletWhite,
                topLeft = Offset(walletLeft, walletTop),
                size = Size(walletWidth, walletHeight),
                cornerRadius = CornerRadius(walletCorner, walletCorner)
            )

            // Top lip curve highlight for pocket fold
            drawRoundRect(
                color = brandColors.walletTileBg.copy(alpha = 0.85f),
                topLeft = Offset(walletLeft + artSize * 0.08f, walletTop + artSize * 0.035f),
                size = Size(walletWidth - artSize * 0.14f, artSize * 0.038f),
                cornerRadius = CornerRadius(artSize * 0.02f, artSize * 0.02f)
            )

            // Wallet clasp tab on right edge
            val claspWidth = artSize * 0.22f
            val claspHeight = artSize * 0.17f
            val claspLeft = walletLeft + walletWidth - claspWidth * 0.68f
            val claspTop = walletTop + walletHeight * 0.36f
            val claspRadius = claspHeight * 0.48f

            drawRoundRect(
                color = brandColors.walletTileBg,
                topLeft = Offset(claspLeft - artSize * 0.02f, claspTop - artSize * 0.018f),
                size = Size(claspWidth + artSize * 0.025f, claspHeight + artSize * 0.036f),
                cornerRadius = CornerRadius(claspRadius, claspRadius)
            )
            drawRoundRect(
                color = brandColors.walletWhite,
                topLeft = Offset(claspLeft, claspTop),
                size = Size(claspWidth, claspHeight),
                cornerRadius = CornerRadius(claspRadius, claspRadius)
            )
            drawCircle(
                color = brandColors.walletTileBg,
                radius = artSize * 0.032f,
                center = Offset(claspLeft + claspWidth * 0.38f, claspTop + claspHeight * 0.5f)
            )

            // Bright emerald growth chart upward zig-zag + arrow across lower-right corner
            val chartStart = Offset(artLeft + artSize * 0.40f, artTop + artSize * 0.90f)
            val chartPeak1 = Offset(artLeft + artSize * 0.58f, artTop + artSize * 0.71f)
            val chartDip = Offset(artLeft + artSize * 0.68f, artTop + artSize * 0.80f)
            val chartTip = Offset(artLeft + artSize * 0.90f, artTop + artSize * 0.57f)

            val chartPath = Path().apply {
                moveTo(chartStart.x, chartStart.y)
                lineTo(chartPeak1.x, chartPeak1.y)
                lineTo(chartDip.x, chartDip.y)
                lineTo(chartTip.x, chartTip.y)
            }
            drawPath(
                path = chartPath,
                brush = Brush.linearGradient(
                    colors = listOf(brandColors.growthEmerald, brandColors.growthMintHighlight),
                    start = chartStart,
                    end = chartTip
                ),
                style = Stroke(
                    width = artSize * 0.075f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            // Solid emerald arrowhead
            val arrowTip = Offset(artLeft + artSize * 0.96f, artTop + artSize * 0.51f)
            val arrowWingLeft = Offset(artLeft + artSize * 0.79f, artTop + artSize * 0.53f)
            val arrowWingBottom = Offset(artLeft + artSize * 0.94f, artTop + artSize * 0.68f)
            val arrowPath = Path().apply {
                moveTo(arrowTip.x, arrowTip.y)
                lineTo(arrowWingLeft.x, arrowWingLeft.y)
                lineTo(arrowWingBottom.x, arrowWingBottom.y)
                close()
            }
            drawPath(
                path = arrowPath,
                color = brandColors.growthEmerald
            )
        }
    }
}
