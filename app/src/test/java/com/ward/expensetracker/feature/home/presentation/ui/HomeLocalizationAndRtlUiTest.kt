package com.ward.expensetracker.feature.home.presentation.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import com.ward.expensetracker.core.presentation.localizedDateFormatter
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.categories.domain.model.StarterCategoryDefinitions
import com.ward.expensetracker.feature.home.presentation.viewmodel.HomeCurrencyTotalUiModel
import com.ward.expensetracker.feature.home.presentation.viewmodel.HomeTransactionAccountLabel
import com.ward.expensetracker.feature.home.presentation.viewmodel.HomeTransactionItemUiModel
import com.ward.expensetracker.feature.home.presentation.viewmodel.HomeTransactionTitle
import com.ward.expensetracker.feature.home.presentation.viewmodel.HomeTransactionType
import com.ward.expensetracker.feature.home.presentation.viewmodel.HomeUiState
import com.ward.expensetracker.feature.transactions.presentation.model.MoneyUiModel
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.FormatStyle
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomeLocalizationAndRtlUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "ar-w412dp-h915dp")
    fun arabicRtlHome_isolatesNegativeAndPositiveAmountsAndLocalizesStarterCategories() {
        val now = Instant.parse("2026-04-01T10:00:00Z")
        val uiState = HomeUiState(
            activeAccounts = listOf(
                AccountUiModel(
                    id = "acc-egp",
                    name = "حساب رئيسي",
                    type = AccountType.BANK,
                    currencyCode = "EGP",
                    currentBalanceDisplay = "-417,599.00 EGP"
                ),
                AccountUiModel(
                    id = "acc-sar",
                    name = "ريال",
                    type = AccountType.WALLET,
                    currencyCode = "SAR",
                    currentBalanceDisplay = "-1,000.00 SAR"
                )
            ),
            currencyTotals = listOf(
                HomeCurrencyTotalUiModel("EGP", "-417,599.00 EGP"),
                HomeCurrencyTotalUiModel("SAR", "-1,000.00 SAR")
            ),
            recentTransactions = listOf(
                HomeTransactionItemUiModel(
                    id = "tx-starter-exp",
                    type = HomeTransactionType.EXPENSE,
                    title = HomeTransactionTitle.Resolved("Food & Dining"),
                    accountLabel = HomeTransactionAccountLabel.Single("حساب رئيسي"),
                    amountDisplay = "-75.25 EGP",
                    note = null,
                    occurredAt = now,
                    categoryId = StarterCategoryDefinitions.EXPENSE_FOOD_ID
                ),
                HomeTransactionItemUiModel(
                    id = "tx-starter-inc",
                    type = HomeTransactionType.INCOME,
                    title = HomeTransactionTitle.Resolved("Salary"),
                    accountLabel = HomeTransactionAccountLabel.Single("ريال"),
                    amountDisplay = "+1,250.50 SAR",
                    note = null,
                    occurredAt = now.minusSeconds(60),
                    categoryId = StarterCategoryDefinitions.INCOME_SALARY_ID
                ),
                HomeTransactionItemUiModel(
                    id = "tx-custom",
                    type = HomeTransactionType.EXPENSE,
                    title = HomeTransactionTitle.Resolved("Health"),
                    accountLabel = HomeTransactionAccountLabel.Single("حساب رئيسي"),
                    amountDisplay = "-50.00 USD",
                    note = null,
                    occurredAt = now.minusSeconds(120),
                    categoryId = "custom-uuid-123"
                ),
                HomeTransactionItemUiModel(
                    id = "tx-transfer",
                    type = HomeTransactionType.TRANSFER,
                    title = HomeTransactionTitle.TransferDefault,
                    accountLabel = HomeTransactionAccountLabel.Transfer("ريال", "حساب رئيسي"),
                    amountDisplay = "100.00 USD",
                    secondaryAmountDisplay = "4,950.00 EGP",
                    note = null,
                    occurredAt = now.minusSeconds(180)
                )
            ),
            isLoading = false,
            hasObservedAccounts = true,
            hasObservedTransactions = true,
            hasObservedBalances = true
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    HomeContent(
                        uiState = uiState,
                        onAddTransaction = {},
                        onOpenAccounts = {},
                        onOpenTransactions = {},
                        onRetry = {},
                        onDismissError = {},
                        onDismissCategoryWarning = {},
                        onDismissBalancesWarning = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("home_currency_total_EGP")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("home_currency_total_SAR")
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag("home_account_card_acc-egp")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("home_account_balance_acc-egp", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals(ltrIsolate("-417,599.00 EGP"))
        composeRule.onAllNodesWithText(ltrIsolate("-417,599.00 EGP")).assertCountEquals(2)

        composeRule.onNodeWithTag("home_account_card_acc-sar")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("home_account_balance_acc-sar", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals(ltrIsolate("-1,000.00 SAR"))
        composeRule.onAllNodesWithText(ltrIsolate("-1,000.00 SAR")).assertCountEquals(2)

        composeRule.onNodeWithTag("home_transaction_row_tx-starter-exp").performScrollTo()
        composeRule.onNodeWithText("الطعام والمطاعم").assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("-75.25 EGP")).assertIsDisplayed()

        composeRule.onNodeWithTag("home_transaction_row_tx-starter-inc").performScrollTo()
        composeRule.onNodeWithText("الراتب").assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("+1,250.50 SAR")).assertIsDisplayed()

        composeRule.onNodeWithTag("home_transaction_row_tx-custom").performScrollTo()
        composeRule.onNodeWithText("Health").assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("-50.00 USD")).assertIsDisplayed()

        composeRule.onNodeWithTag("home_transaction_row_tx-transfer").performScrollTo()
        composeRule.onNodeWithText("← ${ltrIsolate("4,950.00 EGP")}").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w412dp-h915dp")
    fun englishHome_formatsTypedAmountsDatesAndPluralCount() {
        val previousTz = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        try {
            val instant = Instant.parse("2026-12-25T10:00:00Z")
            val uiState = typedLocalizationHomeState(instant)
            val expectedDate = localizedDateFormatter(
                locale = Locale.ENGLISH,
                zoneId = ZoneId.of("UTC"),
                style = FormatStyle.LONG
            ).format(instant)

            composeRule.setContent {
                ExpenseTrackerTheme {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        HomeContent(
                            uiState = uiState,
                            onAddTransaction = {},
                            onOpenAccounts = {},
                            onOpenTransactions = {},
                            onRetry = {},
                            onDismissError = {},
                            onDismissCategoryWarning = {},
                            onDismissBalancesWarning = {}
                        )
                    }
                }
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("home_currency_total_EGP")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onAllNodesWithText(ltrIsolate("1,250.50 EGP")).assertCountEquals(2)

            composeRule.onNodeWithTag("home_currency_total_SAR")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onAllNodesWithText(ltrIsolate("-1,000.00 SAR")).assertCountEquals(2)

            composeRule.onNodeWithText("3 active").assertIsDisplayed()

            composeRule.onNodeWithTag("home_account_card_acc-egp")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("home_account_balance_acc-egp", useUnmergedTree = true)
                .assertIsDisplayed()
                .assertTextEquals(ltrIsolate("1,250.50 EGP"))

            composeRule.onNodeWithTag("home_account_card_acc-sar")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("home_account_balance_acc-sar", useUnmergedTree = true)
                .assertIsDisplayed()
                .assertTextEquals(ltrIsolate("-1,000.00 SAR"))

            composeRule.onNodeWithTag("home_transaction_row_tx-exp").performScrollTo()
            composeRule.onNodeWithText("Food & Dining").assertIsDisplayed()
            composeRule.onNodeWithText("Main Cash · $expectedDate").assertIsDisplayed()
            composeRule.onNodeWithText(ltrIsolate("-75.25 EGP")).assertIsDisplayed()

            composeRule.onNodeWithTag("home_transaction_row_tx-inc").performScrollTo()
            composeRule.onNodeWithText("Salary").assertIsDisplayed()
            composeRule.onNodeWithText(ltrIsolate("+1,250.50 SAR")).assertIsDisplayed()

            composeRule.onNodeWithTag("home_transaction_row_tx-transfer").performScrollTo()
            composeRule.onNodeWithText(ltrIsolate("100.00 USD")).assertIsDisplayed()
            composeRule.onNodeWithText("→ ${ltrIsolate("4,950.00 EGP")}").assertIsDisplayed()
        } finally {
            TimeZone.setDefault(previousTz)
        }
    }

    @Test
    @Config(qualifiers = "ar-w412dp-h915dp")
    fun arabicRtlHome_formatsArabicIndicNumeralsSeparatorsDatesAndPlurals() {
        val previousTz = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        try {
            val instant = Instant.parse("2026-12-25T10:00:00Z")
            val uiState = typedLocalizationHomeState(instant)
            val expectedArabicDate = localizedDateFormatter(
                locale = Locale.forLanguageTag("ar"),
                zoneId = ZoneId.of("UTC"),
                style = FormatStyle.LONG
            ).format(instant)

            assertFalse(
                "Arabic LONG date should not contain ASCII digits: $expectedArabicDate",
                expectedArabicDate.any { it in '0'..'9' }
            )
            assertTrue(
                "Arabic LONG date should contain Arabic month name and day: $expectedArabicDate",
                expectedArabicDate.contains("ديسمبر") && expectedArabicDate.contains("٢٥")
            )

            composeRule.setContent {
                ExpenseTrackerTheme {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        HomeContent(
                            uiState = uiState,
                            onAddTransaction = {},
                            onOpenAccounts = {},
                            onOpenTransactions = {},
                            onRetry = {},
                            onDismissError = {},
                            onDismissCategoryWarning = {},
                            onDismissBalancesWarning = {}
                        )
                    }
                }
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("home_currency_total_EGP")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onAllNodesWithText(ltrIsolate("١\u066C٢٥٠\u066B٥٠ EGP"))
                .assertCountEquals(2)

            composeRule.onNodeWithTag("home_currency_total_SAR")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onAllNodesWithText(ltrIsolate("-١\u066C٠٠٠\u066B٠٠ SAR"))
                .assertCountEquals(2)

            composeRule.onNodeWithText("٣ حسابات نشطة").assertIsDisplayed()

            composeRule.onNodeWithTag("home_account_card_acc-egp")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("home_account_balance_acc-egp", useUnmergedTree = true)
                .assertIsDisplayed()
                .assertTextEquals(ltrIsolate("١\u066C٢٥٠\u066B٥٠ EGP"))

            composeRule.onNodeWithTag("home_account_card_acc-sar")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("home_account_balance_acc-sar", useUnmergedTree = true)
                .assertIsDisplayed()
                .assertTextEquals(ltrIsolate("-١\u066C٠٠٠\u066B٠٠ SAR"))

            composeRule.onNodeWithTag("home_account_card_acc-usd")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("home_account_balance_acc-usd", useUnmergedTree = true)
                .assertIsDisplayed()
                .assertTextEquals(ltrIsolate("٥٠٠\u066B٠٠ USD"))

            composeRule.onNodeWithTag("home_transaction_row_tx-exp").performScrollTo()
            composeRule.onNodeWithText("الطعام والمطاعم").assertIsDisplayed()
            composeRule.onNodeWithText("Main Cash · $expectedArabicDate").assertIsDisplayed()
            composeRule.onNodeWithText(ltrIsolate("-٧٥\u066B٢٥ EGP")).assertIsDisplayed()

            composeRule.onNodeWithTag("home_transaction_row_tx-inc").performScrollTo()
            composeRule.onNodeWithText("الراتب").assertIsDisplayed()
            composeRule.onNodeWithText(ltrIsolate("+١\u066C٢٥٠\u066B٥٠ SAR")).assertIsDisplayed()

            composeRule.onNodeWithTag("home_transaction_row_tx-transfer").performScrollTo()
            composeRule.onNodeWithText(ltrIsolate("١٠٠\u066B٠٠ USD")).assertIsDisplayed()
            composeRule.onNodeWithText("← ${ltrIsolate("٤\u066C٩٥٠\u066B٠٠ EGP")}")
                .assertIsDisplayed()
        } finally {
            TimeZone.setDefault(previousTz)
        }
    }

    private fun typedLocalizationHomeState(instant: Instant): HomeUiState = HomeUiState(
        activeAccounts = listOf(
            AccountUiModel(
                id = "acc-egp",
                name = "Main Cash",
                type = AccountType.CASH,
                currencyCode = "EGP",
                currentBalanceDisplay = "LEGACY_BAL_EGP",
                currentBalance = MoneyUiModel(125_050L, Currency.EGP)
            ),
            AccountUiModel(
                id = "acc-sar",
                name = "Riyal",
                type = AccountType.WALLET,
                currencyCode = "SAR",
                currentBalanceDisplay = "LEGACY_BAL_SAR",
                currentBalance = MoneyUiModel(-100_000L, Currency.SAR)
            ),
            AccountUiModel(
                id = "acc-usd",
                name = "Dollar",
                type = AccountType.BANK,
                currencyCode = "USD",
                currentBalanceDisplay = "LEGACY_BAL_USD",
                currentBalance = MoneyUiModel(50_000L, Currency.USD)
            )
        ),
        currencyTotals = listOf(
            HomeCurrencyTotalUiModel(
                currencyCode = "EGP",
                totalDisplay = "LEGACY_TOT_EGP",
                total = MoneyUiModel(125_050L, Currency.EGP)
            ),
            HomeCurrencyTotalUiModel(
                currencyCode = "SAR",
                totalDisplay = "LEGACY_TOT_SAR",
                total = MoneyUiModel(-100_000L, Currency.SAR)
            )
        ),
        recentTransactions = listOf(
            HomeTransactionItemUiModel(
                id = "tx-exp",
                type = HomeTransactionType.EXPENSE,
                title = HomeTransactionTitle.Resolved("Food & Dining"),
                accountLabel = HomeTransactionAccountLabel.Single("Main Cash"),
                amountDisplay = "LEGACY_EXP",
                note = null,
                occurredAt = instant,
                categoryId = StarterCategoryDefinitions.EXPENSE_FOOD_ID,
                primaryMoney = MoneyUiModel(-7_525L, Currency.EGP),
                primaryPrefix = ""
            ),
            HomeTransactionItemUiModel(
                id = "tx-inc",
                type = HomeTransactionType.INCOME,
                title = HomeTransactionTitle.Resolved("Salary"),
                accountLabel = HomeTransactionAccountLabel.Single("Riyal"),
                amountDisplay = "LEGACY_INC",
                note = null,
                occurredAt = instant.minusSeconds(60),
                categoryId = StarterCategoryDefinitions.INCOME_SALARY_ID,
                primaryMoney = MoneyUiModel(125_050L, Currency.SAR),
                primaryPrefix = "+"
            ),
            HomeTransactionItemUiModel(
                id = "tx-transfer",
                type = HomeTransactionType.TRANSFER,
                title = HomeTransactionTitle.TransferDefault,
                accountLabel = HomeTransactionAccountLabel.Transfer("Dollar", "Main Cash"),
                amountDisplay = "LEGACY_TX_PRI",
                secondaryAmountDisplay = "LEGACY_TX_SEC",
                note = null,
                occurredAt = instant.minusSeconds(120),
                primaryMoney = MoneyUiModel(10_000L, Currency.USD),
                primaryPrefix = "",
                secondaryMoney = MoneyUiModel(495_000L, Currency.EGP)
            )
        ),
        isLoading = false,
        hasObservedAccounts = true,
        hasObservedTransactions = true,
        hasObservedBalances = true
    )
}
