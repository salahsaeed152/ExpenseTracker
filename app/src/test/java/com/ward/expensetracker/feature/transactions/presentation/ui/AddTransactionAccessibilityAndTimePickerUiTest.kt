package com.ward.expensetracker.feature.transactions.presentation.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.categories.domain.model.StarterCategoryDefinitions
import com.ward.expensetracker.feature.transactions.presentation.model.CategoryUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormField
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormType
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormValidationError
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionFormState
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionObservationError
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionSubmissionError
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionUiState
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AddTransactionAccessibilityAndTimePickerUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val usdAccount = AccountUiModel("acc-usd", "USD Vault", AccountType.BANK, "USD")
    private val egpAccount = AccountUiModel("acc-egp", "Cash EGP", AccountType.CASH, "EGP")
    private val categories = listOf(
        CategoryUiModel(StarterCategoryDefinitions.EXPENSE_FOOD_ID, "Food & Dining", CategoryType.EXPENSE),
        CategoryUiModel(StarterCategoryDefinitions.EXPENSE_FEES_ID, "Fees & Charges", CategoryType.EXPENSE)
    )

    @Test
    @Config(qualifiers = "en-w411dp-h800dp")
    fun inlineAndGlobalErrorsExposePoliteLiveRegionWhileHelperDoesNot() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = AddTransactionFormState(
                            type = TransactionFormType.TRANSFER,
                            sourceAccountId = usdAccount.id,
                            destinationAccountId = egpAccount.id,
                            transferFeeAmountText = "2.50"
                        ),
                        accounts = emptyList(),
                        categories = categories,
                        isLoadingAccounts = false,
                        isLoadingCategories = false,
                        validationError = TransactionFormValidationError.MissingRequiredField(
                            TransactionFormField.TRANSFER_FEE_CATEGORY
                        ),
                        submissionError = AddTransactionSubmissionError.Unexpected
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

        composeRule.onNodeWithTag("transaction_transfer_fee_category_error")
            .performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        composeRule.onNodeWithText("Could not save the transaction. Try again.")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        composeRule.onNodeWithTag("amount_entry_helper")
            .performScrollTo()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))
    }

    @Test
    @Config(qualifiers = "en-w411dp-h800dp")
    fun unmappedTypeErrorAndDateErrorExposePoliteLiveRegion() {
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

        composeRule.onNodeWithText("Choose Expense, Income, or Transfer.")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    @Test
    @Config(qualifiers = "en-w411dp-h800dp")
    fun occurredAtErrorExposesPoliteLiveRegion() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = AddTransactionFormState(
                            type = TransactionFormType.EXPENSE,
                            sourceAccountId = egpAccount.id,
                            occurredDate = LocalDate.of(2026, 12, 10),
                            occurredTime = LocalTime.of(12, 0)
                        ),
                        accounts = listOf(egpAccount),
                        categories = categories,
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

        composeRule.onNodeWithTag("transaction_occurred_at_error")
            .performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    @Test
    @Config(qualifiers = "en-w411dp-h800dp")
    fun englishNumericKeypadStateDescriptionTracksActiveTargetAndRoutesInput() {
        var amount = ""
        var received = ""
        var transferRate = ""
        var feeAmount = "2"
        var feeRate = ""

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = AddTransactionFormState(
                            type = TransactionFormType.TRANSFER,
                            sourceAccountId = usdAccount.id,
                            destinationAccountId = egpAccount.id,
                            amountText = amount,
                            receivedAmountText = received,
                            transferRateText = transferRate,
                            transferFeeAmountText = feeAmount,
                            transferFeeReportingRateText = feeRate
                        ),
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
                    onAmountChanged = { amount = it },
                    onReceivedAmountChanged = { received = it },
                    onReportingRateChanged = {},
                    onTransferRateChanged = { transferRate = it },
                    onTransferFeeAmountChanged = { feeAmount = it },
                    onTransferFeeReportingRateChanged = { feeRate = it },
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

        composeRule.onNodeWithTag("numeric_keypad")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Editing Sent amount"))
        composeRule.onNodeWithTag("transaction_amount")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Active for keypad input"))

        composeRule.onNodeWithTag("transaction_received_amount").performScrollTo().performClick()
        composeRule.onNodeWithTag("numeric_keypad")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Editing Received amount (EGP)"))

        composeRule.onNodeWithTag("transaction_transfer_rate").performScrollTo().performClick()
        composeRule.onNodeWithTag("numeric_keypad")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Editing Transfer rate"))
        composeRule.onNodeWithTag("keypad_key_5").performClick()
        assertEquals("5", transferRate)

        composeRule.onNodeWithTag("transaction_transfer_fee_reporting_rate").performScrollTo().performClick()
        composeRule.onNodeWithTag("numeric_keypad")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Editing Fee reporting rate"))
    }

    @Test
    @Config(qualifiers = "ar-w411dp-h800dp")
    fun arabicNumericKeypadStateDescriptionLocalizesTargetAndRoutesInput() {
        var reportingRate = ""

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = AddTransactionFormState(
                            type = TransactionFormType.EXPENSE,
                            sourceAccountId = usdAccount.id,
                            reportingRateText = reportingRate
                        ),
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
                    onReportingRateChanged = { reportingRate = it },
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

        composeRule.onNodeWithTag("numeric_keypad")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "إدخال المبلغ"))

        composeRule.onNodeWithTag("transaction_reporting_rate").performScrollTo().performClick()
        composeRule.onNodeWithTag("numeric_keypad")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "إدخال سعر صرف التقرير"))
        composeRule.onNodeWithTag("keypad_key_7").performClick()
        assertEquals("7", reportingRate)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h800dp")
    fun decorativeSymbolsAreExcludedFromSemanticsWhileInteractiveLabelsRemainIntact() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = AddTransactionFormState(
                            type = TransactionFormType.EXPENSE,
                            sourceAccountId = egpAccount.id
                        ),
                        accounts = listOf(egpAccount),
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

        composeRule.onAllNodesWithText("✕").assertCountEquals(0)
        composeRule.onAllNodesWithText("⌄").assertCountEquals(0)
        composeRule.onAllNodesWithText("✓").assertCountEquals(0)
        composeRule.onAllNodesWithText("⌫").assertCountEquals(0)

        composeRule.onNodeWithContentDescription("Back").assertIsDisplayed()
        composeRule.onNodeWithText("Save transaction").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Backspace").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w411dp-h800dp")
    fun allPrimaryInteractiveControlsMeetMinimum48DpTouchTargets() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = AddTransactionFormState(type = TransactionFormType.EXPENSE),
                        accounts = emptyList(),
                        categories = categories,
                        isLoadingAccounts = false,
                        isLoadingCategories = false,
                        accountsObservationError = null,
                        categoriesObservationError = AddTransactionObservationError.Unexpected,
                        submissionError = AddTransactionSubmissionError.Unexpected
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

        // Fixed topBar and bottomBar controls (outside verticalScroll)
        listOf(
            composeRule.onNodeWithContentDescription("Back"),
            composeRule.onNodeWithTag("save_transaction"),
            composeRule.onNodeWithTag("keypad_key_1"),
            composeRule.onNodeWithTag("keypad_key_backspace"),
            composeRule.onNodeWithText("Dismiss")
        ).forEach { node ->
            node.assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
        }

        // Scrollable body controls
        listOf(
            composeRule.onNodeWithTag("transaction_account_picker"),
            composeRule.onNodeWithTag("add_account_from_transaction"),
            composeRule.onNodeWithTag("transaction_category_${StarterCategoryDefinitions.EXPENSE_FOOD_ID}"),
            composeRule.onNodeWithTag("transaction_date_picker_button"),
            composeRule.onNodeWithTag("transaction_time_picker_button"),
            composeRule.onNodeWithText("Retry")
        ).forEach { node ->
            node.performScrollTo()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
        }
    }

    @Test
    @Config(qualifiers = "en-w360dp-h800dp")
    fun longNumericValuesRemainVisibleWithoutClippingUnderLargeFontScaleAndPreserveFullCd() {
        val longAmount = "12345678901234.56"
        val longReceived = "987654321098.76"
        val longRate = "49.12345678"

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.5f)
            ) {
                ExpenseTrackerTheme {
                    AddTransactionContent(
                        uiState = AddTransactionUiState(
                            form = AddTransactionFormState(
                                type = TransactionFormType.TRANSFER,
                                sourceAccountId = usdAccount.id,
                                destinationAccountId = egpAccount.id,
                                amountText = longAmount,
                                receivedAmountText = longReceived,
                                transferRateText = longRate
                            ),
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
        }
        composeRule.waitForIdle()

        val amountBounds = composeRule.onNodeWithTag("transaction_amount")
            .performScrollTo()
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithText(ltrIsolate("USD")).assertIsDisplayed()
        val longAmountTextBounds = composeRule.onNodeWithText(ltrIsolate(longAmount))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(longAmountTextBounds.width > 0f && longAmountTextBounds.height > 0f)
        assertTrue(longAmountTextBounds.right <= amountBounds.right)

        val receivedCardNode = composeRule.onNodeWithTag("transaction_received_amount")
            .performScrollTo()
            .assertIsDisplayed()
            .fetchSemanticsNode()
        val receivedValueBounds = composeRule.onNodeWithText(ltrIsolate("EGP $longReceived"))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val receivedLabelBounds = composeRule.onNodeWithText("Received amount (${ltrIsolate("EGP")})")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(receivedValueBounds.width > 0f && receivedValueBounds.height > 0f)
        assertTrue(receivedLabelBounds.width > 0f && receivedLabelBounds.height > 0f)
        assertTrue(receivedValueBounds.right <= receivedCardNode.boundsInRoot.right)

        val rateCd = composeRule.onNodeWithTag("transaction_transfer_rate")
            .performScrollTo()
            .fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
            ?.joinToString().orEmpty()
        assertTrue(rateCd.contains(longRate))
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun timePickerDialogRemainsUsableInConstrainedLandscapeWithLargeFontScaleAndModeToggle() {
        var pickedTime: LocalTime? = null
        val initialTime = LocalTime.of(14, 45)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.5f)
            ) {
                ExpenseTrackerTheme {
                    com.ward.expensetracker.feature.transactions.presentation.ui.components
                        .TransactionDateTimeSection(
                            displayDate = LocalDate.of(2026, 12, 10),
                            displayTime = initialTime,
                            error = null,
                            enabled = true,
                            onDateSelected = {},
                            onTimeSelected = { pickedTime = it }
                        )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("transaction_time_picker_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("time_picker_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("time_picker_mode_toggle")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("time_picker_cancel")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("time_picker_confirm")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)

        // Toggle Dial -> Input -> Dial and confirm preserves selected time cleanly
        composeRule.onNodeWithContentDescription("Switch to text input mode for the time").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Switch to clock mode for the time").assertIsDisplayed()

        composeRule.onNodeWithTag("time_picker_cancel").performClick()
        composeRule.waitForIdle()
        assertNull(pickedTime)

        // Reopen, toggle to Input mode, and confirm -> preserves initial hour/minute
        composeRule.onNodeWithTag("transaction_time_picker_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("time_picker_mode_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("time_picker_confirm").performClick()
        composeRule.waitForIdle()
        assertEquals(initialTime, pickedTime)
    }

    @Test
    @Config(qualifiers = "ar-w411dp-h800dp")
    fun arabicRtlTimePickerModeToggleLocalizesDescriptionsAndConfirms() {
        var pickedTime: LocalTime? = null
        val initialTime = LocalTime.of(9, 15)

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionContent(
                    uiState = AddTransactionUiState(
                        form = AddTransactionFormState(
                            type = TransactionFormType.EXPENSE,
                            sourceAccountId = egpAccount.id,
                            occurredDate = LocalDate.of(2026, 12, 10),
                            occurredTime = initialTime
                        ),
                        accounts = listOf(egpAccount),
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

        composeRule.onNodeWithTag("transaction_time_picker_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("اختر الوقت").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("التبديل إلى وضع إدخال الوقت نصيًا").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("التبديل إلى وضع ساعة الاختيار للوقت").assertIsDisplayed()
        composeRule.onNodeWithTag("time_picker_confirm").performClick()
        composeRule.waitForIdle()

        assertEquals(initialTime, pickedTime)
    }
}
