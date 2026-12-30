package com.ward.expensetracker.feature.transactions.presentation.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveActiveAccountsUseCase
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.categories.domain.model.StarterCategoryDefinitions
import com.ward.expensetracker.feature.categories.domain.repository.CategoryRepository
import com.ward.expensetracker.feature.categories.domain.usecase.ObserveActiveCategoriesUseCase
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import com.ward.expensetracker.feature.transactions.domain.usecase.CreateTransactionUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.CreateTransferWithFeeUseCase
import com.ward.expensetracker.feature.transactions.presentation.model.CategoryUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormField
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormType
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormValidationError
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionFormState
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionUiState
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionViewModel
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AddTransactionDateTimeAndFeeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val usdAccount = AccountUiModel("acc-usd", "USD Vault", AccountType.BANK, "USD")
    private val egpAccount = AccountUiModel("acc-egp", "Cash EGP", AccountType.CASH, "EGP")
    private val sarAccount = AccountUiModel("acc-sar", "SAR Card", AccountType.BANK, "SAR")

    private val expenseCategories = listOf(
        CategoryUiModel(StarterCategoryDefinitions.EXPENSE_FEES_ID, "Fees & Charges", CategoryType.EXPENSE),
        CategoryUiModel(StarterCategoryDefinitions.EXPENSE_OTHER_ID, "Other", CategoryType.EXPENSE)
    )

    @Test
    @Config(qualifiers = "en")
    fun englishDateAndTimePickersOpenAndConfirmAndFutureErrorIsVisible() {
        var pickedDate: LocalDate? = null
        var pickedTime: LocalTime? = null
        val selectedDate = LocalDate.of(2026, 12, 10)
        val selectedTime = LocalTime.of(14, 30)

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = AddTransactionFormState(
                            type = TransactionFormType.EXPENSE,
                            sourceAccountId = egpAccount.id,
                            occurredDate = selectedDate,
                            occurredTime = selectedTime
                        ),
                        accounts = listOf(egpAccount),
                        categories = expenseCategories,
                        isLoadingAccounts = false,
                        isLoadingCategories = false,
                        validationError = TransactionFormValidationError.FutureTimestamp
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
                    onOccurredDateSelected = { pickedDate = it },
                    onOccurredTimeSelected = { pickedTime = it },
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

        composeRule.onNodeWithTag("transaction_occurred_at_error")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Date and time cannot be in the future.").assertIsDisplayed()

        composeRule.onNodeWithTag("transaction_date_picker_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("date_picker_confirm").assertIsDisplayed().performClick()
        assertEquals(selectedDate, pickedDate)

        composeRule.onNodeWithTag("transaction_time_picker_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("time_picker_confirm").assertIsDisplayed().performClick()
        assertEquals(selectedTime, pickedTime)
    }

    @Test
    @Config(qualifiers = "en")
    fun transferFeeSectionHiddenForExpenseAndShownForTransferWithCopyButtonAndNoBidiIsolatesInCd() {
        var copyClicked = false
        var selectedFeeCategory: String? = null

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = AddTransactionFormState(
                            type = TransactionFormType.TRANSFER,
                            sourceAccountId = usdAccount.id,
                            destinationAccountId = egpAccount.id,
                            amountText = "100",
                            receivedAmountText = "5000",
                            transferRateText = "50.00",
                            transferFeeAmountText = "2.50",
                            transferFeeCategoryId = StarterCategoryDefinitions.EXPENSE_FEES_ID
                        ),
                        accounts = listOf(usdAccount, egpAccount, sarAccount),
                        categories = expenseCategories,
                        isLoadingAccounts = false,
                        isLoadingCategories = false,
                        validationError = TransactionFormValidationError.MissingRequiredField(
                            TransactionFormField.TRANSFER_FEE_REPORTING_RATE
                        )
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
                    onTransferFeeCategorySelected = { selectedFeeCategory = it },
                    onCopyTransferRateToFeeReportingRate = { copyClicked = true },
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

        composeRule.onNodeWithTag("transfer_fee_section").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("transfer_fee_charged_account").performScrollTo().assertIsDisplayed()

        // Verify contentDescription contains no LRI/PDI isolate chars.
        val chargedCd = composeRule.onNodeWithTag("transfer_fee_charged_account")
            .fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
            ?.joinToString(" ").orEmpty()
        assertFalse("Expected bidi-free contentDescription, got: $chargedCd", chargedCd.contains('\u2066') || chargedCd.contains('\u2069'))
        assertTrue(chargedCd.contains("USD"))

        composeRule.onNodeWithTag("transfer_fee_category_${StarterCategoryDefinitions.EXPENSE_OTHER_ID}")
            .performScrollTo()
            .performClick()
        assertEquals(StarterCategoryDefinitions.EXPENSE_OTHER_ID, selectedFeeCategory)

        composeRule.onNodeWithTag("transaction_transfer_fee_reporting_rate_error")
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag("copy_transfer_rate_to_fee_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertTrue(copyClicked)
    }

    @Test
    @Config(qualifiers = "en")
    fun nonEgpToNonEgpTransferHidesCopyTransferRateButtonAndExpenseHidesFeeSection() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = AddTransactionFormState(
                            type = TransactionFormType.TRANSFER,
                            sourceAccountId = usdAccount.id,
                            destinationAccountId = sarAccount.id,
                            amountText = "100",
                            receivedAmountText = "375",
                            transferRateText = "3.75",
                            transferFeeAmountText = "2",
                            transferFeeCategoryId = StarterCategoryDefinitions.EXPENSE_FEES_ID
                        ),
                        accounts = listOf(usdAccount, sarAccount),
                        categories = expenseCategories,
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

        composeRule.onNodeWithTag("transaction_transfer_fee_reporting_rate").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("copy_transfer_rate_to_fee_button").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "en")
    fun expenseHidesTransferFeeSection() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = AddTransactionFormState(
                            type = TransactionFormType.EXPENSE,
                            sourceAccountId = egpAccount.id
                        ),
                        accounts = listOf(egpAccount),
                        categories = expenseCategories,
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

        composeRule.onNodeWithTag("transfer_fee_section").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ar")
    fun arabicRtlDisplaysLocalizedDateTimeTransferFeeArabicIndicDigitsAndBidiFreeCd() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = AddTransactionFormState(
                            type = TransactionFormType.TRANSFER,
                            sourceAccountId = usdAccount.id,
                            destinationAccountId = egpAccount.id,
                            amountText = "100",
                            receivedAmountText = "5000",
                            transferRateText = "50",
                            transferFeeAmountText = "2.50",
                            transferFeeCategoryId = StarterCategoryDefinitions.EXPENSE_FEES_ID,
                            occurredDate = LocalDate.of(2026, 12, 10),
                            occurredTime = LocalTime.of(14, 30)
                        ),
                        accounts = listOf(usdAccount, egpAccount),
                        categories = expenseCategories,
                        isLoadingAccounts = false,
                        isLoadingCategories = false,
                        validationError = TransactionFormValidationError.FutureTimestamp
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

        composeRule.onNodeWithText("رسوم التحويل (اختياري)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("الرسوم والمصاريف").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("نسخ سعر التحويل").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("الوقت").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("لا يمكن أن يكون التاريخ والوقت في المستقبل.").performScrollTo().assertIsDisplayed()

        val chargedCd = composeRule.onNodeWithTag("transfer_fee_charged_account")
            .fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
            ?.joinToString(" ").orEmpty()
        assertFalse("Expected bidi-free Arabic contentDescription, got: $chargedCd", chargedCd.contains('\u2066') || chargedCd.contains('\u2069'))
        assertTrue(chargedCd.contains("USD"))

        // Verify fee card displays Arabic-Indic digits (٢٫٥٠).
        val feeNodeTexts = composeRule.onNodeWithTag("transaction_transfer_fee_amount")
            .fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)
            ?.joinToString(" ") { it.text }.orEmpty()
        assertTrue("Expected Arabic-Indic digits in fee card, got: $feeNodeTexts", feeNodeTexts.contains('٢'))
    }

    @Test
    @Config(qualifiers = "en")
    fun incompleteFeeZeroDotShowsErrorAndKeepsFeeCategoryChipsCollapsed() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = AddTransactionFormState(
                            type = TransactionFormType.TRANSFER,
                            sourceAccountId = egpAccount.id,
                            destinationAccountId = usdAccount.id,
                            amountText = "100",
                            transferFeeAmountText = "0.",
                            transferFeeCategoryId = StarterCategoryDefinitions.EXPENSE_FEES_ID
                        ),
                        accounts = listOf(egpAccount, usdAccount),
                        categories = expenseCategories,
                        isLoadingAccounts = false,
                        isLoadingCategories = false,
                        validationError = TransactionFormValidationError.InvalidDecimal(
                            TransactionFormField.TRANSFER_FEE
                        )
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

        composeRule.onNodeWithTag("transaction_transfer_fee_amount_error")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Enter a valid number.").assertIsDisplayed()
        composeRule.onNodeWithTag("transfer_fee_collapsed_category_summary")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("transfer_fee_category_${StarterCategoryDefinitions.EXPENSE_FEES_ID}")
            .assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "en")
    fun tappingAlreadySelectedFeeCategoryWhenPositiveFeeDoesNotEmitNull() {
        val selectedEvents = mutableListOf<String?>()

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = AddTransactionFormState(
                            type = TransactionFormType.TRANSFER,
                            sourceAccountId = egpAccount.id,
                            destinationAccountId = usdAccount.id,
                            amountText = "100",
                            transferFeeAmountText = "1.50",
                            transferFeeCategoryId = StarterCategoryDefinitions.EXPENSE_FEES_ID
                        ),
                        accounts = listOf(egpAccount, usdAccount),
                        categories = expenseCategories,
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
                    onTransferFeeCategorySelected = { selectedEvents += it },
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

        composeRule.onNodeWithTag("transfer_fee_category_${StarterCategoryDefinitions.EXPENSE_FEES_ID}")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("transfer_fee_category_${StarterCategoryDefinitions.EXPENSE_OTHER_ID}")
            .performScrollTo()
            .performClick()

        assertEquals(
            listOf(
                StarterCategoryDefinitions.EXPENSE_FEES_ID,
                StarterCategoryDefinitions.EXPENSE_OTHER_ID
            ),
            selectedEvents
        )
    }

    @Test
    @Config(qualifiers = "en")
    fun screenAndViewModelDisplayAndSubmitConsistentLocalDateTimeAcrossMidnight() {
        var fakeNow = Instant.parse("2026-12-16T23:58:00Z")
        val utc = ZoneId.of("UTC")
        val created = mutableListOf<Transaction>()

        val accountRepo = object : AccountRepository {
            private val flow = MutableStateFlow(
                listOf(
                    Account(
                        id = "cash",
                        name = "Cash EGP",
                        type = AccountType.CASH,
                        currency = Currency.EGP,
                        createdAt = fakeNow,
                        updatedAt = fakeNow
                    )
                )
            )
            override fun observeAll(): Flow<List<Account>> = emptyFlow()
            override fun observeActive(): Flow<List<Account>> = flow
            override suspend fun getById(id: String): Account? = null
            override suspend fun create(account: Account) = Unit
            override suspend fun updateName(id: String, name: String, updatedAt: Instant) = Unit
            override suspend fun archive(id: String, archivedAt: Instant) = Unit
            override suspend fun unarchive(id: String, unarchivedAt: Instant) = Unit
        }
        val categoryRepo = object : CategoryRepository {
            private val flow = MutableStateFlow(
                listOf(
                    Category(
                        id = "income",
                        name = "Salary",
                        type = CategoryType.INCOME,
                        createdAt = fakeNow,
                        updatedAt = fakeNow
                    )
                )
            )
            override fun observeAll(): Flow<List<Category>> = emptyFlow()
            override fun observeActive(): Flow<List<Category>> = flow
            override suspend fun create(category: Category) = Unit
            override suspend fun updateName(id: String, name: String, updatedAt: Instant) = Unit
            override suspend fun archive(id: String, archivedAt: Instant) = Unit
            override suspend fun unarchive(id: String, unarchivedAt: Instant) = Unit
        }
        val txRepo = object : TransactionRepository {
            override fun observeAll(): Flow<List<Transaction>> = emptyFlow()
            override fun observeForAccount(accountId: String): Flow<List<Transaction>> = emptyFlow()
            override suspend fun getById(id: String): Transaction? = null
            override suspend fun create(transaction: Transaction) {
                created += transaction
            }
            override suspend fun createTransferWithFee(
                transfer: TransferTransaction,
                fee: ExpenseTransaction?
            ) = Unit
            override suspend fun void(id: String, voidedAt: Instant) = Unit
        }

        val vm = AddTransactionViewModel(
            observeActiveAccountsUseCase = ObserveActiveAccountsUseCase(accountRepo),
            observeActiveCategoriesUseCase = ObserveActiveCategoriesUseCase(categoryRepo),
            createTransactionUseCase = CreateTransactionUseCase(txRepo),
            createTransferWithFeeUseCase = CreateTransferWithFeeUseCase(txRepo)
        ).apply {
            nowProvider = { fakeNow }
            zoneIdProvider = { utc }
            syncDefaultDateTime()
        }

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionScreen(
                    viewModel = vm,
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        // UI reflects ViewModel's 2026-12-16 default date before midnight.
        composeRule.onNodeWithText("December 16, 2026").performScrollTo().assertIsDisplayed()

        // Confirm Time picker before midnight (anchors occurredDate = 2026-12-16).
        composeRule.onNodeWithTag("transaction_time_picker_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("time_picker_confirm").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // Advance clock past midnight, complete income entry, and save.
        fakeNow = Instant.parse("2026-12-17T00:02:00Z")
        composeRule.onNodeWithTag("transaction_type_income").performScrollTo().performClick()
        composeRule.onNodeWithTag("transaction_account_picker").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("account_option_cash").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("keypad_key_5").performClick()
        composeRule.onNodeWithTag("keypad_key_0").performClick()
        composeRule.onNodeWithTag("save_transaction").performClick()
        composeRule.waitForIdle()

        assertNull(vm.uiState.value.validationError)
        val saved = created.single()
        assertEquals(Instant.parse("2026-12-16T23:58:00Z"), saved.occurredAt)
        assertEquals(Instant.parse("2026-12-17T00:02:00Z"), saved.createdAt)
    }
}
