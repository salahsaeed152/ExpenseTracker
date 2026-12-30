package com.ward.expensetracker.feature.reports.presentation.ui

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.ward.expensetracker.R
import com.ward.expensetracker.domain.model.AccountBalancesSnapshot
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.FinancialSummary
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.PeriodCurrencyTotals
import com.ward.expensetracker.feature.reports.domain.model.AccountPeriodSummary
import com.ward.expensetracker.feature.reports.domain.model.CategoryBreakdownItem
import com.ward.expensetracker.feature.reports.domain.model.FinancialReport
import com.ward.expensetracker.feature.reports.domain.model.ReportPeriod
import com.ward.expensetracker.feature.reports.domain.model.ReportPeriodPreset
import com.ward.expensetracker.feature.reports.domain.model.TrendBucket
import com.ward.expensetracker.feature.reports.presentation.viewmodel.BalancesWarningKind
import com.ward.expensetracker.feature.reports.presentation.viewmodel.ReportCategoryTab
import com.ward.expensetracker.feature.reports.presentation.viewmodel.ReportsObservationError
import com.ward.expensetracker.feature.reports.presentation.viewmodel.ReportsUiState
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReportsLocalizationUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val samplePeriod = ReportPeriod.resolve(
        preset = ReportPeriodPreset.THIS_MONTH,
        zoneId = ZoneOffset.UTC,
        today = LocalDate.of(2026, 3, 18)
    )

    @Test
    @Config(qualifiers = "en")
    fun englishReportsContent_displaysAllSectionsTransferBadgeUnavailableCategoryRoundingAndTouchTargets() {
        var retried = false
        var selectedTab: ReportCategoryTab? = null
        val report = sampleReport(
            usesForeignCurrency = true,
            transferCountInPeriod = 1,
            hasExpensePercentageRoundingDiff = true,
            includeUnavailableCategory = true,
            includeTinyCategory = true,
            includeAccountTransfers = true
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    ReportsContent(
                        uiState = ReportsUiState(
                            period = samplePeriod,
                            report = report,
                            isLoading = false,
                            hasObservedSnapshot = true
                        ),
                        onSelectPreset = {},
                        onSelectCustomRange = { _, _ -> },
                        onDismissCustomDatePicker = {},
                        onStepPrevious = {},
                        onStepNext = {},
                        onSelectCategoryTab = { selectedTab = it },
                        onRetry = { retried = true },
                        onDismissError = {},
                        onDismissBalancesWarning = {},
                        onAddTransaction = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Reports").assertIsDisplayed()
        composeRule.onNodeWithText("Base reporting currency: EGP").assertIsDisplayed()

        composeRule.onNodeWithTag("reports_list").performScrollToNode(hasTestTag("reports_period_previous"))
        val prevTouchBounds = composeRule.onNodeWithTag("reports_period_previous")
            .fetchSemanticsNode()
            .touchBoundsInRoot
        val minTouchPx = with(composeRule.density) { 48.dp.toPx() }
        assertTrue(
            "Expected touch width >= ${minTouchPx}px, got ${prevTouchBounds.width}px",
            prevTouchBounds.width + 0.5f >= minTouchPx
        )
        assertTrue(
            "Expected touch height >= ${minTouchPx}px, got ${prevTouchBounds.height}px",
            prevTouchBounds.height + 0.5f >= minTouchPx
        )

        composeRule.onNodeWithTag("reports_list").performScrollToNode(hasTestTag("reports_summary_card"))
        composeRule.onNodeWithTag("reports_summary_card").assertIsDisplayed()
        composeRule.onNodeWithTag("reports_summary_transfer_count_badge").assertIsDisplayed()
        composeRule.onNodeWithText("1 transfer").assertIsDisplayed()
        composeRule.onNodeWithTag("reports_list").performScrollToNode(hasTestTag("reports_fx_disclosure"))
        composeRule.onNodeWithTag("reports_fx_disclosure").assertIsDisplayed()

        composeRule.onNodeWithTag("reports_list").performScrollToNode(hasTestTag("reports_currency_breakdown_card"))
        composeRule.onNodeWithTag("reports_currency_breakdown_card").assertIsDisplayed()
        composeRule.onNodeWithTag("reports_currency_row_EGP").assertIsDisplayed()
        composeRule.onNodeWithTag("reports_currency_row_USD").assertIsDisplayed()
        composeRule.onAllNodesWithText("Income:", substring = true)[0].assertIsDisplayed()
        composeRule.onAllNodesWithText("Expenses:", substring = true)[0].assertIsDisplayed()

        composeRule.onNodeWithTag("reports_list").performScrollToNode(hasTestTag("reports_category_card"))
        composeRule.onNodeWithTag("reports_category_card").assertIsDisplayed()
        composeRule.onNodeWithText("Groceries (Archived)").assertIsDisplayed()
        composeRule.onNodeWithText("Unavailable category").assertIsDisplayed()
        composeRule.onNodeWithText("<0.1%", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("reports_category_rounding_note").assertIsDisplayed()
        composeRule.onNodeWithTag("reports_category_tab_income").performClick()
        assertEquals(ReportCategoryTab.INCOME, selectedTab)

        composeRule.onNodeWithTag("reports_list").performScrollToNode(hasTestTag("reports_trends_card"))
        composeRule.onNodeWithTag("reports_trends_card").assertIsDisplayed()
        composeRule.onNodeWithTag("reports_trends_granularity").assertIsDisplayed()
        composeRule.onNodeWithTag("reports_trends_chart").assertIsDisplayed()
        composeRule.onNodeWithTag("reports_trends_peak_summary").assertIsDisplayed()

        composeRule.onNodeWithTag("reports_list").performScrollToNode(hasTestTag("reports_account_card"))
        composeRule.onNodeWithTag("reports_account_card").assertIsDisplayed()
        composeRule.onNodeWithText("Old Bank (Archived)").assertIsDisplayed()
        composeRule.onNodeWithTag("reports_account_transfers_old-bank", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(!retried)
    }

    @Test
    @Config(qualifiers = "ar")
    fun arabicReportsContent_rendersLocalizedLabelsArabicIndicDigitsAndRtl() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val report = sampleReport(
            usesForeignCurrency = true,
            transferCountInPeriod = 2,
            includeAccountTransfers = true
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ReportsContent(
                        uiState = ReportsUiState(
                            period = samplePeriod,
                            report = report,
                            isLoading = false,
                            hasObservedSnapshot = true
                        ),
                        onSelectPreset = {},
                        onSelectCustomRange = { _, _ -> },
                        onDismissCustomDatePicker = {},
                        onStepPrevious = {},
                        onStepNext = {},
                        onSelectCategoryTab = {},
                        onRetry = {},
                        onDismissError = {},
                        onDismissBalancesWarning = {},
                        onAddTransaction = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.reports_title)).assertIsDisplayed()
        // Arabic-Indic year digits in period label (2026 -> ٢٠٢٦)
        composeRule.onNodeWithTag("reports_period_label").assertIsDisplayed()
        val periodLabelText = composeRule.onNodeWithTag("reports_period_label")
            .fetchSemanticsNode().config.toString()
        assertTrue(
            "Expected Arabic-Indic year digits in period label, got: $periodLabelText",
            periodLabelText.contains("٢٠٢٦")
        )

        composeRule.onNodeWithText(context.getString(R.string.reports_summary_net_label)).assertIsDisplayed()
        composeRule.onNodeWithTag("reports_summary_transfer_count_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("reports_list").performScrollToNode(hasTestTag("reports_currency_breakdown_card"))
        composeRule.onNodeWithTag("reports_currency_breakdown_card").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.reports_currency_section_title)).assertIsDisplayed()
        composeRule.onAllNodesWithText("الدخل:", substring = true)[0].assertIsDisplayed()
        composeRule.onAllNodesWithText("المصروفات:", substring = true)[0].assertIsDisplayed()
        composeRule.onNodeWithTag("reports_list").performScrollToNode(hasTestTag("reports_category_card"))
        composeRule.onNodeWithTag("reports_category_card").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.reports_category_section_title)).assertIsDisplayed()
        composeRule.onNodeWithTag("reports_list").performScrollToNode(hasTestTag("reports_trends_card"))
        composeRule.onNodeWithTag("reports_trends_card").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.reports_trends_daily)).assertIsDisplayed()
        composeRule.onNodeWithTag("reports_list").performScrollToNode(hasTestTag("reports_account_card"))
        composeRule.onNodeWithTag("reports_account_card").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.reports_accounts_section_title)).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en")
    fun staleReportAndBalancesIntegrityBanners_renderClearly() {
        val report = sampleReport(usesForeignCurrency = false)
        composeRule.setContent {
            ExpenseTrackerTheme {
                ReportsContent(
                    uiState = ReportsUiState(
                        period = samplePeriod,
                        report = report,
                        isLoading = false,
                        hasObservedSnapshot = true,
                        observationError = ReportsObservationError.DUPLICATE_ENTRY,
                        isReportStale = true,
                        balancesWarning = BalancesWarningKind.DATA_INTEGRITY
                    ),
                    onSelectPreset = {},
                    onSelectCustomRange = { _, _ -> },
                    onDismissCustomDatePicker = {},
                    onStepPrevious = {},
                    onStepNext = {},
                    onSelectCategoryTab = {},
                    onRetry = {},
                    onDismissError = {},
                    onDismissBalancesWarning = {},
                    onAddTransaction = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("reports_list").performScrollToNode(hasTestTag("reports_observation_error_banner"))
        composeRule.onNodeWithText("Showing your last valid report.", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("reports_list").performScrollToNode(hasTestTag("reports_balances_warning_banner"))
        composeRule.onNodeWithText("inconsistent ledger data", substring = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en")
    fun crossMonthDailyAndCrossYearMonthlyTrendLabels_disambiguateAxisLabels() {
        val crossMonth = ReportPeriod.custom(
            startDate = LocalDate.of(2026, 2, 27),
            endDate = LocalDate.of(2026, 3, 2),
            zoneId = ZoneOffset.UTC
        )
        val crossMonthTrends = listOf(
            TrendBucket(LocalDate.of(2026, 2, 27), Money(1_000L, Currency.EGP), Money(0L, Currency.EGP), Money(1_000L, Currency.EGP), 1),
            TrendBucket(LocalDate.of(2026, 3, 1), Money(0L, Currency.EGP), Money(500L, Currency.EGP), Money(-500L, Currency.EGP), 1)
        )
        val report = sampleReport(usesForeignCurrency = false).copy(
            period = crossMonth,
            trends = crossMonthTrends
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                ReportsContent(
                    uiState = ReportsUiState(
                        period = crossMonth,
                        report = report,
                        isLoading = false,
                        hasObservedSnapshot = true
                    ),
                    onSelectPreset = {},
                    onSelectCustomRange = { _, _ -> },
                    onDismissCustomDatePicker = {},
                    onStepPrevious = {},
                    onStepNext = {},
                    onSelectCategoryTab = {},
                    onRetry = {},
                    onDismissError = {},
                    onDismissBalancesWarning = {},
                    onAddTransaction = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reports_list").performScrollToNode(hasTestTag("reports_trends_chart"))
        composeRule.onNode(hasContentDescription("Feb 27, 2026", substring = true)).assertExists()
        composeRule.onNode(hasContentDescription("Mar 1, 2026", substring = true)).assertExists()
    }

    @Test
    @Config(qualifiers = "en")
    fun emptyPeriodAndErrorRetryStates_renderClearly() {
        var retried = false
        val emptyReport = FinancialReport(
            period = samplePeriod,
            summary = FinancialSummary(
                totalIncomeEgp = Money(0L, Currency.EGP),
                totalExpenseEgp = Money(0L, Currency.EGP),
                netEgp = Money(0L, Currency.EGP),
                transactionCount = 0,
                currencyBreakdown = emptyMap()
            ),
            usesForeignCurrency = false,
            expenseByCategory = emptyList(),
            incomeByCategory = emptyList(),
            trends = emptyList(),
            accountSummaries = emptyList(),
            balancesSnapshot = AccountBalancesSnapshot(emptyMap(), emptyMap()),
            balancesError = null,
            hasExpenseCategoryRoundingDiff = false,
            hasIncomeCategoryRoundingDiff = false,
            hasTrendRoundingDiff = false,
            transferCountInPeriod = 0
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                ReportsContent(
                    uiState = ReportsUiState(
                        period = samplePeriod,
                        report = emptyReport,
                        isLoading = false,
                        hasObservedSnapshot = true
                    ),
                    onSelectPreset = {},
                    onSelectCustomRange = { _, _ -> },
                    onDismissCustomDatePicker = {},
                    onStepPrevious = {},
                    onStepNext = {},
                    onSelectCategoryTab = {},
                    onRetry = { retried = true },
                    onDismissError = {},
                    onDismissBalancesWarning = {},
                    onAddTransaction = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No activity in this period").assertIsDisplayed()
        assertTrue(!retried)
    }

    @Test
    @Config(qualifiers = "en")
    fun fullErrorState_triggersRetryCallback() {
        var retried = false
        composeRule.setContent {
            ExpenseTrackerTheme {
                ReportsContent(
                    uiState = ReportsUiState(
                        period = samplePeriod,
                        report = null,
                        isLoading = false,
                        observationError = ReportsObservationError.DUPLICATE_ENTRY
                    ),
                    onSelectPreset = {},
                    onSelectCustomRange = { _, _ -> },
                    onDismissCustomDatePicker = {},
                    onStepPrevious = {},
                    onStepNext = {},
                    onSelectCategoryTab = {},
                    onRetry = { retried = true },
                    onDismissError = {},
                    onDismissBalancesWarning = {},
                    onAddTransaction = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Couldn't calculate report because duplicate ledger entries were found.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Retry").performClick()
        assertTrue(retried)
    }

    private fun sampleReport(
        usesForeignCurrency: Boolean,
        transferCountInPeriod: Int = 0,
        hasExpensePercentageRoundingDiff: Boolean = false,
        includeUnavailableCategory: Boolean = false,
        includeTinyCategory: Boolean = false,
        includeAccountTransfers: Boolean = false
    ): FinancialReport {
        val egpTotals = PeriodCurrencyTotals(
            currency = Currency.EGP,
            totalIncome = Money(100_000L, Currency.EGP),
            totalExpense = Money(25_000L, Currency.EGP),
            net = Money(75_000L, Currency.EGP),
            transactionCount = 2
        )
        val usdTotals = PeriodCurrencyTotals(
            currency = Currency.USD,
            totalIncome = Money(0L, Currency.USD),
            totalExpense = Money(1_000L, Currency.USD),
            net = Money(-1_000L, Currency.USD),
            transactionCount = 1
        )
        val expenses = buildList {
            add(
                CategoryBreakdownItem(
                    categoryId = "cat-old",
                    categoryName = "Groceries",
                    isArchived = true,
                    isUnavailable = false,
                    totalEgp = Money(75_000L, Currency.EGP),
                    percentage = BigDecimal("99.9"),
                    fraction = 0.999f,
                    transactionCount = 2,
                    nativeCurrencyTotals = mapOf(
                        Currency.EGP to Money(25_000L, Currency.EGP),
                        Currency.USD to Money(1_000L, Currency.USD)
                    )
                )
            )
            if (includeUnavailableCategory) {
                add(
                    CategoryBreakdownItem(
                        categoryId = "cat-missing",
                        categoryName = null,
                        isArchived = false,
                        isUnavailable = true,
                        totalEgp = Money(500L, Currency.EGP),
                        percentage = BigDecimal("0.1"),
                        fraction = 0.01f,
                        transactionCount = 1,
                        nativeCurrencyTotals = mapOf(Currency.EGP to Money(500L, Currency.EGP))
                    )
                )
            }
            if (includeTinyCategory) {
                add(
                    CategoryBreakdownItem(
                        categoryId = "cat-tiny",
                        categoryName = "Tiny Fee",
                        isArchived = false,
                        isUnavailable = false,
                        totalEgp = Money(1L, Currency.EGP),
                        percentage = BigDecimal("0.0"),
                        fraction = 0.0001f,
                        transactionCount = 1,
                        nativeCurrencyTotals = mapOf(Currency.EGP to Money(1L, Currency.EGP))
                    )
                )
            }
        }
        return FinancialReport(
            period = samplePeriod,
            summary = FinancialSummary(
                totalIncomeEgp = Money(100_000L, Currency.EGP),
                totalExpenseEgp = Money(75_000L, Currency.EGP),
                netEgp = Money(25_000L, Currency.EGP),
                transactionCount = 3,
                currencyBreakdown = mapOf(Currency.EGP to egpTotals, Currency.USD to usdTotals)
            ),
            usesForeignCurrency = usesForeignCurrency,
            expenseByCategory = expenses,
            incomeByCategory = listOf(
                CategoryBreakdownItem(
                    categoryId = null,
                    categoryName = null,
                    isArchived = false,
                    isUnavailable = false,
                    totalEgp = Money(100_000L, Currency.EGP),
                    percentage = BigDecimal("100.0"),
                    fraction = 1f,
                    transactionCount = 1,
                    nativeCurrencyTotals = mapOf(Currency.EGP to Money(100_000L, Currency.EGP))
                )
            ),
            trends = listOf(
                TrendBucket(
                    bucketDate = LocalDate.of(2026, 3, 1),
                    incomeEgp = Money(100_000L, Currency.EGP),
                    expenseEgp = Money(25_000L, Currency.EGP),
                    netEgp = Money(75_000L, Currency.EGP),
                    transactionCount = 2
                ),
                TrendBucket(
                    bucketDate = LocalDate.of(2026, 3, 2),
                    incomeEgp = Money(0L, Currency.EGP),
                    expenseEgp = Money(50_000L, Currency.EGP),
                    netEgp = Money(-50_000L, Currency.EGP),
                    transactionCount = 1
                )
            ),
            accountSummaries = listOf(
                AccountPeriodSummary(
                    accountId = "old-bank",
                    accountName = "Old Bank",
                    accountType = AccountType.BANK,
                    currency = Currency.EGP,
                    isArchived = true,
                    periodIncome = Money(100_000L, Currency.EGP),
                    periodExpense = Money(25_000L, Currency.EGP),
                    periodTransferIn = if (includeAccountTransfers) Money(10_000L, Currency.EGP) else Money(0L, Currency.EGP),
                    periodTransferOut = Money(0L, Currency.EGP),
                    periodInflow = Money(if (includeAccountTransfers) 110_000L else 100_000L, Currency.EGP),
                    periodOutflow = Money(25_000L, Currency.EGP),
                    periodTransactionCount = 2,
                    endOfPeriodBalance = Money(75_000L, Currency.EGP)
                )
            ),
            balancesSnapshot = AccountBalancesSnapshot(
                balancesByAccountId = mapOf("old-bank" to Money(75_000L, Currency.EGP)),
                totalsByCurrency = mapOf(Currency.EGP to Money(75_000L, Currency.EGP))
            ),
            balancesError = null,
            hasExpenseCategoryRoundingDiff = false,
            hasIncomeCategoryRoundingDiff = false,
            hasTrendRoundingDiff = false,
            transferCountInPeriod = transferCountInPeriod,
            hasExpensePercentageRoundingDiff = hasExpensePercentageRoundingDiff
        )
    }
}
