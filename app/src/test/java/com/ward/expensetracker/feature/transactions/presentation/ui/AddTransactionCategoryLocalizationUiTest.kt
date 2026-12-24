package com.ward.expensetracker.feature.transactions.presentation.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.feature.categories.domain.model.StarterCategoryDefinitions
import com.ward.expensetracker.feature.transactions.presentation.model.CategoryUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormType
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionFormState
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionUiState
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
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
}
