package com.ward.expensetracker.feature.transactions.presentation.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.categories.domain.model.StarterCategoryDefinitions
import com.ward.expensetracker.feature.transactions.presentation.model.AccountImpactDirection
import com.ward.expensetracker.feature.transactions.presentation.model.LinkedTransferFeeStatus
import com.ward.expensetracker.feature.transactions.presentation.model.LinkedTransferFeeUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.MoneyUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.ReportingRateUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionAccountImpact
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionAccountRef
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionCategoryRef
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryItemUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryTitle
import com.ward.expensetracker.feature.transactions.presentation.model.TransferAccountPerspective
import com.ward.expensetracker.feature.transactions.presentation.model.TransferRateUiModel
import com.ward.expensetracker.feature.transactions.presentation.ui.components.TransactionDetailSheet
import com.ward.expensetracker.feature.transactions.presentation.ui.components.TransactionHistoryRow
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TransactionHistoryAndDetailLocalizationUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val now = Instant.parse("2026-04-01T10:00:00Z")
    private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        .withLocale(Locale.forLanguageTag("ar"))
        .withZone(ZoneId.of("UTC"))

    @Test
    @Config(qualifiers = "ar")
    fun historyRows_isolateAmountsPreserveTalkBackAndLocalizeStarterAndArchivedCategories() {
        val negativeExpense = TransactionHistoryItemUiModel.Expense(
            id = "exp-starter",
            occurredAt = now,
            createdAt = now,
            note = null,
            title = TransactionHistoryTitle.Resolved("Food & Dining"),
            isVoided = false,
            voidedAt = null,
            isExcludedByVoidedParentTransfer = false,
            isExcludedFromCalculations = false,
            primaryAmountDisplay = "-75.25 USD",
            accountImpact = null,
            sourceAccount = TransactionAccountRef("usd", "بطاقة دولار", false),
            amount = MoneyUiModel(7_525, Currency.USD),
            category = TransactionCategoryRef(
                id = StarterCategoryDefinitions.EXPENSE_FOOD_ID,
                name = "Food & Dining",
                isArchived = true,
                isMissing = false
            ),
            transferFeeForId = null,
            reportingRate = ReportingRateUiModel(Currency.USD, BigDecimal("49.5"), now)
        )

        val positiveIncome = TransactionHistoryItemUiModel.Income(
            id = "inc-custom",
            occurredAt = now,
            createdAt = now,
            note = null,
            title = TransactionHistoryTitle.Resolved("Side Gig"),
            isVoided = false,
            voidedAt = null,
            isExcludedByVoidedParentTransfer = false,
            isExcludedFromCalculations = false,
            primaryAmountDisplay = "+1,250.50 SAR",
            accountImpact = TransactionAccountImpact(
                direction = AccountImpactDirection.INFLOW,
                amount = MoneyUiModel(125_050, Currency.SAR),
                formattedDisplay = "+1,250.50 SAR"
            ),
            destinationAccount = TransactionAccountRef("sar", "محفظة", false),
            amount = MoneyUiModel(125_050, Currency.SAR),
            category = TransactionCategoryRef(
                id = "custom-cat-1",
                name = "Side Gig",
                isArchived = false,
                isMissing = false
            ),
            reportingRate = ReportingRateUiModel(Currency.SAR, BigDecimal("13.2"), now)
        )

        val missingCatExpense = TransactionHistoryItemUiModel.Expense(
            id = "exp-missing",
            occurredAt = now,
            createdAt = now,
            note = null,
            title = TransactionHistoryTitle.UnavailableCategory,
            isVoided = false,
            voidedAt = null,
            isExcludedByVoidedParentTransfer = false,
            isExcludedFromCalculations = false,
            primaryAmountDisplay = "-20.00 EGP",
            accountImpact = null,
            sourceAccount = TransactionAccountRef("egp", "كاش", false),
            amount = MoneyUiModel(2_000, Currency.EGP),
            category = TransactionCategoryRef(
                id = "deleted-cat",
                name = "Unavailable category",
                isArchived = false,
                isMissing = true
            ),
            transferFeeForId = null,
            reportingRate = ReportingRateUiModel(Currency.EGP, BigDecimal.ONE, now)
        )

        val transferItem = TransactionHistoryItemUiModel.Transfer(
            id = "tr-1",
            occurredAt = now,
            createdAt = now,
            note = null,
            title = TransactionHistoryTitle.TransferDefault,
            isVoided = false,
            voidedAt = null,
            isExcludedByVoidedParentTransfer = false,
            isExcludedFromCalculations = false,
            primaryAmountDisplay = "100.00 USD",
            secondaryAmountDisplay = "4,950.00 EGP",
            accountImpact = null,
            sourceAccount = TransactionAccountRef("usd", "دولار", false),
            destinationAccount = TransactionAccountRef("egp", "جنيه", false),
            sentAmount = MoneyUiModel(10_000, Currency.USD),
            receivedAmount = MoneyUiModel(495_000, Currency.EGP),
            sentAmountDisplay = "100.00 USD",
            receivedAmountDisplay = "4,950.00 EGP",
            isCrossCurrency = true,
            appliedRate = TransferRateUiModel(Currency.USD, Currency.EGP, BigDecimal("49.5"), now),
            accountPerspective = TransferAccountPerspective.GLOBAL
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    androidx.compose.foundation.layout.Column {
                        TransactionHistoryRow(negativeExpense, timeFormatter, onClick = {})
                        TransactionHistoryRow(positiveIncome, timeFormatter, onClick = {})
                        TransactionHistoryRow(missingCatExpense, timeFormatter, onClick = {})
                        TransactionHistoryRow(transferItem, timeFormatter, onClick = {})
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Starter category title + archived badge localized in Arabic
        composeRule.onNodeWithText("الطعام والمطاعم").assertIsDisplayed()
        composeRule.onNodeWithText("الطعام والمطاعم (مؤرشف)").assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("-75.25 USD")).assertIsDisplayed()

        // TalkBack contentDescription keeps natural order without Unicode LRI/PDI control characters
        composeRule.onNodeWithTag("transaction_history_row_exp-starter")
            .assert(
                SemanticsMatcher("contentDescription omits bidi control chars") { node ->
                    val cd = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                        .joinToString()
                    cd.contains("الطعام والمطاعم") &&
                        cd.contains("-75.25 USD") &&
                        !cd.contains('\u2066') &&
                        !cd.contains('\u2069')
                }
            )

        // Custom category preserved verbatim, positive income isolated
        composeRule.onNodeWithText("Side Gig").assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("+1,250.50 SAR")).assertIsDisplayed()

        // Missing category fallback localized
        composeRule.onNodeWithText("فئة غير متاحة").assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("-20.00 EGP")).assertIsDisplayed()

        // Transfer primary and secondary amounts isolated with RTL arrow
        composeRule.onNodeWithText(ltrIsolate("100.00 USD")).assertIsDisplayed()
        composeRule.onNodeWithText("← ${ltrIsolate("4,950.00 EGP")}").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar")
    fun detailSheet_expenseIsolatesAmountAndReportingRateAndLocalizesCategory() {
        val expense = TransactionHistoryItemUiModel.Expense(
            id = "exp-detail",
            occurredAt = now,
            createdAt = now,
            note = null,
            title = TransactionHistoryTitle.Resolved("Health"),
            isVoided = false,
            voidedAt = null,
            isExcludedByVoidedParentTransfer = false,
            isExcludedFromCalculations = false,
            primaryAmountDisplay = "-320.00 USD",
            accountImpact = null,
            sourceAccount = TransactionAccountRef("usd", "USD", false),
            amount = MoneyUiModel(32_000, Currency.USD),
            category = TransactionCategoryRef(
                id = StarterCategoryDefinitions.EXPENSE_HEALTH_ID,
                name = "Health",
                isArchived = false,
                isMissing = false
            ),
            transferFeeForId = null,
            reportingRate = ReportingRateUiModel(Currency.USD, BigDecimal("49.5"), now)
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    TransactionDetailSheet(
                        item = expense,
                        isConfirmingVoid = false,
                        isVoiding = false,
                        mutationError = null,
                        onRequestVoidConfirm = {},
                        onConfirmVoid = {},
                        onDismissVoidConfirm = {},
                        onDismissSheet = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Appears in summary header and detail category row
        assertEquals(2, composeRule.onAllNodesWithText("الصحة").fetchSemanticsNodes().size)
        // Appears in summary card and amount field row
        assertEquals(2, composeRule.onAllNodesWithText(ltrIsolate("-320.00 USD")).fetchSemanticsNodes().size)
        composeRule.onNodeWithText(ltrIsolate("1 USD = 49.5 EGP")).performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar")
    fun detailSheet_transferAndVoidDialogIsolateSentReceivedRateAndLinkedFee() {
        val transfer = TransactionHistoryItemUiModel.Transfer(
            id = "tr-detail",
            occurredAt = now,
            createdAt = now,
            note = null,
            title = TransactionHistoryTitle.TransferDefault,
            isVoided = false,
            voidedAt = null,
            isExcludedByVoidedParentTransfer = false,
            isExcludedFromCalculations = false,
            primaryAmountDisplay = "100.00 USD",
            secondaryAmountDisplay = "4,950.00 EGP",
            accountImpact = null,
            sourceAccount = TransactionAccountRef("usd", "دولار", false),
            destinationAccount = TransactionAccountRef("egp", "جنيه", false),
            sentAmount = MoneyUiModel(10_000, Currency.USD),
            receivedAmount = MoneyUiModel(495_000, Currency.EGP),
            sentAmountDisplay = "100.00 USD",
            receivedAmountDisplay = "4,950.00 EGP",
            isCrossCurrency = true,
            appliedRate = TransferRateUiModel(Currency.USD, Currency.EGP, BigDecimal("49.5"), now),
            accountPerspective = TransferAccountPerspective.GLOBAL,
            linkedFee = LinkedTransferFeeUiModel(
                id = "fee-1",
                amount = MoneyUiModel(500, Currency.USD),
                formattedAmount = "-5.00 USD",
                status = LinkedTransferFeeStatus.ACTIVE
            )
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    TransactionDetailSheet(
                        item = transfer,
                        isConfirmingVoid = true,
                        isVoiding = false,
                        mutationError = null,
                        onRequestVoidConfirm = {},
                        onConfirmVoid = {},
                        onDismissVoidConfirm = {},
                        onDismissSheet = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Summary + Sent field both display isolated sent amount
        assertEquals(2, composeRule.onAllNodesWithText(ltrIsolate("100.00 USD")).fetchSemanticsNodes().size)
        composeRule.onNodeWithText("← ${ltrIsolate("4,950.00 EGP")}").assertIsDisplayed()
        composeRule.onNodeWithText(ltrIsolate("4,950.00 EGP")).assertExists()
        composeRule.onNodeWithText(ltrIsolate("1 USD = 49.5 EGP")).assertExists()
        composeRule.onNodeWithText("${ltrIsolate("-5.00 USD")} (نشطة)").assertExists()
        composeRule.onNodeWithTag("transaction_void_linked_fee_notice").assertIsDisplayed()
        composeRule.onNodeWithText(
            "يتضمن هذا التحويل رسوم تحويل مرتبطة (${ltrIsolate("-5.00 USD")}) سيتم استبعادها أيضًا من أرصدة الحسابات والملخصات."
        ).assertIsDisplayed()
    }
}
