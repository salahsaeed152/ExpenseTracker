package com.ward.expensetracker.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Material 3 shape scale for ExpenseTracker.
 *
 * Aligns component defaults with the application's rounded geometry while keeping
 * `16.dp` as the standard card radius via [AppShapes.Card].
 */
val ExpenseTrackerShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

/**
 * Semantic shape tokens for shared ExpenseTracker UI components.
 *
 * Prefer these tokens over ad-hoc `RoundedCornerShape(...)` declarations in new and
 * refactored Composables.
 */
object AppShapes {
    /** Compact status and metadata badges. */
    val Badge: Shape = RoundedCornerShape(6.dp)

    /** Small controls such as compact chips and inline highlights. */
    val Compact: Shape = RoundedCornerShape(8.dp)

    /** Standard interactive controls such as banners, segmented items, and inputs. */
    val Control: Shape = RoundedCornerShape(12.dp)

    /** Standard surface cards and grouped list containers. */
    val Card: Shape = RoundedCornerShape(16.dp)

    /** Larger highlighted containers such as hero amount displays. */
    val Container: Shape = RoundedCornerShape(20.dp)

    /** Standard alert dialogs. */
    val Dialog: Shape = RoundedCornerShape(24.dp)

    /** Modal bottom sheets with rounded top corners. */
    val Sheet: Shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

    /** Fully rounded pill badges and indicators. */
    val Pill: Shape = RoundedCornerShape(50)
}
