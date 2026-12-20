package com.ward.expensetracker.feature.transactions.presentation.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.CategoryUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormField
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormType
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormValidationError
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionSubmissionError
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionUiState
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class AddTransactionScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var state by mutableStateOf(AddTransactionUiState())
    private var accountPickerTarget by mutableStateOf<AccountPickerTarget?>(null)
    private var submitCount = 0
    private var retryAccountsCount = 0
    private var retryCategoriesCount = 0
    private var addAccountCount = 0

    @Before
    fun setUp() {
        state = AddTransactionUiState()
        accountPickerTarget = null
        submitCount = 0
        retryAccountsCount = 0
        retryCategoriesCount = 0
        addAccountCount = 0
    }

    @Test
    fun incomeExpenseSelectorRendersAndForwardsSelection() {
        setContent()

        composeRule.onNodeWithTag("transaction_type_income").performClick()

        assertEquals(TransactionFormType.INCOME, state.form.type)
        composeRule.onNodeWithTag("transaction_type_expense").assertIsDisplayed()
    }

    @Test
    fun accountPickerShowsActiveAccountAndSelectionUpdatesTheForm() {
        state = state.copy(
            form = state.form.copy(type = TransactionFormType.EXPENSE),
            accounts = listOf(AccountUiModel("cash", "Cash", AccountType.CASH, "EGP")),
            isLoadingAccounts = false
        )
        setContent()

        composeRule.onNodeWithTag("transaction_account_picker").performClick()
        composeRule.onNodeWithTag("account_option_cash").performClick()
        composeRule.waitForIdle()

        assertEquals("cash", state.form.sourceAccountId)
    }

    @Test
    fun categoryChipSelectionForwardsCategoryId() {
        state = state.copy(
            form = state.form.copy(type = TransactionFormType.EXPENSE),
            categories = listOf(CategoryUiModel("food", "Food", CategoryType.EXPENSE)),
            isLoadingCategories = false
        )
        setContent()

        composeRule.onNodeWithTag("transaction_category_food").performClick()

        assertEquals("food", state.form.categoryId)
    }

    @Test
    fun reportingRateAppearsOnlyForForeignCurrencyAccount() {
        state = state.copy(
            form = state.form.copy(type = TransactionFormType.EXPENSE, sourceAccountId = "cash"),
            accounts = listOf(AccountUiModel("cash", "Cash", AccountType.CASH, "EGP")),
            isLoadingAccounts = false
        )
        setContent()
        composeRule.onAllNodesWithText("Reporting rate").assertCountEquals(0)

        composeRule.runOnIdle {
            state = state.copy(
                form = state.form.copy(sourceAccountId = "usd"),
                accounts = state.accounts + AccountUiModel("usd", "USD Wallet", AccountType.WALLET, "USD")
            )
        }
        composeRule.onNodeWithText("Reporting rate").assertIsDisplayed()
        composeRule.onNodeWithText("1 USD = ? EGP").assertIsDisplayed()
    }

    @Test
    fun amountAndNoteInputsUpdateViewModelFacingState() {
        state = state.copy(
            form = state.form.copy(type = TransactionFormType.EXPENSE, sourceAccountId = "cash"),
            accounts = listOf(AccountUiModel("cash", "Cash", AccountType.CASH, "EGP")),
            isLoadingAccounts = false
        )
        setContent()

        enterKeypadText("12.40")
        composeRule.onNodeWithTag("transaction_note").performScrollTo().performTextInput("Lunch")

        assertEquals("12.40", state.form.amountText)
        assertEquals("Lunch", state.form.noteText)
    }

    @Test
    fun submittingDisablesSaveAndNormalSaveInvokesCallback() {
        state = state.copy(isSubmitting = true)
        setContent()

        composeRule.onNodeWithTag("save_transaction").assertIsNotEnabled()
        composeRule.onNodeWithText("Saving…").assertIsDisplayed()

        composeRule.runOnIdle { state = state.copy(isSubmitting = false) }
        composeRule.onNodeWithTag("save_transaction").assertIsEnabled().performClick()

        assertEquals(1, submitCount)
    }

    @Test
    fun validationAndSubmissionErrorsAreShown() {
        state = state.copy(
            validationError = TransactionFormValidationError.InvalidDecimal(TransactionFormField.AMOUNT),
            submissionError = AddTransactionSubmissionError.Unexpected
        )
        setContent()

        composeRule.onNodeWithText("Enter a valid number.").assertIsDisplayed()
        composeRule.onNodeWithText("Could not save the transaction. Try again.").assertIsDisplayed()
        composeRule.onNodeWithText("Dismiss").performClick()
        assertEquals(null, state.submissionError)
    }

    @Test
    fun accountAndCategoryObservationErrorsExposeIndependentRetryActions() {
        state = state.copy(
            accountsObservationError = com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionObservationError.Unexpected,
            categoriesObservationError = com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionObservationError.Unexpected,
            isLoadingAccounts = false,
            isLoadingCategories = false
        )
        setContent()

        composeRule.onNodeWithText("Accounts could not be loaded.").assertIsDisplayed()
        composeRule.onAllNodesWithText("Retry")[0].performClick()
        composeRule.onNodeWithText("Categories could not be loaded.").assertIsDisplayed()
        composeRule.onAllNodesWithText("Retry")[1].performClick()

        assertEquals(1, retryAccountsCount)
        assertEquals(1, retryCategoriesCount)
    }

    @Test
    fun transferSelectorRendersAndForwardsSelection() {
        setContent()

        composeRule.onNodeWithTag("transaction_type_transfer").assertIsDisplayed().performClick()

        assertEquals(TransactionFormType.TRANSFER, state.form.type)
    }

    @Test
    fun sameCurrencyTransferHidesCategoriesReportingRateAndCrossCurrencyFields() {
        state = state.copy(
            form = state.form.copy(
                type = TransactionFormType.TRANSFER,
                sourceAccountId = "usd1",
                destinationAccountId = "usd2"
            ),
            accounts = listOf(
                AccountUiModel("usd1", "USD Bank", AccountType.BANK, "USD"),
                AccountUiModel("usd2", "USD Cash", AccountType.CASH, "USD")
            ),
            categories = listOf(CategoryUiModel("food", "Food", CategoryType.EXPENSE)),
            isLoadingAccounts = false,
            isLoadingCategories = false
        )
        setContent()

        composeRule.onNodeWithTag("transaction_source_account_picker").assertIsDisplayed()
        composeRule.onNodeWithTag("transaction_destination_account_picker").assertIsDisplayed()
        composeRule.onNodeWithTag("transaction_amount").assertIsDisplayed()
        composeRule.onAllNodesWithText("Received amount").assertCountEquals(0)
        composeRule.onAllNodesWithText("Transfer rate").assertCountEquals(0)
        composeRule.onAllNodesWithText("Reporting rate").assertCountEquals(0)
        composeRule.onAllNodesWithText("Food").assertCountEquals(0)
    }

    @Test
    fun crossCurrencyTransferShowsAndUpdatesReceivedAmountAndTransferRate() {
        state = state.copy(
            form = state.form.copy(
                type = TransactionFormType.TRANSFER,
                sourceAccountId = "usd",
                destinationAccountId = "egp"
            ),
            accounts = listOf(
                AccountUiModel("usd", "USD Wallet", AccountType.WALLET, "USD"),
                AccountUiModel("egp", "EGP Cash", AccountType.CASH, "EGP")
            ),
            categories = listOf(CategoryUiModel("food", "Food", CategoryType.EXPENSE)),
            isLoadingAccounts = false,
            isLoadingCategories = false
        )
        setContent()

        composeRule.onNodeWithText("Sent amount (USD)").assertIsDisplayed()
        composeRule.onNodeWithText("Received amount (EGP)").assertIsDisplayed()
        composeRule.onNodeWithText("Transfer rate").assertIsDisplayed()
        composeRule.onNodeWithText("1 USD = ? EGP").assertIsDisplayed()
        composeRule.onAllNodesWithText("Reporting rate").assertCountEquals(0)
        composeRule.onAllNodesWithText("Food").assertCountEquals(0)

        composeRule.onNodeWithTag("transaction_received_amount").performScrollTo().performClick()
        enterKeypadText("4950.00")
        composeRule.onNodeWithTag("transaction_transfer_rate").performScrollTo().performClick()
        enterKeypadText("49.50")

        assertEquals("4950.00", state.form.receivedAmountText)
        assertEquals("49.50", state.form.transferRateText)
    }

    @Test
    fun transferAccountPickersUpdateSourceAndDestinationIndependently() {
        state = state.copy(
            form = state.form.copy(type = TransactionFormType.TRANSFER),
            accounts = listOf(
                AccountUiModel("cash", "Cash", AccountType.CASH, "EGP"),
                AccountUiModel("bank", "Bank", AccountType.BANK, "USD")
            ),
            isLoadingAccounts = false
        )
        setContent()

        composeRule.onNodeWithTag("transaction_source_account_picker").performClick()
        composeRule.onNodeWithTag("account_option_cash").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("transaction_destination_account_picker").performClick()
        composeRule.onNodeWithTag("account_option_bank").performClick()
        composeRule.waitForIdle()

        assertEquals("cash", state.form.sourceAccountId)
        assertEquals("bank", state.form.destinationAccountId)
    }

    @Test
    fun sameAccountTransferValidationErrorIsDisplayed() {
        state = state.copy(
            form = state.form.copy(
                type = TransactionFormType.TRANSFER,
                sourceAccountId = "cash",
                destinationAccountId = "cash"
            ),
            accounts = listOf(AccountUiModel("cash", "Cash", AccountType.CASH, "EGP")),
            validationError = TransactionFormValidationError.SameAccountTransfer,
            isLoadingAccounts = false
        )
        setContent()

        composeRule.onNodeWithText("Choose two different accounts.").assertIsDisplayed()
    }

    @Test
    fun customKeypadRendersPreventsDuplicateDecimalsAndSupportsFullBackspace() {
        state = state.copy(
            form = state.form.copy(type = TransactionFormType.EXPENSE, sourceAccountId = "cash"),
            accounts = listOf(AccountUiModel("cash", "Cash", AccountType.CASH, "EGP")),
            isLoadingAccounts = false
        )
        setContent()

        composeRule.onNodeWithTag("numeric_keypad").assertIsDisplayed()
        ('0'..'9').forEach { digit ->
            composeRule.onNodeWithTag("keypad_key_$digit").assertIsDisplayed()
        }
        composeRule.onNodeWithTag("keypad_key_dot").assertIsDisplayed()
        composeRule.onNodeWithTag("keypad_key_backspace").assertIsDisplayed()

        enterKeypadText("1..2")
        assertEquals("1.2", state.form.amountText)

        repeat(3) {
            composeRule.onNodeWithTag("keypad_key_backspace").performClick()
        }
        assertEquals("", state.form.amountText)
    }

    @Test
    fun switchingNumericFieldsUpdatesTargetedFieldWithoutOverwritingOthers() {
        state = state.copy(
            form = state.form.copy(
                type = TransactionFormType.TRANSFER,
                sourceAccountId = "usd",
                destinationAccountId = "egp"
            ),
            accounts = listOf(
                AccountUiModel("usd", "USD Wallet", AccountType.WALLET, "USD"),
                AccountUiModel("egp", "EGP Cash", AccountType.CASH, "EGP")
            ),
            isLoadingAccounts = false
        )
        setContent()

        enterKeypadText("100.25")
        composeRule.onNodeWithTag("transaction_received_amount").performScrollTo().performClick()
        enterKeypadText("5012.5")
        composeRule.onNodeWithTag("transaction_transfer_rate").performScrollTo().performClick()
        enterKeypadText("50.125")

        assertEquals("100.25", state.form.amountText)
        assertEquals("5012.5", state.form.receivedAmountText)
        assertEquals("50.125", state.form.transferRateText)
    }

    @Test
    fun customKeypadFieldsDoNotExposeEditableTextOrSystemKeyboardSemantics() {
        state = state.copy(
            form = state.form.copy(
                type = TransactionFormType.TRANSFER,
                sourceAccountId = "usd",
                destinationAccountId = "egp"
            ),
            accounts = listOf(
                AccountUiModel("usd", "USD Wallet", AccountType.WALLET, "USD"),
                AccountUiModel("egp", "EGP Cash", AccountType.CASH, "EGP")
            ),
            isLoadingAccounts = false
        )
        setContent()

        val noSystemKeyboard = SemanticsMatcher.keyNotDefined(SemanticsProperties.EditableText)
            .and(SemanticsMatcher.keyNotDefined(SemanticsActions.SetText))

        composeRule.onNodeWithTag("transaction_amount").assert(noSystemKeyboard)
        composeRule.onNodeWithTag("transaction_received_amount").assert(noSystemKeyboard)
        composeRule.onNodeWithTag("transaction_transfer_rate").assert(noSystemKeyboard)
    }

    @Test
    fun transferAccountPickerDisablesAlreadySelectedOppositeAccount() {
        state = state.copy(
            form = state.form.copy(
                type = TransactionFormType.TRANSFER,
                sourceAccountId = "cash"
            ),
            accounts = listOf(
                AccountUiModel("cash", "Cash", AccountType.CASH, "EGP"),
                AccountUiModel("bank", "Bank", AccountType.BANK, "USD")
            ),
            isLoadingAccounts = false
        )
        setContent()

        composeRule.onNodeWithTag("transaction_destination_account_picker").performClick()
        composeRule.onNodeWithTag("account_option_cash").assertIsNotEnabled()
        composeRule.onNodeWithText("CASH · EGP · Already selected").assertIsDisplayed()
        composeRule.onNodeWithTag("account_option_bank").performClick()
        composeRule.waitForIdle()

        assertEquals("bank", state.form.destinationAccountId)
    }

    @Test
    fun expenseIsSelectedByDefault() {
        setContent()

        composeRule.onNodeWithTag("transaction_type_expense").assertIsSelected()
        composeRule.onNodeWithTag("transaction_type_income").assertIsNotSelected()
        composeRule.onNodeWithTag("transaction_type_transfer").assertIsNotSelected()
    }

    @Test
    fun keypadIsDisabledAndShowsGuidanceWhenNoAccountIsSelected() {
        state = state.copy(
            accounts = listOf(AccountUiModel("cash", "Cash", AccountType.CASH, "EGP")),
            isLoadingAccounts = false
        )
        setContent()

        composeRule.onNodeWithTag("transaction_amount").assertIsNotEnabled()
        assertAllKeypadKeysDisabled()
        composeRule.onNodeWithTag("amount_entry_helper").assertIsDisplayed()
        composeRule.onNodeWithText("Select an account first to enter an amount.").assertIsDisplayed()
    }

    @Test
    fun transferDisablesKeypadAndShowsContextualGuidanceUntilBothDifferentAccountsSelected() {
        state = state.copy(
            form = state.form.copy(type = TransactionFormType.TRANSFER),
            accounts = listOf(
                AccountUiModel("cash", "Cash", AccountType.CASH, "EGP"),
                AccountUiModel("bank", "Bank", AccountType.BANK, "USD")
            ),
            isLoadingAccounts = false
        )
        setContent()

        assertAllKeypadKeysDisabled()
        composeRule.onNodeWithText("Select source and destination accounts to enter an amount.")
            .assertIsDisplayed()

        composeRule.runOnIdle {
            state = state.copy(form = state.form.copy(sourceAccountId = "cash"))
        }
        assertAllKeypadKeysDisabled()
        composeRule.onNodeWithText("Select a destination account to enter an amount.")
            .assertIsDisplayed()

        composeRule.runOnIdle {
            state = state.copy(form = state.form.copy(sourceAccountId = null, destinationAccountId = "bank"))
        }
        assertAllKeypadKeysDisabled()
        composeRule.onNodeWithText("Select a source account to enter an amount.")
            .assertIsDisplayed()

        composeRule.runOnIdle {
            state = state.copy(form = state.form.copy(sourceAccountId = "cash", destinationAccountId = "bank"))
        }
        assertAllKeypadKeysEnabled()
        composeRule.onAllNodesWithText("Select source and destination accounts to enter an amount.")
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("Select a source account to enter an amount.")
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("Select a destination account to enter an amount.")
            .assertCountEquals(0)
    }

    @Test
    fun transferWithSameSourceAndDestinationKeepsKeypadDisabled() {
        state = state.copy(
            form = state.form.copy(
                type = TransactionFormType.TRANSFER,
                sourceAccountId = "cash",
                destinationAccountId = "cash"
            ),
            accounts = listOf(AccountUiModel("cash", "Cash", AccountType.CASH, "EGP")),
            isLoadingAccounts = false
        )
        setContent()

        composeRule.onNodeWithTag("transaction_amount").assertIsNotEnabled()
        assertAllKeypadKeysDisabled()
        composeRule.onNodeWithText("Choose two different accounts to enter an amount.")
            .assertIsDisplayed()
    }

    @Test
    fun emptyActiveAccountsShowGuidanceDisableKeypadAndInvokeAddAccountCallback() {
        state = state.copy(
            accounts = emptyList(),
            isLoadingAccounts = false,
            accountsObservationError = null
        )
        setContent()

        composeRule.onNodeWithTag("transaction_amount").assertIsNotEnabled()
        assertAllKeypadKeysDisabled()
        composeRule.onNodeWithText("No active accounts available. Add an account first.")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("add_account_from_transaction")
            .assertIsDisplayed()
            .performClick()

        assertEquals(1, addAccountCount)
    }

    private fun assertAllKeypadKeysDisabled() {
        allKeypadTags().forEach { tag ->
            composeRule.onNodeWithTag(tag).assertIsNotEnabled()
        }
    }

    private fun assertAllKeypadKeysEnabled() {
        allKeypadTags().forEach { tag ->
            composeRule.onNodeWithTag(tag).assertIsEnabled()
        }
    }

    private fun allKeypadTags(): List<String> =
        ('0'..'9').map { "keypad_key_$it" } + listOf("keypad_key_dot", "keypad_key_backspace")

    private fun enterKeypadText(value: String) {
        value.forEach { ch ->
            val tag = when (ch) {
                '.' -> "keypad_key_dot"
                else -> "keypad_key_$ch"
            }
            composeRule.onNodeWithTag(tag).performClick()
        }
    }

    private fun setContent() {
        composeRule.setContent {
            MaterialTheme {
                AddTransactionContent(
                    uiState = state,
                    accountPickerTarget = accountPickerTarget,
                    onBack = {},
                    onTypeSelected = { type -> state = state.copy(form = state.form.copy(type = type)) },
                    onAccountPickerRequested = { target -> accountPickerTarget = target },
                    onAccountPickerDismissed = { accountPickerTarget = null },
                    onAccountSelected = { target, id ->
                        state = when (target) {
                            AccountPickerTarget.SOURCE -> state.copy(form = state.form.copy(sourceAccountId = id))
                            AccountPickerTarget.DESTINATION -> state.copy(form = state.form.copy(destinationAccountId = id))
                        }
                        accountPickerTarget = null
                    },
                    onAddAccount = { addAccountCount++ },
                    onCategorySelected = { id -> state = state.copy(form = state.form.copy(categoryId = id)) },
                    onAmountChanged = { value -> state = state.copy(form = state.form.copy(amountText = value)) },
                    onReceivedAmountChanged = { value -> state = state.copy(form = state.form.copy(receivedAmountText = value)) },
                    onReportingRateChanged = { value -> state = state.copy(form = state.form.copy(reportingRateText = value)) },
                    onTransferRateChanged = { value -> state = state.copy(form = state.form.copy(transferRateText = value)) },
                    onNoteChanged = { value -> state = state.copy(form = state.form.copy(noteText = value)) },
                    onRetryAccounts = { retryAccountsCount++ },
                    onRetryCategories = { retryCategoriesCount++ },
                    onClearValidationError = { state = state.copy(validationError = null) },
                    onClearSubmissionError = { state = state.copy(submissionError = null) },
                    onSubmit = { submitCount++ }
                )
            }
        }
    }
}
