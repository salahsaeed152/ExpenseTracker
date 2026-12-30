package com.ward.expensetracker.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.ward.expensetracker.R

object AppRoutes {
    const val HOME = "home"
    const val TRANSACTIONS = "transactions"
    const val ACCOUNTS = "accounts"
    const val REPORTS = "reports"
    const val ADD_TRANSACTION = "add_transaction"
    const val ACCOUNT_LEDGER = "account_ledger"
    const val SETTINGS = "settings"
    const val CATEGORIES = "categories"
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
    TRANSACTIONS(
        route = AppRoutes.TRANSACTIONS,
        labelRes = R.string.nav_transactions,
        iconRes = R.drawable.ic_transactions,
        testTag = "nav_transactions"
    ),
    ACCOUNTS(
        route = AppRoutes.ACCOUNTS,
        labelRes = R.string.nav_accounts,
        iconRes = R.drawable.ic_accounts,
        testTag = "nav_accounts"
    ),
    REPORTS(
        route = AppRoutes.REPORTS,
        labelRes = R.string.nav_reports,
        iconRes = R.drawable.ic_reports,
        testTag = "nav_reports"
    )
}
