package com.ward.expensetracker.feature.transactions.presentation.ui.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.feature.categories.domain.model.StarterCategoryDefinitions
import com.ward.expensetracker.feature.transactions.presentation.model.CategoryUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormField
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormType
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormValidationError
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionFormState
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TransactionFormModularComponentsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun validationErrorTargetFieldMapsAllVariantsDeterministically() {
        assertEquals(
            TransactionFormField.DESTINATION_ACCOUNT,
            TransactionFormValidationError.SameAccountTransfer.targetField()
        )
        assertEquals(
            TransactionFormField.OCCURRED_AT,
            TransactionFormValidationError.FutureTimestamp.targetField()
        )
        assertEquals(
            TransactionFormField.OCCURRED_AT,
            TransactionFormValidationError.InvalidLocalTimeGap.targetField()
        )
        assertEquals(
            TransactionFormField.TRANSFER_FEE,
            TransactionFormValidationError.NegativeTransferFee.targetField()
        )
        assertEquals(
            TransactionFormField.TRANSFER_FEE_CATEGORY,
            TransactionFormValidationError.InvalidFeeCategoryType.targetField()
        )
        assertEquals(
            TransactionFormField.REPORTING_RATE,
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.REPORTING_RATE)
                .targetField()
        )
    }

    @Test
    fun hasInlineFieldErrorMatchesVisibleFormSectionsAcrossModes() {
        assertFalse(
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.TYPE)
                .hasInlineFieldError(
                    type = TransactionFormType.EXPENSE,
                    isCrossCurrencyTransfer = false,
                    showReportingRate = false,
                    sourceAccountCurrencyCode = "EGP"
                )
        )
        assertFalse(
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.CATEGORY)
                .hasInlineFieldError(
                    type = TransactionFormType.TRANSFER,
                    isCrossCurrencyTransfer = false,
                    showReportingRate = false,
                    sourceAccountCurrencyCode = "EGP"
                )
        )
        assertFalse(
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.SOURCE_ACCOUNT)
                .hasInlineFieldError(
                    type = TransactionFormType.INCOME,
                    isCrossCurrencyTransfer = false,
                    showReportingRate = false,
                    sourceAccountCurrencyCode = null
                )
        )
        assertTrue(
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.RECEIVED_AMOUNT)
                .hasInlineFieldError(
                    type = TransactionFormType.TRANSFER,
                    isCrossCurrencyTransfer = true,
                    showReportingRate = false,
                    sourceAccountCurrencyCode = "USD"
                )
        )
        assertFalse(
            TransactionFormValidationError.MissingRequiredField(
                TransactionFormField.TRANSFER_FEE_REPORTING_RATE
            ).hasInlineFieldError(
                type = TransactionFormType.TRANSFER,
                isCrossCurrencyTransfer = false,
                showReportingRate = false,
                sourceAccountCurrencyCode = "EGP"
            )
        )
        assertTrue(
            TransactionFormValidationError.MissingRequiredField(
                TransactionFormField.TRANSFER_FEE_REPORTING_RATE
            ).hasInlineFieldError(
                type = TransactionFormType.TRANSFER,
                isCrossCurrencyTransfer = false,
                showReportingRate = false,
                sourceAccountCurrencyCode = "USD"
            )
        )
    }

    @Test
    fun applyKeypadKeyRoutesOnlyToActiveTargetAndEnforcesPrecisionCaps() {
        var amountResult: String? = null
        var feeRateResult: String? = null
        val form = AddTransactionFormState(
            amountText = "12.34",
            transferFeeReportingRateText = "49.1234567"
        )

        applyKeypadKeyToActiveTarget(
            target = NumericInputTarget.AMOUNT,
            key = NumericKeypadKey.Digit('5'),
            form = form,
            onAmountChanged = { amountResult = it },
            onReceivedAmountChanged = { error("Unexpected RECEIVED_AMOUNT update") },
            onTransferRateChanged = { error("Unexpected TRANSFER_RATE update") },
            onReportingRateChanged = { error("Unexpected REPORTING_RATE update") },
            onTransferFeeAmountChanged = { error("Unexpected TRANSFER_FEE_AMOUNT update") },
            onTransferFeeReportingRateChanged = { error("Unexpected TRANSFER_FEE_REPORTING_RATE update") }
        )
        assertEquals("12.34", amountResult)

        applyKeypadKeyToActiveTarget(
            target = NumericInputTarget.TRANSFER_FEE_REPORTING_RATE,
            key = NumericKeypadKey.Digit('8'),
            form = form,
            onAmountChanged = { error("Unexpected AMOUNT update") },
            onReceivedAmountChanged = { error("Unexpected RECEIVED_AMOUNT update") },
            onTransferRateChanged = { error("Unexpected TRANSFER_RATE update") },
            onReportingRateChanged = { error("Unexpected REPORTING_RATE update") },
            onTransferFeeAmountChanged = { error("Unexpected TRANSFER_FEE_AMOUNT update") },
            onTransferFeeReportingRateChanged = { feeRateResult = it }
        )
        assertEquals("49.12345678", feeRateResult)
    }

    @Test
    @Config(qualifiers = "en")
    fun categoryChipGridReportsSelectionStateCleanlyToCallerRules() {
        val categories = listOf(
            CategoryUiModel(StarterCategoryDefinitions.EXPENSE_FOOD_ID, "Food & Dining", CategoryType.EXPENSE),
            CategoryUiModel(StarterCategoryDefinitions.EXPENSE_FEES_ID, "Fees & Charges", CategoryType.EXPENSE)
        )
        val clicks = mutableListOf<Pair<String, Boolean>>()

        composeRule.setContent {
            ExpenseTrackerTheme {
                CategoryChipGrid(
                    categories = categories,
                    selectedCategoryId = StarterCategoryDefinitions.EXPENSE_FOOD_ID,
                    enabled = true,
                    testTagPrefix = "test_cat_",
                    onCategoryClick = { category, selected ->
                        clicks += category.id to selected
                    }
                )
            }
        }

        composeRule.onNodeWithTag("test_cat_${StarterCategoryDefinitions.EXPENSE_FOOD_ID}")
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithTag("test_cat_${StarterCategoryDefinitions.EXPENSE_FEES_ID}")
            .assertIsDisplayed()
            .performClick()

        assertEquals(
            listOf(
                StarterCategoryDefinitions.EXPENSE_FOOD_ID to true,
                StarterCategoryDefinitions.EXPENSE_FEES_ID to false
            ),
            clicks
        )
    }
}
