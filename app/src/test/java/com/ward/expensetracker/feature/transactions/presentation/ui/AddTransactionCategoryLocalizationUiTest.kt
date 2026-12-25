package com.ward.expensetracker.feature.transactions.presentation.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.ward.expensetracker.core.presentation.localizedDateFormatter
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.categories.domain.model.StarterCategoryDefinitions
import com.ward.expensetracker.feature.transactions.presentation.model.CategoryUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormType
import com.ward.expensetracker.feature.transactions.presentation.ui.components.NumericKeypad
import com.ward.expensetracker.feature.transactions.presentation.ui.components.NumericKeypadKey
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionFormState
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionUiState
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import org.junit.Assert.assertEquals
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.FormatStyle
import java.util.Locale
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AddTransactionCategoryLocalizationUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val categories = listOf(
        CategoryUiModel(StarterCategoryDefinitions.EXPENSE_FOOD_ID, "Food & Dining", CategoryType.EXPENSE),
        CategoryUiModel(StarterCategoryDefinitions.EXPENSE_BILLS_ID, "Bills & Utilities", CategoryType.EXPENSE),
        CategoryUiModel(StarterCategoryDefinitions.EXPENSE_OTHER_ID, "Other", CategoryType.EXPENSE),
        CategoryUiModel("custom-expense-uuid", "Health", CategoryType.EXPENSE),
        CategoryUiModel(StarterCategoryDefinitions.INCOME_SALARY_ID, "Salary", CategoryType.INCOME),
        CategoryUiModel(StarterCategoryDefinitions.INCOME_OTHER_ID, "Other", CategoryType.INCOME),
        CategoryUiModel("custom-income-uuid", "Bonus", CategoryType.INCOME)
    )

    private val usdAccount = AccountUiModel(
        id = "acc-usd",
        name = "Main USD",
        type = AccountType.BANK,
        currencyCode = "USD"
    )

    private val egpAccount = AccountUiModel(
        id = "acc-egp",
        name = "Cash EGP",
        type = AccountType.CASH,
        currencyCode = "EGP"
    )

    @Test
    @Config(qualifiers = "ar")
    fun arabicCategoryChips_localizeStarterCategoriesWhilePreservingCustomNames() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = AddTransactionFormState(type = TransactionFormType.EXPENSE),
                        categories = categories,
                        isLoadingAccounts = false,
                        isLoadingCategories = false
                    ),
                    accountPickerTarget = null,
                    onBack = {},
                    onTypeSelected = {},
                    onAccountPickerRequested = {},
                    onAccountPickerDismissed = {},
                    onAccountSelected = { _, _ -> },
                    onCategorySelected = {},
                    onAmountChanged = {},
                    onReceivedAmountChanged = {},
                    onReportingRateChanged = {},
                    onTransferRateChanged = {},
                    onNoteChanged = {},
                    onRetryAccounts = {},
                    onRetryCategories = {},
                    onClearValidationError = {},
                    onClearSubmissionError = {},
                    onSubmit = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("transaction_category_${StarterCategoryDefinitions.EXPENSE_FOOD_ID}")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("الطعام والمطاعم").assertIsDisplayed()
        composeRule.onNodeWithText("الفواتير والخدمات").assertIsDisplayed()
        composeRule.onNodeWithText("أخرى").assertIsDisplayed()
        composeRule.onNodeWithText("Health").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en")
    fun englishCategoryChips_keepCanonicalStarterAndCustomNames() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = AddTransactionFormState(type = TransactionFormType.INCOME),
                        categories = categories,
                        isLoadingAccounts = false,
                        isLoadingCategories = false
                    ),
                    accountPickerTarget = null,
                    onBack = {},
                    onTypeSelected = {},
                    onAccountPickerRequested = {},
                    onAccountPickerDismissed = {},
                    onAccountSelected = { _, _ -> },
                    onCategorySelected = {},
                    onAmountChanged = {},
                    onReceivedAmountChanged = {},
                    onReportingRateChanged = {},
                    onTransferRateChanged = {},
                    onNoteChanged = {},
                    onRetryAccounts = {},
                    onRetryCategories = {},
                    onClearValidationError = {},
                    onClearSubmissionError = {},
                    onSubmit = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("transaction_category_${StarterCategoryDefinitions.INCOME_SALARY_ID}")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Salary").assertIsDisplayed()
        composeRule.onNodeWithText("Other").assertIsDisplayed()
        composeRule.onNodeWithText("Bonus").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en")
    fun englishAddTransaction_formatsAmountsCurrencyTransferAndRatesCorrectly() {
        val formState = AddTransactionFormState(
            type = TransactionFormType.TRANSFER,
            sourceAccountId = usdAccount.id,
            destinationAccountId = egpAccount.id,
            amountText = "150.50",
            receivedAmountText = "7450.00",
            transferRateText = "49.5"
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = formState,
                        accounts = listOf(usdAccount, egpAccount),
                        categories = categories,
                        isLoadingAccounts = false,
                        isLoadingCategories = false
                    ),
                    accountPickerTarget = null,
                    onBack = {},
                    onTypeSelected = {},
                    onAccountPickerRequested = {},
                    onAccountPickerDismissed = {},
                    onAccountSelected = { _, _ -> },
                    onCategorySelected = {},
                    onAmountChanged = {},
                    onReceivedAmountChanged = {},
                    onReportingRateChanged = {},
                    onTransferRateChanged = {},
                    onNoteChanged = {},
                    onRetryAccounts = {},
                    onRetryCategories = {},
                    onClearValidationError = {},
                    onClearSubmissionError = {},
                    onSubmit = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Amount Display & Currency
        composeRule.onNodeWithText("Sent amount (${ltrIsolate("USD")})").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("USD")).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("150.50")).performScrollTo().assertIsDisplayed()

        // Clean TalkBack description for amount
        composeRule.onNodeWithTag("transaction_amount")
            .assert(
                SemanticsMatcher("contentDescription contains label and raw amount without bidi chars") { node ->
                    val cd = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                        .joinToString()
                    cd.contains("Sent amount, 150.50 USD") &&
                        !cd.contains('\u2066') &&
                        !cd.contains('\u2069')
                }
            )

        // Transfer Fields: Received Amount and Transfer Rate
        composeRule.onNodeWithText("Received amount (${ltrIsolate("EGP")})").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("EGP 7450.00")).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("transaction_received_amount")
            .assert(
                SemanticsMatcher("contentDescription contains received amount without bidi chars") { node ->
                    val cd = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                        .joinToString()
                    cd.contains("Received amount (EGP), 7450.00 EGP") &&
                        !cd.contains('\u2066') &&
                        !cd.contains('\u2069')
                }
            )

        composeRule.onNodeWithText("Transfer rate").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("49.5")).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("1 USD = ? EGP")).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("transaction_transfer_rate")
            .assert(
                SemanticsMatcher("contentDescription contains transfer rate without bidi chars") { node ->
                    val cd = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                        .joinToString()
                    cd.contains("Transfer rate, 49.5") &&
                        !cd.contains('\u2066') &&
                        !cd.contains('\u2069')
                }
            )

        // Date in LONG FormatStyle
        val expectedDate = localizedDateFormatter(
            Locale.ENGLISH,
            ZoneId.systemDefault(),
            FormatStyle.LONG
        ).format(LocalDate.now(ZoneId.systemDefault()))
        composeRule.onNodeWithText(expectedDate).performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar")
    fun arabicAddTransaction_transferScreenIsolatesAmountsArabicIndicDigitsAndPreservesTalkBack() {
        val formState = AddTransactionFormState(
            type = TransactionFormType.TRANSFER,
            sourceAccountId = usdAccount.id,
            destinationAccountId = egpAccount.id,
            amountText = "150.50",
            receivedAmountText = "7450.00",
            transferRateText = "49.5"
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = formState,
                        accounts = listOf(usdAccount, egpAccount),
                        categories = categories,
                        isLoadingAccounts = false,
                        isLoadingCategories = false
                    ),
                    accountPickerTarget = null,
                    onBack = {},
                    onTypeSelected = {},
                    onAccountPickerRequested = {},
                    onAccountPickerDismissed = {},
                    onAccountSelected = { _, _ -> },
                    onCategorySelected = {},
                    onAmountChanged = {},
                    onReceivedAmountChanged = {},
                    onReportingRateChanged = {},
                    onTransferRateChanged = {},
                    onNoteChanged = {},
                    onRetryAccounts = {},
                    onRetryCategories = {},
                    onClearValidationError = {},
                    onClearSubmissionError = {},
                    onSubmit = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Amount Display & Currency with LTR isolation
        composeRule.onNodeWithText("المبلغ المرسل (${ltrIsolate("USD")})").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("USD")).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("١٥٠٫٥٠")).performScrollTo().assertIsDisplayed()

        // Clean TalkBack description for amount without Unicode isolation controls
        composeRule.onNodeWithTag("transaction_amount")
            .assert(
                SemanticsMatcher("contentDescription contains Arabic label and ASCII raw amount without bidi chars") { node ->
                    val cd = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                        .joinToString()
                    cd.contains("المبلغ المرسل, 150.50 USD") &&
                        !cd.contains('\u2066') &&
                        !cd.contains('\u2069')
                }
            )

        // Transfer Fields: Received Amount and Transfer Rate with Arabic-Indic numerals & LTR isolation
        composeRule.onNodeWithText("المبلغ المستلم (${ltrIsolate("EGP")})").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("EGP ٧٤٥٠٫٠٠")).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("transaction_received_amount")
            .assert(
                SemanticsMatcher("contentDescription contains received amount without bidi chars") { node ->
                    val cd = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                        .joinToString()
                    cd.contains("المبلغ المستلم (EGP), 7450.00 EGP") &&
                        !cd.contains('\u2066') &&
                        !cd.contains('\u2069')
                }
            )

        composeRule.onNodeWithText("سعر التحويل").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("٤٩٫٥")).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("1 USD = ? EGP")).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("transaction_transfer_rate")
            .assert(
                SemanticsMatcher("contentDescription contains transfer rate without bidi chars") { node ->
                    val cd = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                        .joinToString()
                    cd.contains("سعر التحويل, 49.5") &&
                        !cd.contains('\u2066') &&
                        !cd.contains('\u2069')
                }
            )

        // Date in Arabic LONG FormatStyle
        val expectedDate = localizedDateFormatter(
            Locale.forLanguageTag("ar"),
            ZoneId.systemDefault(),
            FormatStyle.LONG
        ).format(LocalDate.now(ZoneId.systemDefault()))
        composeRule.onNodeWithText(expectedDate).performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar")
    fun arabicAddTransaction_expenseShowsReportingRateAndAccountMetadata() {
        val formState = AddTransactionFormState(
            type = TransactionFormType.EXPENSE,
            sourceAccountId = usdAccount.id,
            amountText = "100.00",
            reportingRateText = "49.5",
            categoryId = StarterCategoryDefinitions.EXPENSE_FOOD_ID
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = formState,
                        accounts = listOf(usdAccount),
                        categories = categories,
                        isLoadingAccounts = false,
                        isLoadingCategories = false
                    ),
                    accountPickerTarget = null,
                    onBack = {},
                    onTypeSelected = {},
                    onAccountPickerRequested = {},
                    onAccountPickerDismissed = {},
                    onAccountSelected = { _, _ -> },
                    onCategorySelected = {},
                    onAmountChanged = {},
                    onReceivedAmountChanged = {},
                    onReportingRateChanged = {},
                    onTransferRateChanged = {},
                    onNoteChanged = {},
                    onRetryAccounts = {},
                    onRetryCategories = {},
                    onClearValidationError = {},
                    onClearSubmissionError = {},
                    onSubmit = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Amount isolated
        composeRule.onNodeWithText(ltrIsolate("١٠٠٫٠٠")).performScrollTo().assertIsDisplayed()

        // Reporting rate with Arabic-Indic digits and LTR isolation
        composeRule.onNodeWithText("سعر صرف التقرير").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("٤٩٫٥")).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("1 USD = ? EGP")).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("transaction_reporting_rate")
            .assert(
                SemanticsMatcher("contentDescription contains reporting rate without bidi chars") { node ->
                    val cd = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                        .joinToString()
                    cd.contains("سعر صرف التقرير, 49.5") &&
                        !cd.contains('\u2066') &&
                        !cd.contains('\u2069')
                }
            )

        // Account row metadata with clean TalkBack contentDescription
        composeRule.onNodeWithContentDescription("بنكي · USD")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher("contentDescription on account meta omits bidi chars") { node ->
                    val cd = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                        .joinToString()
                    cd == "بنكي · USD" && !cd.contains('\u2066') && !cd.contains('\u2069')
                }
            )

        // Category localized in Arabic
        composeRule.onNodeWithTag("transaction_category_${StarterCategoryDefinitions.EXPENSE_FOOD_ID}")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("الطعام والمطاعم").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar")
    fun arabicAddTransaction_accountSelectionSheetLocalizesMetadataCleanly() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = AddTransactionFormState(type = TransactionFormType.EXPENSE),
                        accounts = listOf(usdAccount, egpAccount),
                        categories = categories,
                        isLoadingAccounts = false,
                        isLoadingCategories = false
                    ),
                    accountPickerTarget = AccountPickerTarget.SOURCE,
                    onBack = {},
                    onTypeSelected = {},
                    onAccountPickerRequested = {},
                    onAccountPickerDismissed = {},
                    onAccountSelected = { _, _ -> },
                    onCategorySelected = {},
                    onAmountChanged = {},
                    onReceivedAmountChanged = {},
                    onReportingRateChanged = {},
                    onTransferRateChanged = {},
                    onNoteChanged = {},
                    onRetryAccounts = {},
                    onRetryCategories = {},
                    onClearValidationError = {},
                    onClearSubmissionError = {},
                    onSubmit = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Title and accounts displayed
        composeRule.onNodeWithText("اختر حساب المصدر").assertIsDisplayed()
        composeRule.onNodeWithText("Main USD").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("بنكي · USD")
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher("contentDescription on account meta omits bidi chars") { node ->
                    val cd = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                        .joinToString()
                    cd == "بنكي · USD" && !cd.contains('\u2066') && !cd.contains('\u2069')
                }
            )

        composeRule.onNodeWithText("Cash EGP").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("نقدي · EGP")
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher("contentDescription on account meta omits bidi chars") { node ->
                    val cd = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                        .joinToString()
                    cd == "نقدي · EGP" && !cd.contains('\u2066') && !cd.contains('\u2069')
                }
            )
    }

    @Test
    @Config(qualifiers = "ar")
    fun arabicNumericKeypad_displaysArabicIndicDigitsAndEmitsAsciiKeys() {
        val pressedKeys = mutableListOf<NumericKeypadKey>()
        composeRule.setContent {
            ExpenseTrackerTheme {
                NumericKeypad(onKeyPressed = { pressedKeys.add(it) })
            }
        }
        composeRule.waitForIdle()

        listOf("٠", "١", "٢", "٣", "٤", "٥", "٦", "٧", "٨", "٩", "٫").forEach { symbol ->
            composeRule.onNodeWithText(symbol).assertIsDisplayed()
        }

        composeRule.onNodeWithTag("keypad_key_5").performClick()
        composeRule.onNodeWithTag("keypad_key_dot").performClick()
        composeRule.onNodeWithTag("keypad_key_0").performClick()
        assertEquals(
            listOf(
                NumericKeypadKey.Digit('5'),
                NumericKeypadKey.Decimal,
                NumericKeypadKey.Digit('0')
            ),
            pressedKeys
        )
    }
}
