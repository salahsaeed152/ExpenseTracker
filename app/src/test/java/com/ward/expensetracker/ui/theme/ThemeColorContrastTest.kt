package com.ward.expensetracker.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeColorContrastTest {

    private val lightScheme = lightColorScheme(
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

    private val darkScheme = darkColorScheme(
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

    @Test
    fun lightColorScheme_allMeasuredTextPairsMeetWcagAa45To1() {
        val pairs = listOf(
            Triple("onBackground on background", lightScheme.onBackground, lightScheme.background),
            Triple("onSurface on surface", lightScheme.onSurface, lightScheme.surface),
            Triple("onSurface on background", lightScheme.onSurface, lightScheme.background),
            Triple("onSurface on surfaceVariant", lightScheme.onSurface, lightScheme.surfaceVariant),
            Triple("onSurfaceVariant on surface", lightScheme.onSurfaceVariant, lightScheme.surface),
            Triple("onSurfaceVariant on background", lightScheme.onSurfaceVariant, lightScheme.background),
            Triple("onSurfaceVariant on surfaceVariant", lightScheme.onSurfaceVariant, lightScheme.surfaceVariant),
            Triple("primary on surface", lightScheme.primary, lightScheme.surface),
            Triple("primary on background", lightScheme.primary, lightScheme.background),
            Triple("primary on surfaceVariant", lightScheme.primary, lightScheme.surfaceVariant),
            Triple("onPrimary on primary", lightScheme.onPrimary, lightScheme.primary),
            Triple("onPrimaryContainer on primaryContainer", lightScheme.onPrimaryContainer, lightScheme.primaryContainer),
            Triple("onSecondary on secondary", lightScheme.onSecondary, lightScheme.secondary),
            Triple("onSecondaryContainer on secondaryContainer", lightScheme.onSecondaryContainer, lightScheme.secondaryContainer),
            Triple("error on surface", lightScheme.error, lightScheme.surface),
            Triple("error on background", lightScheme.error, lightScheme.background),
            Triple("error on surfaceVariant", lightScheme.error, lightScheme.surfaceVariant),
            Triple("onErrorContainer on errorContainer", lightScheme.onErrorContainer, lightScheme.errorContainer)
        )

        pairs.forEach { (label, fg, bg) ->
            val ratio = contrastRatio(fg, bg)
            assertTrue(
                "Light palette pair '$label' failed WCAG AA (4.5:1): ratio=${"%.2f".format(ratio)}",
                ratio >= 4.5
            )
        }
    }

    @Test
    fun darkColorScheme_allMeasuredTextPairsMeetWcagAa45To1() {
        val pairs = listOf(
            Triple("onBackground on background", darkScheme.onBackground, darkScheme.background),
            Triple("onSurface on surface", darkScheme.onSurface, darkScheme.surface),
            Triple("onSurface on background", darkScheme.onSurface, darkScheme.background),
            Triple("onSurface on surfaceVariant", darkScheme.onSurface, darkScheme.surfaceVariant),
            Triple("onSurfaceVariant on surface", darkScheme.onSurfaceVariant, darkScheme.surface),
            Triple("onSurfaceVariant on background", darkScheme.onSurfaceVariant, darkScheme.background),
            Triple("onSurfaceVariant on surfaceVariant", darkScheme.onSurfaceVariant, darkScheme.surfaceVariant),
            Triple("primary on surface", darkScheme.primary, darkScheme.surface),
            Triple("primary on background", darkScheme.primary, darkScheme.background),
            Triple("primary on surfaceVariant", darkScheme.primary, darkScheme.surfaceVariant),
            Triple("onPrimary on primary", darkScheme.onPrimary, darkScheme.primary),
            Triple("onPrimaryContainer on primaryContainer", darkScheme.onPrimaryContainer, darkScheme.primaryContainer),
            Triple("onSecondary on secondary", darkScheme.onSecondary, darkScheme.secondary),
            Triple("onSecondaryContainer on secondaryContainer", darkScheme.onSecondaryContainer, darkScheme.secondaryContainer),
            Triple("error on surface", darkScheme.error, darkScheme.surface),
            Triple("error on background", darkScheme.error, darkScheme.background),
            Triple("error on surfaceVariant", darkScheme.error, darkScheme.surfaceVariant),
            Triple("onErrorContainer on errorContainer", darkScheme.onErrorContainer, darkScheme.errorContainer)
        )

        pairs.forEach { (label, fg, bg) ->
            val ratio = contrastRatio(fg, bg)
            assertTrue(
                "Dark palette pair '$label' failed WCAG AA (4.5:1): ratio=${"%.2f".format(ratio)}",
                ratio >= 4.5
            )
        }
    }

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val l1 = relativeLuminance(foreground)
        val l2 = relativeLuminance(background)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        val r = linearizeChannel(color.red.toDouble())
        val g = linearizeChannel(color.green.toDouble())
        val b = linearizeChannel(color.blue.toDouble())
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun linearizeChannel(channel: Double): Double =
        if (channel <= 0.04045) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)
}
