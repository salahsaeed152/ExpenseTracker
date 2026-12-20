package com.ward.expensetracker.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.ward.expensetracker.R

object AppRoutes {
    const val HOME = "home"
    const val ACCOUNTS = "accounts"
    const val ADD_TRANSACTION = "add_transaction"
}

enum class TopLevelDestination(
    val route: String,
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val iconRes: Int,
    val testTag: String
) {
    HOME(
        route = AppRoutes.HOME,
        labelRes = R.string.nav_home,
        iconRes = R.drawable.ic_home,
        testTag = "nav_home"
    ),
    ACCOUNTS(
        route = AppRoutes.ACCOUNTS,
        labelRes = R.string.nav_accounts,
        iconRes = R.drawable.ic_accounts,
        testTag = "nav_accounts"
    )
}
