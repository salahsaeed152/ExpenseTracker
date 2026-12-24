package com.ward.expensetracker.ui.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Centralized spacing scale based primarily on an 8dp grid.
 *
 * [Compact] (4dp) and [Intermediate] (12dp) are intentional half-step exceptions for
 * dense metadata groups, segmented controls, and card list rhythm.
 */
object AppSpacing {
    val None: Dp = 0.dp
    val Compact: Dp = 4.dp
    val Small: Dp = 8.dp
    val Intermediate: Dp = 12.dp
    val Standard: Dp = 16.dp
    val Large: Dp = 24.dp
    val ExtraLarge: Dp = 32.dp
}

/**
 * Shared component sizing and accessibility touch-target tokens.
 */
object AppSize {
    /** Minimum accessible interactive target size (Material / Android guideline). */
    val MinTouchTarget: Dp = 48.dp

    /** Standard top app bar / screen header height. */
    val HeaderHeight: Dp = 64.dp

    /** Standard primary full-width action button height. */
    val PrimaryButtonHeight: Dp = 52.dp

    /** Standard compact icon size inside chips, badges, and metadata rows. */
    val IconSmall: Dp = 18.dp

    /** Standard functional icon size inside buttons and navigation controls. */
    val IconStandard: Dp = 24.dp

    /** Circular/rounded container size for transaction and category leading icons. */
    val IconBadgeContainer: Dp = 40.dp
}

/**
 * Shared outline and border width tokens.
 */
object AppBorder {
    /** Standard hairline border for outlined cards and dividers. */
    val Thin: Dp = 1.dp

    /** Emphasized border for active, focused, or error input containers. */
    val Focused: Dp = 1.5.dp
}

/**
 * Shared elevation levels aligned with Material 3 tonal/shadow hierarchy.
 */
object AppElevation {
    val None: Dp = 0.dp
    val Low: Dp = 1.dp
    val Medium: Dp = 3.dp
    val High: Dp = 6.dp
}
