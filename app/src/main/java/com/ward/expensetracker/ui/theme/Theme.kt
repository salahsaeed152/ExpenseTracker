package com.ward.expensetracker.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

@Immutable
data class BrandColors(
    val splashGradientTop: Color = SplashGradientTop,
    val splashGradientMiddle: Color = SplashGradientMiddle,
    val splashGradientBottom: Color = SplashGradientBottom,
    val splashWavePrimary: Color = SplashWavePrimary,
    val splashWaveSecondary: Color = SplashWaveSecondary,
    val splashWordmark: Color = SplashWordmarkWhite,
    val splashTagline: Color = SplashTaglineMint,
    val walletTileBg: Color = BrandWalletTileBg,
    val walletTileHighlight: Color = BrandWalletTileHighlight,
    val walletTileBorder: Color = BrandWalletTileBorder,
    val walletWhite: Color = BrandWalletWhite,
    val walletShade: Color = BrandWalletShade,
    val coinGoldOuter: Color = BrandCoinGoldOuter,
    val coinGoldInner: Color = BrandCoinGoldInner,
    val coinGoldRim: Color = BrandCoinGoldRim,
    val growthEmerald: Color = BrandGrowthEmerald,
    val growthMintHighlight: Color = BrandGrowthMintHighlight,
    val loadingScrim: Color = LoadingScrimLight,
    val loadingCardTop: Color = LoadingCardTopLight,
    val loadingCardBottom: Color = LoadingCardBottomLight,
    val loadingCardBorder: Color = LoadingCardBorderLight,
    val loadingTrack: Color = LoadingTrackLight,
    val loadingAccentStart: Color = LoadingAccentStartLight,
    val loadingAccentEnd: Color = LoadingAccentEndLight,
    val loadingMessage: Color = LoadingMessageLight,
    val loadingAura: Color = LoadingAuraLight
)

private val LightBrandColors = BrandColors()

private val DarkBrandColors = BrandColors(
    loadingScrim = LoadingScrimDark,
    loadingCardTop = LoadingCardTopDark,
    loadingCardBottom = LoadingCardBottomDark,
    loadingCardBorder = LoadingCardBorderDark,
    loadingTrack = LoadingTrackDark,
    loadingAccentStart = LoadingAccentStartDark,
    loadingAccentEnd = LoadingAccentEndDark,
    loadingMessage = LoadingMessageDark,
    loadingAura = LoadingAuraDark
)

val LocalBrandColors = staticCompositionLocalOf { LightBrandColors }

private val DarkColorScheme = darkColorScheme(
    primary = TealPrimaryDark,
    onPrimary = TealOnPrimaryDark,
    primaryContainer = TealPrimaryContainerDark,
    onPrimaryContainer = TealOnPrimaryContainerDark,
    secondary = TealSecondaryDark,
    onSecondary = TealOnSecondaryDark,
    secondaryContainer = TealSecondaryContainerDark,
    onSecondaryContainer = TealOnSecondaryContainerDark,
    background = TealBackgroundDark,
    onBackground = TealOnSurfaceDark,
    surface = TealSurfaceDark,
    onSurface = TealOnSurfaceDark,
    surfaceVariant = TealSurfaceVariantDark,
    onSurfaceVariant = TealOnSurfaceVariantDark,
    outline = TealOutlineDark,
    outlineVariant = TealOutlineVariantDark
)

private val LightColorScheme = lightColorScheme(
    primary = TealPrimary,
    onPrimary = TealOnPrimary,
    primaryContainer = TealPrimaryContainer,
    onPrimaryContainer = TealOnPrimaryContainer,
    secondary = TealSecondary,
    onSecondary = TealOnSecondary,
    secondaryContainer = TealSecondaryContainer,
    onSecondaryContainer = TealOnSecondaryContainer,
    background = TealBackgroundLight,
    onBackground = TealOnSurfaceLight,
    surface = TealSurfaceLight,
    onSurface = TealOnSurfaceLight,
    surfaceVariant = TealSurfaceVariantLight,
    onSurfaceVariant = TealOnSurfaceVariantLight,
    outline = TealOutlineLight,
    outlineVariant = TealOutlineVariantLight
)

@Composable
fun ExpenseTrackerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    val brandColors = if (darkTheme) DarkBrandColors else LightBrandColors

    CompositionLocalProvider(LocalBrandColors provides brandColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = ExpenseTrackerShapes,
            content = content
        )
    }
}