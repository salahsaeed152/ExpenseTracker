package com.ward.expensetracker.feature.transactions.presentation.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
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
import com.ward.expensetracker.feature.categories.domain.model.StarterCategoryDefinitions
import com.ward.expensetracker.feature.categories.domain.repository.CategoryRepository
import com.ward.expensetracker.feature.categories.domain.usecase.ObserveActiveCategoriesUseCase
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import com.ward.expensetracker.feature.transactions.domain.usecase.CreateTransactionUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.CreateTransferWithFeeUseCase
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormField
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormType
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormValidationError
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionFormState
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionUiState
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionViewModel
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AddTransactionUxAndScrollUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val now = Instant.parse("2026-12-16T12:00:00Z")
    private val utc = ZoneId.of("UTC")

    private val usdAccount = Account(
        id = "usd",
        name = "USD Vault",
        type = AccountType.BANK,
        currency = Currency.USD,
        createdAt = now,
        updatedAt = now
    )
    private val egpAccount = Account(
        id = "egp",
        name = "Cash EGP",
        type = AccountType.CASH,
        currency = Currency.EGP,
        createdAt = now,
        updatedAt = now
    )

    private val categories = listOf(
        Category(
            id = StarterCategoryDefinitions.EXPENSE_FOOD_ID,
            name = "Food & Dining",
            type = CategoryType.EXPENSE,
            createdAt = now,
            updatedAt = now
        ),
        Category(
            id = StarterCategoryDefinitions.EXPENSE_FEES_ID,
            name = "Fees & Charges",
            type = CategoryType.EXPENSE,
            createdAt = now,
            updatedAt = now
        ),
        Category(
            id = StarterCategoryDefinitions.EXPENSE_OTHER_ID,
            name = "Other",
            type = CategoryType.EXPENSE,
            createdAt = now,
            updatedAt = now
        )
    )

    @Test
    @Config(qualifiers = "en-w411dp-h640dp")
    fun submittingFromBottomWithOffScreenAmountErrorScrollsAmountIntoView() {
        val harness = createHarness()
        harness.viewModel.selectSourceAccount(usdAccount.id)

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionScreen(viewModel = harness.viewModel, onBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("transaction_note").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("transaction_amount").assertIsNotDisplayed()

        composeRule.onNodeWithTag("save_transaction").performClick()
        composeRule.waitForIdle()

        val saveTop = composeRule.onNodeWithTag("save_transaction").fetchSemanticsNode().boundsInRoot.top
        val keypadTop = composeRule.onNodeWithTag("numeric_keypad").fetchSemanticsNode().boundsInRoot.top
        val errorBounds = composeRule.onNodeWithTag("transaction_amount_error")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue("Expected error above keypad ($keypadTop), got $errorBounds", errorBounds.bottom <= keypadTop)
        assertTrue("Expected error above save ($saveTop), got $errorBounds", errorBounds.bottom <= saveTop)
        composeRule.onNodeWithTag("transaction_amount").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w411dp-h640dp")
    fun submittingAtTopWithOffScreenTransferFeeErrorScrollsFeeIntoViewAboveBottomBar() {
        val harness = createHarness()
        harness.viewModel.selectType(TransactionFormType.TRANSFER)
        harness.viewModel.selectSourceAccount(usdAccount.id)
        harness.viewModel.selectDestinationAccount(egpAccount.id)
        harness.viewModel.updateAmount("100")
        harness.viewModel.updateReceivedAmount("5000")
        harness.viewModel.updateTransferRate("50")
        harness.viewModel.updateTransferFeeAmount("0.")

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionScreen(viewModel = harness.viewModel, onBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("save_transaction").performClick()
        composeRule.waitForIdle()

        val keypadTop = composeRule.onNodeWithTag("numeric_keypad").fetchSemanticsNode().boundsInRoot.top
        val feeErrorBounds = composeRule.onNodeWithTag("transaction_transfer_fee_amount_error")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue("Expected fee error above keypad ($keypadTop), got $feeErrorBounds", feeErrorBounds.bottom <= keypadTop)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h800dp")
    fun submittingWithAlreadyVisibleErrorDoesNotScrollViewport() {
        val harness = createHarness()
        harness.viewModel.selectSourceAccount(egpAccount.id)

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionScreen(viewModel = harness.viewModel, onBack = {})
            }
        }
        composeRule.waitForIdle()

        val typeTopBefore = composeRule.onNodeWithTag("transaction_type_expense")
            .fetchSemanticsNode().boundsInRoot.top
        composeRule.onNodeWithTag("save_transaction").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("transaction_amount_error").assertIsDisplayed()
        val typeTopAfter = composeRule.onNodeWithTag("transaction_type_expense")
            .fetchSemanticsNode().boundsInRoot.top
        assertEquals(typeTopBefore, typeTopAfter, 1f)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h800dp")
    fun unmappedTypeErrorDisplaysInBottomBarBanner() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = AddTransactionFormState(type = null),
                        isLoadingAccounts = false,
                        isLoadingCategories = false,
                        validationError = TransactionFormValidationError.MissingRequiredField(
                            TransactionFormField.TYPE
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

        composeRule.onNodeWithText("Choose Expense, Income, or Transfer.").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w411dp-h640dp")
    fun savingWhileNoteFocusedClearsFocusRestoresKeypadPreservesTargetAndScrollsToError() {
        val harness = createHarness()
        harness.viewModel.selectSourceAccount(usdAccount.id)

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionScreen(viewModel = harness.viewModel, onBack = {})
            }
        }
        composeRule.waitForIdle()

        // Switch numeric target to reporting rate before focusing Note.
        composeRule.onNodeWithTag("transaction_reporting_rate").performScrollTo().performClick()
        composeRule.onNodeWithTag("transaction_note").performScrollTo().performClick()
        composeRule.onNodeWithTag("transaction_note").performTextInput("Dinner")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("transaction_note").assertIsFocused()
        composeRule.onNodeWithTag("numeric_keypad").assertDoesNotExist()

        composeRule.onNodeWithTag("save_transaction").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("transaction_note").assertIsNotFocused()
        composeRule.onNodeWithTag("numeric_keypad").assertIsDisplayed()
        composeRule.onNodeWithTag("transaction_amount_error").assertIsDisplayed()

        // Active numeric target (reporting rate) remained intact across Save focus clear.
        composeRule.onNodeWithTag("keypad_key_5").performClick()
        composeRule.waitForIdle()
        assertEquals("5", harness.viewModel.uiState.value.form.reportingRateText)
    }

    @Test
    @Config(qualifiers = "en")
    fun savingValidFormWhileNoteFocusedClearsFocusAndSubmits() {
        val harness = createHarness()
        var succeeded = false
        harness.viewModel.selectSourceAccount(egpAccount.id)
        harness.viewModel.selectCategory(StarterCategoryDefinitions.EXPENSE_FOOD_ID)
        harness.viewModel.updateAmount("45.00")

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionScreen(
                    viewModel = harness.viewModel,
                    onBack = {},
                    onSuccess = { succeeded = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("transaction_note").performScrollTo().performClick()
        composeRule.onNodeWithTag("transaction_note").performTextInput("Coffee")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("save_transaction").performClick()
        composeRule.waitForIdle()

        assertTrue(succeeded)
        assertEquals("Coffee", harness.created.single().note)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h800dp")
    fun transferFeeProgressivelyDisclosesRateAboveCategoriesAndCollapsesOnClear() {
        val harness = createHarness()
        harness.viewModel.selectType(TransactionFormType.TRANSFER)
        harness.viewModel.selectSourceAccount(usdAccount.id)
        harness.viewModel.selectDestinationAccount(egpAccount.id)
        harness.viewModel.updateAmount("100")
        harness.viewModel.updateReceivedAmount("5000")
        harness.viewModel.updateTransferRate("50")

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionScreen(viewModel = harness.viewModel, onBack = {})
            }
        }
        composeRule.waitForIdle()

        // Collapsed initially: fee input + subtle category summary visible; chips & rate hidden.
        composeRule.onNodeWithTag("transaction_transfer_fee_amount").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("transfer_fee_collapsed_category_summary").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("transaction_transfer_fee_reporting_rate").assertDoesNotExist()
        composeRule.onNodeWithTag("copy_transfer_rate_to_fee_button").assertDoesNotExist()
        composeRule.onNodeWithTag("transfer_fee_category_${StarterCategoryDefinitions.EXPENSE_FEES_ID}")
            .assertDoesNotExist()

        // Enter positive fee via keypad -> rate (above categories) and category chips appear.
        composeRule.onNodeWithTag("transaction_transfer_fee_amount").performScrollTo().performClick()
        composeRule.onNodeWithTag("keypad_key_2").performClick()
        composeRule.waitForIdle()

        val rateTop = composeRule.onNodeWithTag("transaction_transfer_fee_reporting_rate")
            .performScrollTo()
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot.top
        composeRule.onNodeWithTag("copy_transfer_rate_to_fee_button").performScrollTo().assertIsDisplayed()
        val categoryTop = composeRule.onNodeWithTag("transfer_fee_category_${StarterCategoryDefinitions.EXPENSE_FEES_ID}")
            .performScrollTo()
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot.top
        assertTrue(
            "Expected fee reporting rate ($rateTop) above fee category ($categoryTop)",
            rateTop < categoryTop
        )

        // Select another fee category, then clear fee to zero -> collapses while preserving selection.
        composeRule.onNodeWithTag("transfer_fee_category_${StarterCategoryDefinitions.EXPENSE_OTHER_ID}")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("transaction_transfer_fee_amount").performScrollTo().performClick()
        composeRule.onNodeWithTag("keypad_key_backspace").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("transaction_transfer_fee_reporting_rate").assertDoesNotExist()
        composeRule.onNodeWithTag("transfer_fee_category_${StarterCategoryDefinitions.EXPENSE_OTHER_ID}")
            .assertDoesNotExist()
        composeRule.onNodeWithTag("transfer_fee_collapsed_category_summary").performScrollTo().assertIsDisplayed()
        assertEquals(
            StarterCategoryDefinitions.EXPENSE_OTHER_ID,
            harness.viewModel.uiState.value.form.transferFeeCategoryId
        )
    }

    @Test
    @Config(qualifiers = "ar")
    fun arabicRtlPositiveFeeOnEgpTransferShowsCategoryChipsWithoutReportingRate() {
        val harness = createHarness()
        harness.viewModel.selectType(TransactionFormType.TRANSFER)
        harness.viewModel.selectSourceAccount(egpAccount.id)
        harness.viewModel.selectDestinationAccount(usdAccount.id)
        harness.viewModel.updateAmount("500")
        harness.viewModel.updateReceivedAmount("10")
        harness.viewModel.updateTransferRate("0.02")
        harness.viewModel.updateTransferFeeAmount("15")

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionScreen(viewModel = harness.viewModel, onBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("transfer_fee_category_${StarterCategoryDefinitions.EXPENSE_FEES_ID}")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("الرسوم والمصاريف").assertIsDisplayed()
        composeRule.onNodeWithTag("transaction_transfer_fee_reporting_rate").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "en")
    fun submittingLocksAllInteractiveControlsAndFailureReenablesThem() {
        val gate = CompletableDeferred<Unit>()
        val harness = createHarness(createGate = gate)
        harness.viewModel.selectSourceAccount(usdAccount.id)
        harness.viewModel.selectCategory(StarterCategoryDefinitions.EXPENSE_FOOD_ID)
        harness.viewModel.updateAmount("25")
        harness.viewModel.updateReportingRate("50")

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionScreen(viewModel = harness.viewModel, onBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("save_transaction").performClick()
        composeRule.waitForIdle()

        // While submitting, all interactive controls are disabled.
        composeRule.onNodeWithTag("save_transaction").assertIsNotEnabled()
        composeRule.onNodeWithText("Saving…").assertIsDisplayed()
        composeRule.onNodeWithTag("transaction_type_expense").assertIsNotEnabled()
        composeRule.onNodeWithTag("transaction_type_income").assertIsNotEnabled()
        composeRule.onNodeWithTag("transaction_type_transfer").assertIsNotEnabled()
        composeRule.onNodeWithTag("transaction_account_picker").assertIsNotEnabled()
        composeRule.onNodeWithTag("transaction_amount").assertIsNotEnabled()
        composeRule.onNodeWithTag("transaction_category_${StarterCategoryDefinitions.EXPENSE_FOOD_ID}")
            .assertIsNotEnabled()
        composeRule.onNodeWithTag("transaction_reporting_rate").assertIsNotEnabled()
        composeRule.onNodeWithTag("transaction_date_picker_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("transaction_time_picker_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("transaction_note").assertIsNotEnabled()
        ('0'..'9').forEach { digit ->
            composeRule.onNodeWithTag("keypad_key_$digit").assertIsNotEnabled()
        }
        composeRule.onNodeWithTag("keypad_key_dot").assertIsNotEnabled()
        composeRule.onNodeWithTag("keypad_key_backspace").assertIsNotEnabled()

        // Clicking disabled controls while submitting is ignored.
        composeRule.onNodeWithTag("keypad_key_9").performClick()
        composeRule.onNodeWithTag("save_transaction").performClick()
        composeRule.waitForIdle()
        assertEquals("25", harness.viewModel.uiState.value.form.amountText)
        assertEquals(1, harness.createAttempts)

        // Fail submission -> controls re-enable and error banner displays.
        gate.completeExceptionally(IllegalStateException("write failed"))
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Could not save the transaction. Try again.").assertIsDisplayed()
        composeRule.onNodeWithTag("save_transaction").assertIsEnabled()
        composeRule.onNodeWithTag("transaction_type_transfer").assertIsEnabled()
        composeRule.onNodeWithTag("transaction_account_picker").assertIsEnabled()
        composeRule.onNodeWithTag("transaction_amount").assertIsEnabled()
        composeRule.onNodeWithTag("transaction_note").assertIsEnabled()
        composeRule.onNodeWithTag("keypad_key_9").assertIsEnabled()
    }

    @Test
    @Config(qualifiers = "en")
    fun submittingLocksTransferAndFeeControls() {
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
                            transferFeeReportingRateText = "50"
                        ),
                        accounts = listOf(
                            com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel(
                                usdAccount.id,
                                usdAccount.name,
                                usdAccount.type,
                                usdAccount.currency.name
                            ),
                            com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel(
                                egpAccount.id,
                                egpAccount.name,
                                egpAccount.type,
                                egpAccount.currency.name
                            )
                        ),
                        categories = categories.map {
                            com.ward.expensetracker.feature.transactions.presentation.model.CategoryUiModel(
                                it.id,
                                it.name,
                                it.type
                            )
                        },
                        isLoadingAccounts = false,
                        isLoadingCategories = false,
                        isSubmitting = true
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

        composeRule.onNodeWithTag("transaction_source_account_picker").assertIsNotEnabled()
        composeRule.onNodeWithTag("transaction_destination_account_picker").assertIsNotEnabled()
        composeRule.onNodeWithTag("transaction_received_amount").assertIsNotEnabled()
        composeRule.onNodeWithTag("transaction_transfer_rate").assertIsNotEnabled()
        composeRule.onNodeWithTag("transaction_transfer_fee_amount").assertIsNotEnabled()
        composeRule.onNodeWithTag("transaction_transfer_fee_reporting_rate").assertIsNotEnabled()
        composeRule.onNodeWithTag("copy_transfer_rate_to_fee_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("transfer_fee_category_${StarterCategoryDefinitions.EXPENSE_FEES_ID}")
            .assertIsNotEnabled()
    }

    private fun createHarness(createGate: CompletableDeferred<Unit>? = null): TestHarness {
        val created = mutableListOf<Transaction>()
        var attempts = 0

        val accountRepo = object : AccountRepository {
            private val flow = MutableStateFlow(listOf(usdAccount, egpAccount))
            override fun observeAll(): Flow<List<Account>> = emptyFlow()
            override fun observeActive(): Flow<List<Account>> = flow
            override suspend fun getById(id: String): Account? = null
            override suspend fun create(account: Account) = Unit
            override suspend fun updateName(id: String, name: String, updatedAt: Instant) = Unit
            override suspend fun archive(id: String, archivedAt: Instant) = Unit
            override suspend fun unarchive(id: String, unarchivedAt: Instant) = Unit
        }
        val categoryRepo = object : CategoryRepository {
            private val flow = MutableStateFlow(categories)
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
                attempts++
                createGate?.await()
                created += transaction
            }
            override suspend fun createTransferWithFee(
                transfer: TransferTransaction,
                fee: ExpenseTransaction?
            ) {
                attempts++
                createGate?.await()
                created += transfer
                if (fee != null) created += fee
            }
            override suspend fun void(id: String, voidedAt: Instant) = Unit
        }

        val viewModel = AddTransactionViewModel(
            observeActiveAccountsUseCase = ObserveActiveAccountsUseCase(accountRepo),
            observeActiveCategoriesUseCase = ObserveActiveCategoriesUseCase(categoryRepo),
            createTransactionUseCase = CreateTransactionUseCase(txRepo),
            createTransferWithFeeUseCase = CreateTransferWithFeeUseCase(txRepo)
        ).apply {
            nowProvider = { now }
            zoneIdProvider = { utc }
            syncDefaultDateTime()
        }
        return TestHarness(
            viewModel = viewModel,
            created = created,
            getAttempts = { attempts }
        )
    }

    private class TestHarness(
        val viewModel: AddTransactionViewModel,
        val created: List<Transaction>,
        private val getAttempts: () -> Int
    ) {
        val createAttempts: Int get() = getAttempts()
    }
}
