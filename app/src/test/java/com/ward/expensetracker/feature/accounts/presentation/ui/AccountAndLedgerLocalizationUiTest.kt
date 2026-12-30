package com.ward.expensetracker.feature.accounts.presentation.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.LayoutDirection
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.accounts.presentation.model.AccountLedgerEntryUiModel
import com.ward.expensetracker.feature.accounts.presentation.model.AccountOpeningBalanceSummaryUiModel
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.accounts.presentation.ui.components.AccountRow
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountLedgerUiState
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsUiState
import com.ward.expensetracker.feature.transactions.presentation.model.MoneyUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.ReportingRateUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionAccountRef
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryItemUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryTitle
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import java.math.BigDecimal
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AccountAndLedgerLocalizationUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "en-w412dp-h915dp")
    fun englishAccountRow_formatsTypedBalancesAndStripsBidiControlsFromTalkBack() {
        val account = AccountUiModel(
            id = "acc-en",
            name = "Main Cash",
            type = AccountType.CASH,
            currencyCode = "EGP",
            currentBalanceDisplay = "LEGACY_CURRENT",
            hasOpeningBalance = true,
            openingBalanceDisplay = "LEGACY_OPENING",
            currentBalance = MoneyUiModel(125_050L, Currency.EGP),
            openingBalance = MoneyUiModel(-100_000L, Currency.EGP)
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    AccountRow(
                        account = account,
                        canSetOpeningBalance = false,
                        onAccountSelected = {},
                        onAccountActions = {},
                        onSetOpeningBalance = {},
                        onRename = {},
                        onArchive = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val metadataText = "Cash · ${ltrIsolate("EGP")}"
        val balanceText = "Balance: ${ltrIsolate("1,250.50 EGP")}"
        val openingText = "Opening: ${ltrIsolate("-1,000.00 EGP")}"

        composeRule.onNodeWithText(metadataText).assertIsDisplayed()
        composeRule.onNodeWithText(balanceText).assertIsDisplayed()
        composeRule.onNodeWithText(openingText).assertIsDisplayed()

        assertTalkBackClean(metadataText, "Cash · EGP")
        assertTalkBackClean(balanceText, "Balance: 1,250.50 EGP")
        assertTalkBackClean(openingText, "Opening: -1,000.00 EGP")
    }

    @Test
    @Config(qualifiers = "ar-w412dp-h915dp")
    fun arabicRtlAccountRow_formatsArabicIndicBalancesZeroBalanceAndFallback() {
        val typedAccount = AccountUiModel(
            id = "acc-ar-typed",
            name = "حساب بنكي",
            type = AccountType.BANK,
            currencyCode = "EGP",
            currentBalanceDisplay = "LEGACY_CURRENT",
            hasOpeningBalance = true,
            openingBalanceDisplay = "LEGACY_OPENING",
            currentBalance = MoneyUiModel(-41_759_900L, Currency.EGP),
            openingBalance = MoneyUiModel(0L, Currency.EGP)
        )
        val legacyFallbackAccount = AccountUiModel(
            id = "acc-ar-legacy",
            name = "محفظتي",
            type = AccountType.WALLET,
            currencyCode = "SAR",
            currentBalanceDisplay = "-500.00 SAR",
            hasOpeningBalance = false,
            openingBalanceDisplay = null
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Column {
                        AccountRow(
                            account = typedAccount,
                            canSetOpeningBalance = false,
                            onAccountSelected = {},
                            onAccountActions = {},
                            onSetOpeningBalance = {},
                            onRename = {},
                            onArchive = {}
                        )
                        AccountRow(
                            account = legacyFallbackAccount,
                            canSetOpeningBalance = false,
                            onAccountSelected = {},
                            onAccountActions = {},
                            onSetOpeningBalance = {},
                            onRename = {},
                            onArchive = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val typedMeta = "بنكي · ${ltrIsolate("EGP")}"
        val typedBalance = "الرصيد: ${ltrIsolate("-٤١٧\u066C٥٩٩\u066B٠٠ EGP")}"
        val typedOpening = "الرصيد الافتتاحي: ${ltrIsolate("٠\u066B٠٠ EGP")}"

        composeRule.onNodeWithText(typedMeta).assertIsDisplayed()
        composeRule.onNodeWithText(typedBalance).assertIsDisplayed()
        composeRule.onNodeWithText(typedOpening).assertIsDisplayed()

        assertTalkBackClean(typedMeta, "بنكي · EGP")
        assertTalkBackClean(typedBalance, "الرصيد: -٤١٧\u066C٥٩٩\u066B٠٠ EGP")
        assertTalkBackClean(typedOpening, "الرصيد الافتتاحي: ٠\u066B٠٠ EGP")

        composeRule.onNodeWithText("محفظة إلكترونية · ${ltrIsolate("SAR")}").assertIsDisplayed()
        composeRule.onNodeWithText("الرصيد: ${ltrIsolate("-500.00 SAR")}").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w412dp-h915dp")
    fun englishAddAccountBottomSheet_showsLocalizedCurrencyNamesWithCodes() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    AddAccountBottomSheet(
                        uiState = AccountsUiState(isLoading = false),
                        onCreateAccount = { _, _, _, _ -> },
                        onDismissMutationError = {},
                        onDismiss = {},
                        onCreated = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Egyptian Pound (EGP)").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Choose account currency").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Saudi Riyal (SAR)").assertIsDisplayed()
        composeRule.onNodeWithText("US Dollar (USD)").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w320dp-h640dp")
    fun arabicRtlAddAccountBottomSheet_showsLocalizedCurrencyNamesSelectsUsdAndFitsNarrowWidth() {
        var createdCurrency: Currency? = null
        var createdName: String? = null
        var createdType: AccountType? = null

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    AddAccountBottomSheet(
                        uiState = AccountsUiState(isLoading = false),
                        onCreateAccount = { name, type, currency, onDone ->
                            createdName = name
                            createdType = type
                            createdCurrency = currency
                            onDone()
                        },
                        onDismissMutationError = {},
                        onDismiss = {},
                        onCreated = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("الجنيه المصري (EGP)").assertIsDisplayed()

        composeRule.onNodeWithText("اسم الحساب (مطلوب)").performTextInput("حساب دولار")

        composeRule.onNodeWithContentDescription("اختر نوع الحساب").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("نقدي").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("اختر عملة الحساب").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("الريال السعودي (SAR)").assertIsDisplayed()
        composeRule.onNodeWithText("الدولار الأمريكي (USD)").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("الدولار الأمريكي (USD)").assertIsDisplayed()
        composeRule.onNodeWithText("إنشاء حساب").performClick()
        composeRule.waitForIdle()

        assertEquals("حساب دولار", createdName)
        assertEquals(AccountType.CASH, createdType)
        assertEquals(Currency.USD, createdCurrency)
    }

    @Test
    @Config(qualifiers = "en-w412dp-h915dp")
    fun englishAccountLedger_formatsTypedAmountsOpeningBalanceAndTransactions() {
        val now = Instant.parse("2026-04-01T10:00:00Z")
        val uiState = AccountLedgerUiState(
            accountId = "acc-en",
            accountName = "Main Cash",
            accountType = AccountType.CASH,
            currency = Currency.EGP,
            currentBalanceDisplay = "LEGACY",
            currentBalance = MoneyUiModel(125_050L, Currency.EGP),
            openingBalanceSummary = AccountOpeningBalanceSummaryUiModel(
                id = "ob-1",
                amount = MoneyUiModel(100_000L, Currency.EGP),
                formattedAmount = "1,000.00 EGP",
                effectiveAt = now,
                createdAt = now
            ),
            entries = listOf(
                AccountLedgerEntryUiModel.OpeningBalanceEntry(
                    id = "ob-1",
                    accountId = "acc-en",
                    accountName = "Main Cash",
                    amount = MoneyUiModel(100_000L, Currency.EGP),
                    formattedAmount = "1,000.00 EGP",
                    effectiveAt = now,
                    createdAt = now
                ),
                AccountLedgerEntryUiModel.TransactionEntry(
                    item = TransactionHistoryItemUiModel.Income(
                        id = "tx-1",
                        occurredAt = now,
                        createdAt = now,
                        note = null,
                        title = TransactionHistoryTitle.Resolved("Salary"),
                        isVoided = false,
                        voidedAt = null,
                        isExcludedByVoidedParentTransfer = false,
                        isExcludedFromCalculations = false,
                        primaryAmountDisplay = "+250.50 EGP",
                        accountImpact = null,
                        destinationAccount = TransactionAccountRef("acc-en", "Main Cash", false),
                        amount = MoneyUiModel(25_050L, Currency.EGP),
                        category = null,
                        reportingRate = ReportingRateUiModel(Currency.EGP, BigDecimal.ONE, now)
                    )
                )
            ),
            isLoading = false,
            hasObservedAccounts = true,
            hasObservedTransactions = true,
            hasObservedOpeningBalances = true,
            hasObservedCategories = true
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    AccountLedgerContent(
                        uiState = uiState,
                        onBack = {},
                        onTypeFilterSelected = {},
                        onShowVoidedChanged = {},
                        onClearFilters = {},
                        onRetry = {},
                        onDismissObservationError = {},
                        onDismissAccountsObservationError = {},
                        onDismissOpeningBalancesObservationError = {},
                        onDismissCategoriesObservationError = {},
                        onTransactionClick = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Main Cash · ${ltrIsolate("EGP")}").assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("1,250.50 EGP")).assertIsDisplayed()
        composeRule.onNodeWithText("Opening balance: ${ltrIsolate("+1,000.00 EGP")}").assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("+250.50 EGP")).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w412dp-h915dp")
    fun arabicRtlAccountLedger_formatsArabicIndicNumeralsSeparatorsAndOpeningBalance() {
        val now = Instant.parse("2026-04-01T10:00:00Z")
        val uiState = AccountLedgerUiState(
            accountId = "acc-ar",
            accountName = "حساب رئيسي",
            accountType = AccountType.BANK,
            currency = Currency.EGP,
            currentBalanceDisplay = "LEGACY",
            currentBalance = MoneyUiModel(-41_759_900L, Currency.EGP),
            openingBalanceSummary = AccountOpeningBalanceSummaryUiModel(
                id = "ob-1",
                amount = MoneyUiModel(-100_000L, Currency.EGP),
                formattedAmount = "-1,000.00 EGP",
                effectiveAt = now,
                createdAt = now
            ),
            entries = listOf(
                AccountLedgerEntryUiModel.OpeningBalanceEntry(
                    id = "ob-1",
                    accountId = "acc-ar",
                    accountName = "حساب رئيسي",
                    amount = MoneyUiModel(-100_000L, Currency.EGP),
                    formattedAmount = "-1,000.00 EGP",
                    effectiveAt = now,
                    createdAt = now
                )
            ),
            isLoading = false,
            hasObservedAccounts = true,
            hasObservedTransactions = true,
            hasObservedOpeningBalances = true,
            hasObservedCategories = true
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    AccountLedgerContent(
                        uiState = uiState,
                        onBack = {},
                        onTypeFilterSelected = {},
                        onShowVoidedChanged = {},
                        onClearFilters = {},
                        onRetry = {},
                        onDismissObservationError = {},
                        onDismissAccountsObservationError = {},
                        onDismissOpeningBalancesObservationError = {},
                        onDismissCategoriesObservationError = {},
                        onTransactionClick = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("حساب رئيسي · ${ltrIsolate("EGP")}").assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("-٤١٧\u066C٥٩٩\u066B٠٠ EGP")).assertIsDisplayed()
        composeRule.onNodeWithText("الرصيد الافتتاحي: ${ltrIsolate("-١٬٠٠٠\u066B٠٠ EGP")}").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w412dp-h915dp")
    fun archivedAccountRow_hidesRenameAndShowsRestore() {
        val archivedAccount = AccountUiModel(
            id = "acc-archived",
            name = "Old Savings",
            type = AccountType.BANK,
            currencyCode = "EGP",
            archivedAt = Instant.parse("2026-04-01T10:00:00Z")
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                AccountRow(
                    account = archivedAccount,
                    canSetOpeningBalance = true,
                    onAccountSelected = {},
                    onAccountActions = {},
                    onSetOpeningBalance = {},
                    onRename = {},
                    onArchive = {},
                    onRestore = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("account_more_button_acc-archived").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("account_restore_acc-archived").assertIsDisplayed()
        composeRule.onNodeWithText("Rename").assertDoesNotExist()
        composeRule.onNodeWithTag("account_rename_acc-archived").assertDoesNotExist()
        composeRule.onNodeWithText("Archive").assertDoesNotExist()
        composeRule.onNodeWithTag("account_set_opening_balance_acc-archived").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "en-w412dp-h915dp")
    fun activeAccountRow_showsRenameAndArchiveWithoutRestore() {
        val activeAccount = AccountUiModel(
            id = "acc-active",
            name = "Main Wallet",
            type = AccountType.WALLET,
            currencyCode = "EGP"
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                AccountRow(
                    account = activeAccount,
                    canSetOpeningBalance = false,
                    onAccountSelected = {},
                    onAccountActions = {},
                    onSetOpeningBalance = {},
                    onRename = {},
                    onArchive = {},
                    onRestore = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("account_more_button_acc-active").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("account_rename_acc-active").assertIsDisplayed()
        composeRule.onNodeWithText("Archive").assertIsDisplayed()
        composeRule.onNodeWithTag("account_restore_acc-active").assertDoesNotExist()
    }

    private fun assertTalkBackClean(visibleText: String, expectedContentDescription: String) {
        val node = composeRule.onNodeWithText(visibleText, useUnmergedTree = true).fetchSemanticsNode()
        val descriptions = node.config[SemanticsProperties.ContentDescription]
        assertEquals(listOf(expectedContentDescription), descriptions)
        descriptions.forEach { cd ->
            assertFalse("TalkBack description must not contain LRI: $cd", cd.contains('\u2066'))
            assertFalse("TalkBack description must not contain PDI: $cd", cd.contains('\u2069'))
        }
    }
}
