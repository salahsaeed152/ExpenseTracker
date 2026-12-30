package com.ward.expensetracker.feature.transactions.presentation.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveAllAccountsUseCase
import com.ward.expensetracker.feature.categories.domain.repository.CategoryRepository
import com.ward.expensetracker.feature.categories.domain.usecase.ObserveAllCategoriesUseCase
import com.ward.expensetracker.feature.home.presentation.ui.HomeContent
import com.ward.expensetracker.feature.home.presentation.viewmodel.HomeUiState
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import com.ward.expensetracker.feature.transactions.domain.usecase.ObserveAllTransactionsUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.ObserveTransactionsForAccountUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.VoidTransactionUseCase
import com.ward.expensetracker.feature.transactions.presentation.model.LinkedTransferFeeStatus
import com.ward.expensetracker.feature.transactions.presentation.model.LinkedTransferFeeUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.MoneyUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.ReportingRateUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionAccountRef
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionCategoryRef
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryFilter
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryItemUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryTitle
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryTypeFilter
import com.ward.expensetracker.feature.transactions.presentation.model.TransferAccountPerspective
import com.ward.expensetracker.feature.transactions.presentation.ui.components.TransactionDetailSheet
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.TransactionAccountFilterOption
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.TransactionsMutationError
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.TransactionsObservationError
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.TransactionsUiState
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.TransactionsViewModel
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class TransactionsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun loadingAndFullErrorStatesRenderExpectedControls() {
        var state by mutableStateOf(TransactionsUiState(isLoading = true, hasObservedTransactions = false))
        var retryCount = 0

        composeRule.setContent {
            ExpenseTrackerTheme {
                TransactionsContent(
                    uiState = state,
                    onTypeFilterSelected = {},
                    onAccountFilterSelected = {},
                    onShowVoidedChanged = {},
                    onClearFilters = {},
                    onRetry = { retryCount++ },
                    onDismissObservationError = {},
                    onDismissAccountsObservationError = {},
                    onDismissCategoriesObservationError = {},
                    onTransactionClick = {}
                )
            }
        }

        composeRule.onNodeWithTag("transactions_loading_indicator").assertIsDisplayed()

        composeRule.runOnIdle {
            state = state.copy(
                isLoading = false,
                hasObservedTransactions = false,
                observationError = TransactionsObservationError.Unexpected
            )
        }

        composeRule.onNodeWithTag("transactions_full_error_state").assertIsDisplayed()
        composeRule.onNodeWithTag("transactions_full_retry_button").performClick()
        assertEquals(1, retryCount)
    }

    @Test
    fun independentMetadataErrorBannersRenderAndInvokeCallbacks() {
        var state by mutableStateOf(
            TransactionsUiState(
                isLoading = false,
                hasObservedTransactions = true,
                observationError = TransactionsObservationError.Unexpected,
                accountsObservationError = TransactionsObservationError.Unexpected,
                categoriesObservationError = TransactionsObservationError.Unexpected
            )
        )
        var retryCount = 0

        composeRule.setContent {
            ExpenseTrackerTheme {
                TransactionsContent(
                    uiState = state,
                    onTypeFilterSelected = {},
                    onAccountFilterSelected = {},
                    onShowVoidedChanged = {},
                    onClearFilters = {},
                    onRetry = { retryCount++ },
                    onDismissObservationError = { state = state.copy(observationError = null) },
                    onDismissAccountsObservationError = { state = state.copy(accountsObservationError = null) },
                    onDismissCategoriesObservationError = { state = state.copy(categoriesObservationError = null) },
                    onTransactionClick = {}
                )
            }
        }

        composeRule.onNodeWithTag("transactions_observation_error_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("transactions_accounts_error_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("transactions_categories_error_banner").assertIsDisplayed()

        composeRule.onNodeWithTag("transactions_observation_retry_button").performClick()
        composeRule.onNodeWithTag("transactions_accounts_retry_button").performClick()
        composeRule.onNodeWithTag("transactions_categories_retry_button").performClick()
        assertEquals(3, retryCount)
    }

    @Test
    fun emptyAndFilteredEmptyStatesDifferentiateResetAction() {
        var state by mutableStateOf(
            TransactionsUiState(
                transactions = emptyList(),
                isLoading = false,
                hasObservedTransactions = true,
                filter = TransactionHistoryFilter()
            )
        )
        var resetCount = 0

        composeRule.setContent {
            ExpenseTrackerTheme {
                TransactionsContent(
                    uiState = state,
                    onTypeFilterSelected = {},
                    onAccountFilterSelected = {},
                    onShowVoidedChanged = {},
                    onClearFilters = { resetCount++ },
                    onRetry = {},
                    onDismissObservationError = {},
                    onDismissAccountsObservationError = {},
                    onDismissCategoriesObservationError = {},
                    onTransactionClick = {}
                )
            }
        }

        composeRule.onNodeWithTag("transactions_empty_state").assertIsDisplayed()
        composeRule.onNodeWithText("No transactions yet").assertIsDisplayed()
        composeRule.onAllNodesWithTag("transactions_empty_reset_filters_button").assertCountEquals(0)

        composeRule.runOnIdle {
            state = state.copy(filter = TransactionHistoryFilter(type = TransactionHistoryTypeFilter.EXPENSES))
        }

        composeRule.onNodeWithText("No matching transactions").assertIsDisplayed()
        composeRule.onNodeWithTag("transactions_empty_reset_filters_button").performClick()
        assertEquals(1, resetCount)
    }

    @Test
    fun filterChipsAndArchivedAccountMenuForwardSelections() {
        var selectedType = TransactionHistoryTypeFilter.ALL
        var selectedAccountId: String? = null
        var showVoided = true

        val uiState = TransactionsUiState(
            transactions = emptyList(),
            accountFilterOptions = listOf(
                TransactionAccountFilterOption("acc_cash", "Cash", Currency.EGP, isArchived = false),
                TransactionAccountFilterOption("acc_old", "Old Wallet", Currency.USD, isArchived = true)
            ),
            filter = TransactionHistoryFilter(),
            isLoading = false,
            hasObservedTransactions = true
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                TransactionsContent(
                    uiState = uiState,
                    onTypeFilterSelected = { selectedType = it },
                    onAccountFilterSelected = { selectedAccountId = it },
                    onShowVoidedChanged = { showVoided = it },
                    onClearFilters = {},
                    onRetry = {},
                    onDismissObservationError = {},
                    onDismissAccountsObservationError = {},
                    onDismissCategoriesObservationError = {},
                    onTransactionClick = {}
                )
            }
        }

        composeRule.onNodeWithTag("transactions_filter_type_all").assertIsSelected()
        composeRule.onNodeWithTag("transactions_filter_show_voided_chip").assertIsSelected()

        composeRule.onNodeWithTag("transactions_filter_type_transfers").performClick()
        assertEquals(TransactionHistoryTypeFilter.TRANSFERS, selectedType)

        composeRule.onNodeWithTag("transactions_filter_show_voided_chip").performClick()
        assertFalse(showVoided)

        composeRule.onNodeWithTag("transactions_filter_account_chip").performClick()
        composeRule.onNodeWithText("Old Wallet (Archived) · USD").assertIsDisplayed()
        composeRule.onNodeWithTag("transactions_account_option_acc_old").performClick()
        assertEquals("acc_old", selectedAccountId)
    }

    @Test
    fun rowBadgesRenderForVoidedExcludedFeeAndActiveFee() {
        val now = Instant.parse("2026-04-01T10:00:00Z")
        val items = listOf(
            sampleExpense(
                id = "exp_voided",
                occurredAt = now,
                isVoided = true,
                voidedAt = now.plusSeconds(60)
            ),
            sampleExpense(
                id = "fee_excluded",
                occurredAt = now.minusSeconds(30),
                title = TransactionHistoryTitle.TransferFee,
                transferFeeForId = "tr_voided",
                isExcludedByVoidedParent = true
            ),
            sampleExpense(
                id = "fee_active",
                occurredAt = now.minusSeconds(60),
                title = TransactionHistoryTitle.TransferFee,
                transferFeeForId = "tr_active",
                isExcludedByVoidedParent = false
            )
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                TransactionsContent(
                    uiState = TransactionsUiState(
                        transactions = items,
                        isLoading = false,
                        hasObservedTransactions = true
                    ),
                    onTypeFilterSelected = {},
                    onAccountFilterSelected = {},
                    onShowVoidedChanged = {},
                    onClearFilters = {},
                    onRetry = {},
                    onDismissObservationError = {},
                    onDismissAccountsObservationError = {},
                    onDismissCategoriesObservationError = {},
                    onTransactionClick = {}
                )
            }
        }

        composeRule.onNodeWithTag("transaction_badge_voided_exp_voided").assertIsDisplayed()
        composeRule.onNodeWithTag("transaction_badge_excluded_fee_excluded").assertIsDisplayed()
        composeRule.onNodeWithTag("transaction_history_row_fee_active").assertIsDisplayed()
        composeRule.onNodeWithText("Fee").assertIsDisplayed()
    }

    @Test
    fun excludedFeeDetailHidesVoidActionAndShowsExplanation() {
        val item = sampleExpense(
            id = "fee_excluded",
            occurredAt = Instant.parse("2026-04-01T10:00:00Z"),
            title = TransactionHistoryTitle.TransferFee,
            transferFeeForId = "tr_voided",
            isExcludedByVoidedParent = true
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                TransactionDetailSheet(
                    item = item,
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

        composeRule.onNodeWithTag("transaction_detail_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("transaction_detail_excluded_fee_notice")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onAllNodesWithTag("transaction_detail_void_button").assertCountEquals(0)
    }

    @Test
    fun voidConfirmationShowsLinkedFeeNoticeDisabledWhileVoidingAndMutationError() {
        val transfer = TransactionHistoryItemUiModel.Transfer(
            id = "tr_1",
            occurredAt = Instant.parse("2026-04-01T10:00:00Z"),
            createdAt = Instant.parse("2026-04-01T10:00:00Z"),
            note = "USD transfer",
            title = TransactionHistoryTitle.TransferDefault,
            isVoided = false,
            voidedAt = null,
            isExcludedByVoidedParentTransfer = false,
            isExcludedFromCalculations = false,
            primaryAmountDisplay = "100.00 USD",
            secondaryAmountDisplay = "4,950.00 EGP",
            accountImpact = null,
            sourceAccount = TransactionAccountRef("usd", "USD Bank", false),
            destinationAccount = TransactionAccountRef("egp", "EGP Cash", false),
            sentAmount = MoneyUiModel(10_000, Currency.USD),
            receivedAmount = MoneyUiModel(495_000, Currency.EGP),
            sentAmountDisplay = "100.00 USD",
            receivedAmountDisplay = "4,950.00 EGP",
            isCrossCurrency = true,
            appliedRate = null,
            accountPerspective = TransferAccountPerspective.GLOBAL,
            linkedFee = LinkedTransferFeeUiModel(
                id = "fee_1",
                amount = MoneyUiModel(500, Currency.USD),
                formattedAmount = "-5.00 USD",
                status = LinkedTransferFeeStatus.ACTIVE
            )
        )
        var isVoiding by mutableStateOf(false)
        var error by mutableStateOf<TransactionsMutationError?>(null)

        composeRule.setContent {
            ExpenseTrackerTheme {
                TransactionDetailSheet(
                    item = transfer,
                    isConfirmingVoid = true,
                    isVoiding = isVoiding,
                    mutationError = error,
                    onRequestVoidConfirm = {},
                    onConfirmVoid = {},
                    onDismissVoidConfirm = {},
                    onDismissSheet = {}
                )
            }
        }

        composeRule.onNodeWithTag("transaction_void_linked_fee_notice").assertIsDisplayed()
        composeRule.onNodeWithTag("transaction_void_confirm_button").assertIsDisplayed()

        composeRule.runOnIdle {
            isVoiding = true
        }
        composeRule.onNodeWithTag("transaction_void_confirm_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("transaction_void_cancel_button").assertIsNotEnabled()

        composeRule.runOnIdle {
            isVoiding = false
            error = TransactionsMutationError.TransactionAlreadyVoided
        }
        composeRule.onNodeWithTag("transaction_void_error_text").assertIsDisplayed()
        composeRule.onNodeWithText("This transaction has already been voided.").assertIsDisplayed()
    }

    @Test
    fun transactionsScreenDetailSheetUpdatesLiveAfterVoidAndClosesWhenFilteredOut() {
        val now = Instant.parse("2026-04-01T10:00:00Z")
        val cashAccount = Account(
            id = "cash",
            name = "Cash",
            type = AccountType.CASH,
            currency = Currency.EGP,
            createdAt = now,
            updatedAt = now
        )
        val foodCategory = Category(
            id = "food",
            name = "Food",
            type = CategoryType.EXPENSE,
            createdAt = now,
            updatedAt = now
        )
        val expenseTx = ExpenseTransaction(
            id = "tx_1",
            occurredAt = now,
            createdAt = now,
            sourceAccountId = "cash",
            amount = Money(12_500, Currency.EGP),
            categoryId = "food",
            reportingRate = ReportingRateSnapshot(Currency.EGP, BigDecimal.ONE, now)
        )
        val txRepo = FakeTransactionRepository(listOf(expenseTx))
        val viewModel = TransactionsViewModel(
            observeAllTransactionsUseCase = ObserveAllTransactionsUseCase(txRepo),
            observeTransactionsForAccountUseCase = ObserveTransactionsForAccountUseCase(txRepo),
            observeAllAccountsUseCase = ObserveAllAccountsUseCase(FakeAccountRepository(listOf(cashAccount))),
            observeAllCategoriesUseCase = ObserveAllCategoriesUseCase(FakeCategoryRepository(listOf(foodCategory))),
            voidTransactionUseCase = VoidTransactionUseCase(txRepo)
        )

        composeRule.setContent {
            ExpenseTrackerTheme {
                TransactionsScreen(viewModel = viewModel)
            }
        }

        composeRule.onNodeWithTag("transaction_history_row_tx_1").performClick()
        composeRule.onNodeWithTag("transaction_detail_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("transaction_detail_void_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("transaction_void_confirm_button").performClick()
        composeRule.waitForIdle()

        // With showVoided = true by default, sheet stays open and reflects updated voided state.
        composeRule.onNodeWithTag("transaction_detail_sheet").assertIsDisplayed()
        composeRule.onAllNodesWithTag("transaction_detail_void_button").assertCountEquals(0)
        composeRule.onNodeWithTag("transaction_detail_close_button").performClick()

        // Reopen and hide voided -> sheet dismisses cleanly when item disappears.
        composeRule.onNodeWithTag("transaction_history_row_tx_1").performClick()
        composeRule.onNodeWithTag("transaction_detail_sheet").assertIsDisplayed()
        composeRule.runOnIdle {
            viewModel.setShowVoided(false)
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("transaction_detail_sheet").assertCountEquals(0)
    }

    @Test
    fun homeSeeAllButtonIsAlwaysVisibleEvenWhenEmptyAndNavigatesToTransactions() {
        var openTransactionsCount = 0

        composeRule.setContent {
            ExpenseTrackerTheme {
                HomeContent(
                    uiState = HomeUiState(
                        isLoading = false,
                        hasObservedAccounts = true,
                        hasObservedTransactions = true,
                        hasObservedBalances = true
                    ),
                    onAddTransaction = {},
                    onOpenAccounts = {},
                    onOpenTransactions = { openTransactionsCount++ },
                    onRetry = {},
                    onDismissError = {},
                    onDismissCategoryWarning = {},
                    onDismissBalancesWarning = {}
                )
            }
        }

        composeRule.onNodeWithTag("home_transactions_see_all")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        assertEquals(1, openTransactionsCount)
    }

    @Test
    fun darkThemeAndRtlLayoutRenderTransactionsContentSafely() {
        val transfer = TransactionHistoryItemUiModel.Transfer(
            id = "tr_rtl",
            occurredAt = Instant.parse("2026-04-01T10:00:00Z"),
            createdAt = Instant.parse("2026-04-01T10:00:00Z"),
            note = "تحويل",
            title = TransactionHistoryTitle.TransferDefault,
            isVoided = false,
            voidedAt = null,
            isExcludedByVoidedParentTransfer = false,
            isExcludedFromCalculations = false,
            primaryAmountDisplay = "100.00 USD",
            secondaryAmountDisplay = "4,950.00 EGP",
            accountImpact = null,
            sourceAccount = TransactionAccountRef("usd", "محفظة دولار", false),
            destinationAccount = TransactionAccountRef("egp", "كاش", false),
            sentAmount = MoneyUiModel(10_000, Currency.USD),
            receivedAmount = MoneyUiModel(495_000, Currency.EGP),
            sentAmountDisplay = "100.00 USD",
            receivedAmountDisplay = "4,950.00 EGP",
            isCrossCurrency = true,
            appliedRate = null,
            accountPerspective = TransferAccountPerspective.GLOBAL
        )

        composeRule.setContent {
            ExpenseTrackerTheme(darkTheme = true) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    TransactionsContent(
                        uiState = TransactionsUiState(
                            transactions = listOf(transfer),
                            isLoading = false,
                            hasObservedTransactions = true
                        ),
                        onTypeFilterSelected = {},
                        onAccountFilterSelected = {},
                        onShowVoidedChanged = {},
                        onClearFilters = {},
                        onRetry = {},
                        onDismissObservationError = {},
                        onDismissAccountsObservationError = {},
                        onDismissCategoriesObservationError = {},
                        onTransactionClick = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("transaction_history_row_tr_rtl").assertIsDisplayed()
    }

    private fun sampleExpense(
        id: String,
        occurredAt: Instant,
        title: TransactionHistoryTitle = TransactionHistoryTitle.Resolved("Food"),
        isVoided: Boolean = false,
        voidedAt: Instant? = null,
        transferFeeForId: String? = null,
        isExcludedByVoidedParent: Boolean = false
    ): TransactionHistoryItemUiModel.Expense = TransactionHistoryItemUiModel.Expense(
        id = id,
        occurredAt = occurredAt,
        createdAt = occurredAt,
        note = null,
        title = title,
        isVoided = isVoided,
        voidedAt = voidedAt,
        isExcludedByVoidedParentTransfer = isExcludedByVoidedParent,
        isExcludedFromCalculations = isVoided || isExcludedByVoidedParent,
        primaryAmountDisplay = "-50.00 EGP",
        accountImpact = null,
        sourceAccount = TransactionAccountRef("cash", "Cash", false),
        amount = MoneyUiModel(5_000, Currency.EGP),
        category = TransactionCategoryRef("food", "Food", isArchived = false, isMissing = false),
        transferFeeForId = transferFeeForId,
        reportingRate = ReportingRateUiModel(Currency.EGP, BigDecimal.ONE, occurredAt)
    )
}

private class FakeTransactionRepository(
    initial: List<Transaction>
) : TransactionRepository {
    private val flow = MutableStateFlow(initial)

    override fun observeAll(): Flow<List<Transaction>> = flow

    override fun observeForAccount(accountId: String): Flow<List<Transaction>> = flow.map { list ->
        list.filter { tx ->
            when (tx) {
                is IncomeTransaction -> tx.destinationAccountId == accountId
                is ExpenseTransaction -> tx.sourceAccountId == accountId
                is TransferTransaction -> tx.sourceAccountId == accountId || tx.destinationAccountId == accountId
            }
        }
    }

    override suspend fun getById(id: String): Transaction? = flow.value.firstOrNull { it.id == id }

    override suspend fun create(transaction: Transaction) {
        flow.value = flow.value + transaction
    }

    override suspend fun createTransferWithFee(transfer: TransferTransaction, fee: ExpenseTransaction?) {
        flow.value = if (fee != null) flow.value + transfer + fee else flow.value + transfer
    }

    override suspend fun void(id: String, voidedAt: Instant) {
        flow.value = flow.value.map { tx ->
            if (tx.id != id) {
                tx
            } else {
                when (tx) {
                    is IncomeTransaction -> tx.copy(voidedAt = voidedAt)
                    is ExpenseTransaction -> tx.copy(voidedAt = voidedAt)
                    is TransferTransaction -> tx.copy(voidedAt = voidedAt)
                }
            }
        }
    }
}

private class FakeAccountRepository(
    initial: List<Account>
) : AccountRepository {
    private val flow = MutableStateFlow(initial)
    override fun observeAll(): Flow<List<Account>> = flow
    override fun observeActive(): Flow<List<Account>> = flow.map { it.filter { a -> a.archivedAt == null } }
    override suspend fun getById(id: String): Account? = flow.value.firstOrNull { it.id == id }
    override suspend fun create(account: Account) = Unit
    override suspend fun updateName(id: String, name: String, updatedAt: Instant) = Unit
    override suspend fun archive(id: String, archivedAt: Instant) = Unit
    override suspend fun unarchive(id: String, unarchivedAt: Instant) = Unit
}

private class FakeCategoryRepository(
    initial: List<Category>
) : CategoryRepository {
    private val flow = MutableStateFlow(initial)
    override fun observeAll(): Flow<List<Category>> = flow
    override fun observeActive(): Flow<List<Category>> = flow.map { it.filter { c -> c.archivedAt == null } }
    override suspend fun create(category: Category) = Unit
    override suspend fun updateName(id: String, name: String, updatedAt: Instant) = Unit
    override suspend fun archive(id: String, archivedAt: Instant) = Unit
    override suspend fun unarchive(id: String, unarchivedAt: Instant) = Unit
}
