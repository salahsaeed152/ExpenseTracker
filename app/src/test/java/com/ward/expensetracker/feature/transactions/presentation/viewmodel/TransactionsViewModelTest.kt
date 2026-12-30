package com.ward.expensetracker.feature.transactions.presentation.viewmodel

import androidx.lifecycle.ViewModelStore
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
import com.ward.expensetracker.domain.model.TransferRateSnapshot
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveAllAccountsUseCase
import com.ward.expensetracker.feature.categories.domain.repository.CategoryRepository
import com.ward.expensetracker.feature.categories.domain.usecase.ObserveAllCategoriesUseCase
import com.ward.expensetracker.feature.transactions.domain.repository.InvalidVoidTimestampException
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionAlreadyVoidedException
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionNotFoundException
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import com.ward.expensetracker.feature.transactions.domain.usecase.ObserveAllTransactionsUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.ObserveTransactionsForAccountUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.VoidTransactionUseCase
import com.ward.expensetracker.feature.transactions.presentation.model.LinkedTransferFeeStatus
import com.ward.expensetracker.feature.transactions.presentation.model.LinkedTransferFeeUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.MoneyUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionAccountRef
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionCategoryRef
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryFilter
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryItemUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryTitle
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryTypeFilter
import com.ward.expensetracker.feature.transactions.presentation.model.TransferAccountPerspective
import java.math.BigDecimal
import java.time.Instant
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TransactionsViewModelTest {
    private lateinit var dispatcher: TestDispatcher
    private lateinit var transactionRepository: FakeTransactionRepository
    private lateinit var accountRepository: FakeAccountRepository
    private lateinit var categoryRepository: FakeCategoryRepository
    private lateinit var viewModelStore: ViewModelStore

    @Before
    fun setUp() {
        dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        transactionRepository = FakeTransactionRepository()
        accountRepository = FakeAccountRepository()
        categoryRepository = FakeCategoryRepository()
        viewModelStore = ViewModelStore()
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun startsLoadingAndCompletesWhenTransactionsEmitEvenBeforeMetadata() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertTrue(viewModel.uiState.value.isLoading)
        assertFalse(viewModel.uiState.value.hasObservedTransactions)
        assertFalse(viewModel.uiState.value.hasObservedAccounts)
        assertFalse(viewModel.uiState.value.hasObservedCategories)
        assertEquals(TransactionHistoryFilter(), viewModel.uiState.value.filter)
        assertTrue(viewModel.uiState.value.filter.showVoided)
        runCurrent()

        val first = income(id = "tx-1", categoryId = "salary")
        transactionRepository.allTransactions.emit(listOf(first))
        runCurrent()

        assertFalse(viewModel.uiState.value.isLoading)
        assertTrue(viewModel.uiState.value.hasObservedTransactions)
        assertFalse(viewModel.uiState.value.hasObservedAccounts)
        assertFalse(viewModel.uiState.value.hasObservedCategories)
        val preMetadata = viewModel.uiState.value.transactions.single() as TransactionHistoryItemUiModel.Income
        assertEquals(first.id, preMetadata.id)
        assertEquals(MoneyUiModel(125, Currency.EGP), preMetadata.amount)
        assertEquals("+1.25 EGP", preMetadata.primaryAmountDisplay)
        assertEquals(TransactionHistoryTitle.IncomeDefault, preMetadata.title)
        assertTrue(preMetadata.destinationAccount.isMissing)

        accountRepository.allAccounts.emit(listOf(account(id = "cash", name = "Cash Wallet")))
        categoryRepository.allCategories.emit(
            listOf(category(id = "salary", name = "Salary", type = CategoryType.INCOME))
        )
        runCurrent()

        assertTrue(viewModel.uiState.value.hasObservedAccounts)
        assertTrue(viewModel.uiState.value.hasObservedCategories)
        val resolved = viewModel.uiState.value.transactions.single() as TransactionHistoryItemUiModel.Income
        assertEquals(TransactionHistoryTitle.Resolved("Salary"), resolved.title)
        assertEquals(TransactionAccountRef("cash", "Cash Wallet", isArchived = false), resolved.destinationAccount)
        assertEquals(
            TransactionCategoryRef("salary", "Salary", isArchived = false, isMissing = false),
            resolved.category
        )
        assertEquals(
            listOf(TransactionAccountFilterOption("cash", "Cash Wallet", Currency.EGP, isArchived = false)),
            viewModel.uiState.value.accountFilterOptions
        )
    }

    @Test
    fun resolvesArchivedAccountsCategoriesAndMissingCategoryFallback() = runTest(dispatcher) {
        val archivedAt = timestamp.plusSeconds(60)
        val archivedAcc = account(
            id = "old-acc",
            name = "Legacy Bank",
            currency = Currency.USD,
            updatedAt = archivedAt,
            archivedAt = archivedAt
        )
        val activeAcc = account(id = "cash", name = "Cash", currency = Currency.EGP)
        val archivedCat = category(
            id = "old-cat",
            name = "Legacy Travel",
            updatedAt = archivedAt,
            archivedAt = archivedAt
        )
        val txArchived = expense(
            id = "exp-archived",
            accountId = archivedAcc.id,
            amount = Money(5_000L, Currency.USD),
            categoryId = archivedCat.id
        )
        val txMissingCat = expense(
            id = "exp-missing-cat",
            accountId = activeAcc.id,
            amount = Money(1_000L, Currency.EGP),
            categoryId = "deleted-cat"
        )

        val viewModel = viewModel()
        runCurrent()
        accountRepository.allAccounts.emit(listOf(activeAcc, archivedAcc))
        categoryRepository.allCategories.emit(listOf(archivedCat))
        transactionRepository.allTransactions.emit(listOf(txArchived, txMissingCat))
        runCurrent()

        val items = viewModel.uiState.value.transactions
            .associateBy(TransactionHistoryItemUiModel::id)

        val archivedItem = items.getValue("exp-archived") as TransactionHistoryItemUiModel.Expense
        assertEquals(TransactionHistoryTitle.Resolved("Legacy Travel"), archivedItem.title)
        assertTrue(archivedItem.sourceAccount.isArchived)
        assertEquals("Legacy Bank", archivedItem.sourceAccount.name)
        assertEquals(true, archivedItem.category?.isArchived)

        val missingCatItem = items.getValue("exp-missing-cat") as TransactionHistoryItemUiModel.Expense
        assertEquals(TransactionHistoryTitle.UnavailableCategory, missingCatItem.title)
        assertEquals(true, missingCatItem.category?.isMissing)
        assertEquals("Unavailable category", missingCatItem.category?.name)

        assertEquals(
            listOf(
                TransactionAccountFilterOption("cash", "Cash", Currency.EGP, isArchived = false),
                TransactionAccountFilterOption("old-acc", "Legacy Bank", Currency.USD, isArchived = true)
            ),
            viewModel.uiState.value.accountFilterOptions
        )
    }

    @Test
    fun metadataErrorsAreIndependentFromLoadingAndPreserveCachedMetadata() = runTest(dispatcher) {
        accountRepository.allFlowFactory = { attempt ->
            if (attempt == 1) {
                flow {
                    emit(listOf(account("cash", "Cash")))
                    throw IllegalStateException("accounts failed")
                }
            } else {
                accountRepository.allAccounts
            }
        }
        categoryRepository.allFlowFactory = { attempt ->
            if (attempt == 1) {
                flow {
                    emit(listOf(category("food", "Food")))
                    throw IllegalStateException("categories failed")
                }
            } else {
                categoryRepository.allCategories
            }
        }

        val viewModel = viewModel()
        runCurrent()
        transactionRepository.allTransactions.emit(listOf(expense(id = "e1", accountId = "cash", categoryId = "food")))
        runCurrent()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.observationError)
        assertEquals(TransactionsObservationError.Unexpected, state.accountsObservationError)
        assertEquals(TransactionsObservationError.Unexpected, state.categoriesObservationError)
        // Cached metadata remains resolved even after metadata streams error.
        val item = state.transactions.single() as TransactionHistoryItemUiModel.Expense
        assertEquals("Cash", item.sourceAccount.name)
        assertEquals(TransactionHistoryTitle.Resolved("Food"), item.title)

        viewModel.clearAccountsObservationError()
        assertNull(viewModel.uiState.value.accountsObservationError)
        assertEquals(TransactionsObservationError.Unexpected, viewModel.uiState.value.categoriesObservationError)

        viewModel.clearCategoriesObservationError()
        assertNull(viewModel.uiState.value.categoriesObservationError)
    }

    @Test
    fun typeAndShowVoidedFiltersRunInMemoryWithoutRestartingObservation() = runTest(dispatcher) {
        val inc = income(id = "inc-1")
        val exp = expense(id = "exp-1", accountId = "cash", categoryId = "food")
        val voidExp = expense(
            id = "exp-void",
            accountId = "cash",
            categoryId = "food",
            voidedAt = timestamp.plusSeconds(10)
        )
        val tr = sameCurrencyTransfer(id = "tr-1", sourceId = "cash", destinationId = "bank")

        val viewModel = viewModel()
        runCurrent()
        assertEquals(1, transactionRepository.observeAllCalls)
        transactionRepository.allTransactions.emit(listOf(inc, exp, voidExp, tr))
        runCurrent()

        assertEquals(listOf("inc-1", "exp-1", "exp-void", "tr-1"), viewModel.uiState.value.transactions.map { it.id })

        viewModel.setTypeFilter(TransactionHistoryTypeFilter.EXPENSES)
        assertEquals(listOf("exp-1", "exp-void"), viewModel.uiState.value.transactions.map { it.id })

        viewModel.setShowVoided(false)
        assertEquals(listOf("exp-1"), viewModel.uiState.value.transactions.map { it.id })

        viewModel.setTypeFilter(TransactionHistoryTypeFilter.INCOME)
        assertEquals(listOf("inc-1"), viewModel.uiState.value.transactions.map { it.id })

        viewModel.setTypeFilter(TransactionHistoryTypeFilter.TRANSFERS)
        assertEquals(listOf("tr-1"), viewModel.uiState.value.transactions.map { it.id })

        viewModel.clearFilters()
        assertEquals(TransactionHistoryFilter(), viewModel.uiState.value.filter)
        assertEquals(listOf("inc-1", "exp-1", "exp-void", "tr-1"), viewModel.uiState.value.transactions.map { it.id })
        assertEquals(1, transactionRepository.observeAllCalls)
        assertEquals(0, transactionRepository.observeForAccountCalls)
    }

    @Test
    fun accountFilterRunsInMemoryKeepsGlobalTransferPerspectiveWithoutDuplicateCollectors() =
        runTest(dispatcher) {
            val crossCurrencyTransfer = TransferTransaction(
                id = "tr-fx",
                occurredAt = timestamp,
                createdAt = timestamp,
                sourceAccountId = "cash",
                destinationAccountId = "bank",
                sentAmount = Money(10_000L, Currency.USD),
                receivedAmount = Money(500_000L, Currency.EGP),
                appliedRate = TransferRateSnapshot(Currency.USD, Currency.EGP, BigDecimal("50.00"), timestamp)
            )
            val otherIncome = income(id = "inc-other", destinationAccountId = "savings")

            val viewModel = viewModel()
            runCurrent()
            accountRepository.allAccounts.emit(
                listOf(
                    account("cash", "Cash", Currency.USD),
                    account("bank", "Bank", Currency.EGP),
                    account("savings", "Savings", Currency.EGP)
                )
            )
            transactionRepository.allTransactions.emit(listOf(crossCurrencyTransfer, otherIncome))
            runCurrent()

            viewModel.setAccountFilter("cash")
            runCurrent()

            assertEquals(1, transactionRepository.observeAllCalls)
            assertEquals(0, transactionRepository.observeForAccountCalls)
            assertEquals(0, transactionRepository.allCancellationCount)
            assertEquals("cash", viewModel.uiState.value.selectedAccountId)
            assertFalse(viewModel.uiState.value.isLoading)
            // Healthy metadata streams must not restart on account filter change.
            assertEquals(1, accountRepository.observeAllCalls)
            assertEquals(1, categoryRepository.observeAllCalls)

            val transferItem = viewModel.uiState.value.transactions.single() as TransactionHistoryItemUiModel.Transfer
            assertEquals(TransferAccountPerspective.GLOBAL, transferItem.accountPerspective)
            assertEquals("100.00 USD", transferItem.primaryAmountDisplay)
            assertEquals("5,000.00 EGP", transferItem.secondaryAmountDisplay)
            assertNull(transferItem.accountImpact)

            // Switching to destination account updates results in memory without restarting stream.
            viewModel.setAccountFilter("bank")
            assertEquals(listOf("tr-fx"), viewModel.uiState.value.transactions.map { it.id })
            assertEquals(1, transactionRepository.observeAllCalls)

            // Subsequent upstream emissions update filtered view cleanly via the single collector.
            transactionRepository.allTransactions.emit(
                listOf(
                    crossCurrencyTransfer,
                    otherIncome,
                    income(id = "inc-bank", destinationAccountId = "bank")
                )
            )
            runCurrent()
            assertEquals(listOf("tr-fx", "inc-bank"), viewModel.uiState.value.transactions.map { it.id })

            viewModel.clearFilters()
            runCurrent()
            assertNull(viewModel.uiState.value.selectedAccountId)
            assertEquals(listOf("tr-fx", "inc-other", "inc-bank"), viewModel.uiState.value.transactions.map { it.id })
            assertEquals(1, transactionRepository.observeAllCalls)
            assertEquals(0, transactionRepository.observeForAccountCalls)
        }

    @Test
    fun emptyAccountFilterResultRemainsLoadedAndCanSwitchBackToAll() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        transactionRepository.allTransactions.emit(listOf(income(id = "inc-bank", destinationAccountId = "bank")))
        runCurrent()

        viewModel.setAccountFilter("cash")
        assertEquals(emptyList<TransactionHistoryItemUiModel>(), viewModel.uiState.value.transactions)
        assertFalse(viewModel.uiState.value.isLoading)
        assertTrue(viewModel.uiState.value.hasObservedTransactions)

        viewModel.setAccountFilter(null)
        assertEquals(listOf("inc-bank"), viewModel.uiState.value.transactions.map { it.id })
        assertEquals(1, transactionRepository.observeAllCalls)
    }

    @Test
    fun regression_expensesFilterStillFlagsFeeOfVoidedTransferAsExcludedNotVoided() = runTest(dispatcher) {
        val voidedTransfer = sameCurrencyTransfer(
            id = "tr-void",
            sourceId = "cash",
            destinationId = "bank",
            voidedAt = timestamp.plusSeconds(30)
        )
        val linkedFee = expense(
            id = "fee-1",
            accountId = "cash",
            amount = Money(500L, Currency.EGP),
            categoryId = "fees",
            transferFeeForId = voidedTransfer.id,
            voidedAt = null
        )
        val activeExpense = expense(
            id = "exp-active",
            accountId = "cash",
            amount = Money(2_000L, Currency.EGP),
            categoryId = "food"
        )

        val viewModel = viewModel()
        runCurrent()
        transactionRepository.allTransactions.emit(listOf(voidedTransfer, linkedFee, activeExpense))
        runCurrent()

        // Parent transfer is hidden by EXPENSES type filter, yet fee remains flagged as excluded.
        viewModel.setTypeFilter(TransactionHistoryTypeFilter.EXPENSES)
        val globalFiltered = viewModel.uiState.value.transactions
        assertEquals(listOf("fee-1", "exp-active"), globalFiltered.map { it.id })
        val globalFee = globalFiltered.first() as TransactionHistoryItemUiModel.Expense
        assertFalse(globalFee.isVoided)
        assertTrue(globalFee.isExcludedByVoidedParentTransfer)
        assertTrue(globalFee.isExcludedFromCalculations)

        // Same invariant holds when scoped to the source account and toggled with showVoided.
        viewModel.setAccountFilter("cash")
        val accountFilteredFee = viewModel.uiState.value.transactions.first() as TransactionHistoryItemUiModel.Expense
        assertFalse(accountFilteredFee.isVoided)
        assertTrue(accountFilteredFee.isExcludedByVoidedParentTransfer)

        viewModel.setShowVoided(false)
        assertEquals(listOf("exp-active"), viewModel.uiState.value.transactions.map { it.id })
    }

    @Test
    fun sourceAndDestinationAccountFiltersPreserveTransferLinkedFeeAndExcludeUnrelatedFeeRow() =
        runTest(dispatcher) {
            val sourceAccount = account("source-usd", "USD Wallet", Currency.USD)
            val destinationAccount = account("dest-egp", "EGP Bank", Currency.EGP)
            val transfer = TransferTransaction(
                id = "tr-1",
                occurredAt = timestamp,
                createdAt = timestamp,
                sourceAccountId = sourceAccount.id,
                destinationAccountId = destinationAccount.id,
                sentAmount = Money(10_000L, Currency.USD),
                receivedAmount = Money(500_000L, Currency.EGP),
                appliedRate = TransferRateSnapshot(Currency.USD, Currency.EGP, BigDecimal("50.00"), timestamp)
            )
            val fee = expense(
                id = "fee-1",
                accountId = sourceAccount.id,
                amount = Money(500L, Currency.USD),
                categoryId = "fees",
                transferFeeForId = transfer.id
            )
            val destIncome = income(
                id = "inc-dest",
                destinationAccountId = destinationAccount.id,
                amount = Money(25_000L, Currency.EGP),
                categoryId = "salary"
            )
            val destExpense = expense(
                id = "exp-dest",
                accountId = destinationAccount.id,
                amount = Money(3_000L, Currency.EGP),
                categoryId = "food"
            )
            val voidedDestExpense = expense(
                id = "exp-dest-void",
                accountId = destinationAccount.id,
                amount = Money(1_000L, Currency.EGP),
                categoryId = "food",
                voidedAt = timestamp.plusSeconds(20)
            )

            val viewModel = viewModel()
            runCurrent()
            accountRepository.allAccounts.emit(listOf(sourceAccount, destinationAccount))
            categoryRepository.allCategories.emit(
                listOf(
                    category("fees", "Transfer Fees", CategoryType.EXPENSE),
                    category("salary", "Salary", CategoryType.INCOME),
                    category("food", "Food", CategoryType.EXPENSE)
                )
            )
            transactionRepository.allTransactions.emit(
                listOf(transfer, fee, destIncome, destExpense, voidedDestExpense)
            )
            runCurrent()

            val expectedFeeModel = LinkedTransferFeeUiModel(
                id = "fee-1",
                amount = MoneyUiModel(500L, Currency.USD),
                formattedAmount = "-5.00 USD",
                status = LinkedTransferFeeStatus.ACTIVE
            )

            // Source account includes both transfer (with linkedFee) and the source-account fee row.
            viewModel.setAccountFilter(sourceAccount.id)
            assertEquals(listOf("tr-1", "fee-1"), viewModel.uiState.value.transactions.map { it.id })
            val sourceTransfer = viewModel.uiState.value.transactions.first() as TransactionHistoryItemUiModel.Transfer
            assertEquals(expectedFeeModel, sourceTransfer.linkedFee)

            // Destination account shows transfer with linkedFee, but does NOT include fee-1 as its own row.
            viewModel.setAccountFilter(destinationAccount.id)
            assertEquals(
                listOf("tr-1", "inc-dest", "exp-dest", "exp-dest-void"),
                viewModel.uiState.value.transactions.map { it.id }
            )
            val destTransfer = viewModel.uiState.value.transactions.first() as TransactionHistoryItemUiModel.Transfer
            assertEquals(expectedFeeModel, destTransfer.linkedFee)
            assertFalse(viewModel.uiState.value.transactions.any { it.id == "fee-1" })

            // Type filters continue to combine cleanly with account filtering.
            viewModel.setTypeFilter(TransactionHistoryTypeFilter.TRANSFERS)
            assertEquals(listOf("tr-1"), viewModel.uiState.value.transactions.map { it.id })
            assertEquals(expectedFeeModel, (viewModel.uiState.value.transactions.single() as TransactionHistoryItemUiModel.Transfer).linkedFee)

            viewModel.setTypeFilter(TransactionHistoryTypeFilter.EXPENSES)
            assertEquals(listOf("exp-dest", "exp-dest-void"), viewModel.uiState.value.transactions.map { it.id })

            // showVoided continues to combine cleanly with account + type filters.
            viewModel.setShowVoided(false)
            assertEquals(listOf("exp-dest"), viewModel.uiState.value.transactions.map { it.id })
            assertEquals(1, transactionRepository.observeAllCalls)
            assertEquals(0, transactionRepository.observeForAccountCalls)
        }

    @Test
    fun destinationAccountFilterShowsExcludedLinkedFeeStatusForVoidedTransferAndRespectsShowVoided() =
        runTest(dispatcher) {
            val voidedTransfer = sameCurrencyTransfer(
                id = "tr-voided",
                sourceId = "src",
                destinationId = "dst",
                voidedAt = timestamp.plusSeconds(30)
            )
            val excludedFee = expense(
                id = "fee-excluded",
                accountId = "src",
                amount = Money(400L, Currency.EGP),
                transferFeeForId = voidedTransfer.id,
                voidedAt = null
            )

            val viewModel = viewModel()
            runCurrent()
            transactionRepository.allTransactions.emit(listOf(voidedTransfer, excludedFee))
            runCurrent()

            viewModel.setAccountFilter("dst")
            val mappedTransfer = viewModel.uiState.value.transactions.single() as TransactionHistoryItemUiModel.Transfer
            assertTrue(mappedTransfer.isVoided)
            assertEquals(
                LinkedTransferFeeUiModel(
                    id = "fee-excluded",
                    amount = MoneyUiModel(400L, Currency.EGP),
                    formattedAmount = "-4.00 EGP",
                    status = LinkedTransferFeeStatus.EXCLUDED_BY_VOIDED_PARENT
                ),
                mappedTransfer.linkedFee
            )
            assertFalse(viewModel.uiState.value.transactions.any { it.id == "fee-excluded" })

            viewModel.setShowVoided(false)
            assertTrue(viewModel.uiState.value.transactions.isEmpty())
            assertEquals(1, transactionRepository.observeAllCalls)
            assertEquals(0, transactionRepository.observeForAccountCalls)
        }

    @Test
    fun retryRestartsFailedTransactionsStreamWhilePreservingSelectedAccountFilter() = runTest(dispatcher) {
        transactionRepository.allFlowFactory = { attempt ->
            if (attempt == 1) {
                flow { throw IllegalStateException("initial load failed") }
            } else {
                transactionRepository.allTransactions
            }
        }

        val viewModel = viewModel()
        runCurrent()
        assertEquals(TransactionsObservationError.Unexpected, viewModel.uiState.value.observationError)

        viewModel.setAccountFilter("dst")
        viewModel.retry()
        runCurrent()

        assertEquals(2, transactionRepository.observeAllCalls)
        assertEquals(0, transactionRepository.observeForAccountCalls)
        assertEquals("dst", viewModel.uiState.value.selectedAccountId)

        val tr = sameCurrencyTransfer(id = "tr-recovered", sourceId = "src", destinationId = "dst")
        val fee = expense(id = "fee-recovered", accountId = "src", transferFeeForId = tr.id)
        transactionRepository.allTransactions.emit(listOf(tr, fee))
        runCurrent()

        val recovered = viewModel.uiState.value.transactions.single() as TransactionHistoryItemUiModel.Transfer
        assertEquals("fee-recovered", recovered.linkedFee?.id)
    }

    @Test
    fun retryRestartsOnlyFailedOrInactiveStreamsWithoutRestartingHealthyStreams() = runTest(dispatcher) {
        transactionRepository.allFlowFactory = { attempt ->
            if (attempt == 1) {
                flow {
                    emit(listOf(income(id = "tx-cached")))
                    throw IllegalStateException("transactions failed")
                }
            } else {
                transactionRepository.allTransactions
            }
        }
        categoryRepository.allFlowFactory = { attempt ->
            if (attempt == 1) {
                flow { throw IllegalStateException("categories failed") }
            } else {
                categoryRepository.allCategories
            }
        }

        val viewModel = viewModel()
        runCurrent()
        accountRepository.allAccounts.emit(listOf(account("cash", "Cash")))
        runCurrent()

        assertEquals(TransactionsObservationError.Unexpected, viewModel.uiState.value.observationError)
        assertNull(viewModel.uiState.value.accountsObservationError)
        assertEquals(TransactionsObservationError.Unexpected, viewModel.uiState.value.categoriesObservationError)
        assertEquals(listOf("tx-cached"), viewModel.uiState.value.transactions.map { it.id })
        assertEquals(1, transactionRepository.observeAllCalls)
        assertEquals(1, accountRepository.observeAllCalls)
        assertEquals(1, categoryRepository.observeAllCalls)

        viewModel.retry()
        runCurrent()

        // Failed transactions & categories streams restarted; healthy accounts stream stayed untouched.
        assertEquals(2, transactionRepository.observeAllCalls)
        assertEquals(1, accountRepository.observeAllCalls)
        assertEquals(2, categoryRepository.observeAllCalls)
        assertTrue(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.observationError)
        assertNull(viewModel.uiState.value.categoriesObservationError)

        transactionRepository.allTransactions.emit(listOf(expense(id = "tx-recovered", categoryId = "food")))
        categoryRepository.allCategories.emit(listOf(category("food", "Food")))
        runCurrent()

        assertFalse(viewModel.uiState.value.isLoading)
        val recovered = viewModel.uiState.value.transactions.single() as TransactionHistoryItemUiModel.Expense
        assertEquals(TransactionHistoryTitle.Resolved("Food"), recovered.title)

        // Calling retry when all streams are active and healthy is a no-op.
        viewModel.retry()
        runCurrent()
        assertEquals(2, transactionRepository.observeAllCalls)
        assertEquals(1, accountRepository.observeAllCalls)
        assertEquals(2, categoryRepository.observeAllCalls)
    }

    @Test
    fun cancellationExceptionsAreNotConvertedIntoObservationOrMutationErrors() = runTest(dispatcher) {
        transactionRepository.allFlow = flow { throw CancellationException("transactions cancelled") }
        accountRepository.allFlow = flow { throw CancellationException("accounts cancelled") }
        categoryRepository.allFlow = flow { throw CancellationException("categories cancelled") }

        val viewModel = viewModel()
        runCurrent()

        assertNull(viewModel.uiState.value.observationError)
        assertNull(viewModel.uiState.value.accountsObservationError)
        assertNull(viewModel.uiState.value.categoriesObservationError)

        transactionRepository.voidFailure = CancellationException("void cancelled")
        var succeeded = false
        viewModel.voidTransaction("tx-1") { succeeded = true }
        advanceUntilIdle()

        assertFalse(succeeded)
        assertNull(viewModel.uiState.value.mutationError)
        assertNull(viewModel.uiState.value.activeOperation)
    }

    @Test
    fun clearsVoidLockWhenViewModelStoreClearsBeforeExecution() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.voidTransaction("tx-1")
        assertEquals(TransactionOperation.VOID, viewModel.uiState.value.activeOperation)

        viewModelStore.clear()
        runCurrent()

        assertNull(viewModel.uiState.value.activeOperation)
        assertNull(transactionRepository.voidedId)
    }

    @Test
    fun releasesVoidLockIfLaunchFailsSynchronously() {
        val viewModel = viewModel()
        val failingDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                throw IllegalStateException("launch failed")
            }
        }
        var synchronousThrow: Throwable? = null
        val scopeThrow = runCatching {
            runTest(dispatcher) {
                runCurrent()
                Dispatchers.setMain(failingDispatcher)
                try {
                    synchronousThrow = runCatching { viewModel.voidTransaction("tx-1") }.exceptionOrNull()
                } finally {
                    Dispatchers.setMain(dispatcher)
                }
            }
        }.exceptionOrNull()

        assertNotNull(synchronousThrow)
        assertTrue(scopeThrow is IllegalStateException)
        assertNull(viewModel.uiState.value.activeOperation)
        assertNull(viewModel.uiState.value.mutationError)
    }

    @Test
    fun voidGuardsConcurrencyAndMapsFailures() = runTest(dispatcher) {
        val completion = CompletableDeferred<Unit>()
        transactionRepository.voidGate = completion
        val viewModel = viewModel()
        var firstSucceeded = false
        var concurrentSucceeded = false

        viewModel.voidTransaction("tx-1") { firstSucceeded = true }
        viewModel.voidTransaction("tx-2") { concurrentSucceeded = true }
        assertEquals(TransactionOperation.VOID, viewModel.uiState.value.activeOperation)
        runCurrent()

        assertEquals("tx-1", transactionRepository.voidedId)
        assertEquals(1, transactionRepository.voidCalls)
        assertFalse(firstSucceeded)
        assertFalse(concurrentSucceeded)

        completion.complete(Unit)
        advanceUntilIdle()
        assertTrue(firstSucceeded)
        assertFalse(concurrentSucceeded)
        assertNull(viewModel.uiState.value.activeOperation)

        // Known repository failures map to typed errors and release lock.
        val failures = listOf(
            TransactionNotFoundException("missing") to TransactionsMutationError.TransactionNotFound,
            TransactionAlreadyVoidedException("voided") to TransactionsMutationError.TransactionAlreadyVoided,
            InvalidVoidTimestampException("bad-time", timestamp) to TransactionsMutationError.InvalidVoidTimestamp,
            IllegalStateException("unexpected") to TransactionsMutationError.Unexpected
        )
        for ((exception, expectedError) in failures) {
            transactionRepository.voidFailure = exception
            var failedCallback = false
            viewModel.voidTransaction("tx-err") { failedCallback = true }
            advanceUntilIdle()
            assertFalse(failedCallback)
            assertEquals(expectedError, viewModel.uiState.value.mutationError)
            assertNull(viewModel.uiState.value.activeOperation)
        }

        viewModel.clearMutationError()
        assertNull(viewModel.uiState.value.mutationError)
    }

    @Test
    fun callbackExceptionIsNotSwallowedOrClassifiedAsMutationErrorAndReleasesLock() {
        val viewModel = viewModel()
        var callbackInvoked = false
        val thrown = runCatching {
            runTest(dispatcher) {
                viewModel.voidTransaction("tx-callback-fail") {
                    callbackInvoked = true
                    throw IllegalStateException("callback failure")
                }
                advanceUntilIdle()
            }
        }.exceptionOrNull()

        assertTrue(callbackInvoked)
        assertTrue(thrown is IllegalStateException)
        assertEquals("callback failure", thrown?.message)
        assertNull(viewModel.uiState.value.mutationError)
        assertNull(viewModel.uiState.value.activeOperation)
    }

    @Test
    fun initialEmissionWithDuplicateTransferFeesSurfacesMapperErrorWithoutCrashing() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            runCurrent()

            val transfer = sameCurrencyTransfer("tr-1", sourceId = "cash", destinationId = "bank")
            val fee1 = expense("fee-1", accountId = "cash", transferFeeForId = transfer.id)
            val fee2 = expense("fee-2", accountId = "cash", transferFeeForId = transfer.id)
            transactionRepository.allTransactions.emit(listOf(transfer, fee1, fee2))
            runCurrent()

            val state = viewModel.uiState.value
            assertFalse(state.isLoading)
            assertFalse(state.hasObservedTransactions)
            assertTrue(state.transactions.isEmpty())
            assertEquals(TransactionsObservationError.InconsistentTransferFee, state.observationError)
            assertNull(state.accountsObservationError)
            assertNull(state.categoriesObservationError)
        }

    @Test
    fun subsequentInvalidEmissionPreservesLastMappedListAndRecoversOnValidEmission() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            runCurrent()

            val validIncome = income(id = "inc-1", destinationAccountId = "cash")
            transactionRepository.allTransactions.emit(listOf(validIncome))
            runCurrent()

            val initialMapped = viewModel.uiState.value.transactions
            assertEquals(1, initialMapped.size)
            assertTrue(viewModel.uiState.value.hasObservedTransactions)
            assertNull(viewModel.uiState.value.observationError)

            val transfer = sameCurrencyTransfer("tr-1", sourceId = "cash", destinationId = "bank")
            val fee1 = expense("fee-1", accountId = "cash", transferFeeForId = transfer.id)
            val fee2 = expense("fee-2", accountId = "cash", transferFeeForId = transfer.id)
            transactionRepository.allTransactions.emit(listOf(validIncome, transfer, fee1, fee2))
            runCurrent()

            val erroredState = viewModel.uiState.value
            assertFalse(erroredState.isLoading)
            assertTrue(erroredState.hasObservedTransactions)
            assertEquals(initialMapped, erroredState.transactions)
            assertEquals(
                TransactionsObservationError.InconsistentTransferFee,
                erroredState.observationError
            )

            val validTransfer = sameCurrencyTransfer("tr-2", sourceId = "cash", destinationId = "bank")
            val validFee = expense("fee-valid", accountId = "cash", transferFeeForId = validTransfer.id)
            transactionRepository.allTransactions.emit(listOf(validIncome, validTransfer, validFee))
            runCurrent()

            val recoveredState = viewModel.uiState.value
            assertTrue(recoveredState.hasObservedTransactions)
            assertNull(recoveredState.observationError)
            assertEquals(listOf("inc-1", "tr-2", "fee-valid"), recoveredState.transactions.map { it.id })
        }

    @Test
    fun filterChangesWithInvalidCachedTransactionsDoNotThrowAndRecoverWithActiveFilter() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            runCurrent()

            val validIncome = income(id = "inc-1", destinationAccountId = "cash")
            val validExpense = expense(id = "exp-1", accountId = "bank")
            transactionRepository.allTransactions.emit(listOf(validIncome, validExpense))
            runCurrent()
            val lastValidList = viewModel.uiState.value.transactions
            assertEquals(2, lastValidList.size)

            val transfer = sameCurrencyTransfer("tr-1", sourceId = "cash", destinationId = "bank")
            val fee1 = expense("fee-1", accountId = "cash", transferFeeForId = transfer.id)
            val fee2 = expense("fee-2", accountId = "cash", transferFeeForId = transfer.id)
            transactionRepository.allTransactions.emit(listOf(transfer, fee1, fee2))
            runCurrent()
            assertEquals(
                TransactionsObservationError.InconsistentTransferFee,
                viewModel.uiState.value.observationError
            )

            viewModel.clearObservationError()
            assertNull(viewModel.uiState.value.observationError)

            viewModel.setAccountFilter("bank")
            assertEquals("bank", viewModel.uiState.value.filter.accountId)
            assertEquals(lastValidList, viewModel.uiState.value.transactions)
            assertEquals(
                TransactionsObservationError.InconsistentTransferFee,
                viewModel.uiState.value.observationError
            )

            viewModel.setTypeFilter(TransactionHistoryTypeFilter.EXPENSES)
            assertEquals(TransactionHistoryTypeFilter.EXPENSES, viewModel.uiState.value.filter.type)
            assertEquals(lastValidList, viewModel.uiState.value.transactions)
            assertEquals(
                TransactionsObservationError.InconsistentTransferFee,
                viewModel.uiState.value.observationError
            )

            viewModel.setShowVoided(false)
            assertFalse(viewModel.uiState.value.filter.showVoided)
            assertEquals(lastValidList, viewModel.uiState.value.transactions)
            assertEquals(
                TransactionsObservationError.InconsistentTransferFee,
                viewModel.uiState.value.observationError
            )

            viewModel.clearFilters()
            assertEquals(TransactionHistoryFilter(), viewModel.uiState.value.filter)
            assertEquals(lastValidList, viewModel.uiState.value.transactions)
            assertEquals(
                TransactionsObservationError.InconsistentTransferFee,
                viewModel.uiState.value.observationError
            )

            viewModel.setAccountFilter("bank")
            transactionRepository.allTransactions.emit(listOf(validIncome, validExpense))
            runCurrent()

            assertNull(viewModel.uiState.value.observationError)
            assertEquals(listOf("exp-1"), viewModel.uiState.value.transactions.map { it.id })
        }

    @Test
    fun metadataEmissionsDuringInvalidTransactionsKeepMetadataCollectorsAliveAndRecover() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            runCurrent()

            val transfer = sameCurrencyTransfer("tr-1", sourceId = "cash", destinationId = "bank")
            val fee1 = expense("fee-1", accountId = "cash", transferFeeForId = transfer.id)
            val fee2 = expense("fee-2", accountId = "cash", transferFeeForId = transfer.id)
            transactionRepository.allTransactions.emit(listOf(transfer, fee1, fee2))
            runCurrent()
            assertEquals(
                TransactionsObservationError.InconsistentTransferFee,
                viewModel.uiState.value.observationError
            )

            accountRepository.allAccounts.emit(listOf(account(id = "cash", name = "Cash Wallet")))
            categoryRepository.allCategories.emit(
                listOf(category(id = "food", name = "Food", type = CategoryType.EXPENSE))
            )
            runCurrent()

            val duringFailureState = viewModel.uiState.value
            assertTrue(duringFailureState.hasObservedAccounts)
            assertTrue(duringFailureState.hasObservedCategories)
            assertEquals(listOf("Cash Wallet"), duringFailureState.accountFilterOptions.map { it.name })
            assertEquals(
                TransactionsObservationError.InconsistentTransferFee,
                duringFailureState.observationError
            )
            assertNull(duringFailureState.accountsObservationError)
            assertNull(duringFailureState.categoriesObservationError)
            assertFalse(duringFailureState.hasObservedTransactions)

            val validExpense = expense(id = "exp-1", accountId = "cash", categoryId = "food")
            transactionRepository.allTransactions.emit(listOf(validExpense))
            runCurrent()

            assertNull(viewModel.uiState.value.observationError)
            assertTrue(viewModel.uiState.value.hasObservedTransactions)
            val mappedInitial = viewModel.uiState.value.transactions.single() as TransactionHistoryItemUiModel.Expense
            assertEquals("Cash Wallet", mappedInitial.sourceAccount.name)
            assertEquals("Food", mappedInitial.category?.name)

            // Confirm both metadata collectors survived the earlier mapper failure and still deliver updates.
            accountRepository.allAccounts.emit(listOf(account(id = "cash", name = "Main Cash")))
            categoryRepository.allCategories.emit(
                listOf(category(id = "food", name = "Dining", type = CategoryType.EXPENSE))
            )
            runCurrent()

            val mappedUpdated = viewModel.uiState.value.transactions.single() as TransactionHistoryItemUiModel.Expense
            assertEquals("Main Cash", mappedUpdated.sourceAccount.name)
            assertEquals("Dining", mappedUpdated.category?.name)
            assertEquals(listOf("Main Cash"), viewModel.uiState.value.accountFilterOptions.map { it.name })
        }

    @Test
    fun retryWithMapperErrorDoesNotRestartHealthyStreams() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()

        val transfer = sameCurrencyTransfer("tr-1", sourceId = "cash", destinationId = "bank")
        val fee1 = expense("fee-1", accountId = "cash", transferFeeForId = transfer.id)
        val fee2 = expense("fee-2", accountId = "cash", transferFeeForId = transfer.id)
        transactionRepository.allTransactions.emit(listOf(transfer, fee1, fee2))
        accountRepository.allAccounts.emit(listOf(account(id = "cash", name = "Cash Wallet")))
        categoryRepository.allCategories.emit(listOf(category(id = "food", name = "Food")))
        runCurrent()

        assertEquals(1, transactionRepository.observeAllCalls)
        assertEquals(1, accountRepository.observeAllCalls)
        assertEquals(1, categoryRepository.observeAllCalls)
        assertEquals(
            TransactionsObservationError.InconsistentTransferFee,
            viewModel.uiState.value.observationError
        )

        viewModel.retry()
        runCurrent()

        assertEquals(1, transactionRepository.observeAllCalls)
        assertEquals(1, accountRepository.observeAllCalls)
        assertEquals(1, categoryRepository.observeAllCalls)
        assertEquals(
            TransactionsObservationError.InconsistentTransferFee,
            viewModel.uiState.value.observationError
        )
    }

    private fun viewModel() = TransactionsViewModel(
        observeAllTransactionsUseCase = ObserveAllTransactionsUseCase(transactionRepository),
        observeTransactionsForAccountUseCase = ObserveTransactionsForAccountUseCase(transactionRepository),
        observeAllAccountsUseCase = ObserveAllAccountsUseCase(accountRepository),
        observeAllCategoriesUseCase = ObserveAllCategoriesUseCase(categoryRepository),
        voidTransactionUseCase = VoidTransactionUseCase(transactionRepository)
    ).also { viewModelStore.put("transactions-${System.identityHashCode(it)}", it) }

    private fun account(
        id: String,
        name: String = id,
        currency: Currency = Currency.EGP,
        updatedAt: Instant = timestamp,
        archivedAt: Instant? = null
    ) = Account(
        id = id,
        name = name,
        type = AccountType.CASH,
        currency = currency,
        createdAt = timestamp,
        updatedAt = updatedAt,
        archivedAt = archivedAt
    )

    private fun category(
        id: String,
        name: String = id,
        type: CategoryType = CategoryType.EXPENSE,
        updatedAt: Instant = timestamp,
        archivedAt: Instant? = null
    ) = Category(
        id = id,
        name = name,
        type = type,
        createdAt = timestamp,
        updatedAt = updatedAt,
        archivedAt = archivedAt
    )

    private fun income(
        id: String = "transaction-1",
        destinationAccountId: String = "cash",
        amount: Money = Money(125, Currency.EGP),
        categoryId: String? = null,
        voidedAt: Instant? = null
    ) = IncomeTransaction(
        id = id,
        occurredAt = timestamp,
        createdAt = timestamp,
        voidedAt = voidedAt,
        destinationAccountId = destinationAccountId,
        amount = amount,
        categoryId = categoryId,
        reportingRate = ReportingRateSnapshot(amount.currency, BigDecimal.ONE, timestamp)
    )

    private fun expense(
        id: String,
        accountId: String = "cash",
        amount: Money = Money(2_500L, Currency.EGP),
        categoryId: String = "food",
        transferFeeForId: String? = null,
        voidedAt: Instant? = null
    ) = ExpenseTransaction(
        id = id,
        occurredAt = timestamp,
        createdAt = timestamp,
        voidedAt = voidedAt,
        sourceAccountId = accountId,
        amount = amount,
        categoryId = categoryId,
        reportingRate = ReportingRateSnapshot(amount.currency, BigDecimal.ONE, timestamp),
        transferFeeForId = transferFeeForId
    )

    private fun sameCurrencyTransfer(
        id: String,
        sourceId: String,
        destinationId: String,
        voidedAt: Instant? = null
    ) = TransferTransaction(
        id = id,
        occurredAt = timestamp,
        createdAt = timestamp,
        voidedAt = voidedAt,
        sourceAccountId = sourceId,
        destinationAccountId = destinationId,
        sentAmount = Money(5_000L, Currency.EGP),
        receivedAmount = Money(5_000L, Currency.EGP)
    )

    private class FakeTransactionRepository : TransactionRepository {
        val allTransactions = MutableSharedFlow<List<Transaction>>(extraBufferCapacity = 4)
        val accountFlows = mutableMapOf<String, Flow<List<Transaction>>>()
        var allFlowFactory: ((Int) -> Flow<List<Transaction>>)? = null
        var allFlow: Flow<List<Transaction>> = allTransactions
        var observeAllCalls = 0
        var observeForAccountCalls = 0
        var allCancellationCount = 0
        var voidGate: CompletableDeferred<Unit>? = null
        var voidFailure: Exception? = null
        var voidedId: String? = null
        var voidCalls = 0

        override fun observeAll(): Flow<List<Transaction>> {
            observeAllCalls++
            allFlowFactory?.let { return it(observeAllCalls) }
            return allFlow
        }

        override fun observeForAccount(accountId: String): Flow<List<Transaction>> {
            observeForAccountCalls++
            return accountFlows[accountId] ?: emptyFlow()
        }

        override suspend fun getById(id: String): Transaction? = null
        override suspend fun create(transaction: Transaction) = Unit
        override suspend fun createTransferWithFee(transfer: TransferTransaction, fee: ExpenseTransaction?) = Unit
        override suspend fun void(id: String, voidedAt: Instant) {
            voidCalls++
            voidFailure?.let { throw it }
            voidedId = id
            voidGate?.await()
        }
    }

    private class FakeAccountRepository : AccountRepository {
        val allAccounts = MutableSharedFlow<List<Account>>(extraBufferCapacity = 4)
        var allFlowFactory: ((Int) -> Flow<List<Account>>)? = null
        var allFlow: Flow<List<Account>> = allAccounts
        var observeAllCalls = 0

        override fun observeAll(): Flow<List<Account>> {
            observeAllCalls++
            allFlowFactory?.let { return it(observeAllCalls) }
            return allFlow
        }

        override fun observeActive(): Flow<List<Account>> = emptyFlow()
        override suspend fun getById(id: String): Account? = null
        override suspend fun create(account: Account) = Unit
        override suspend fun updateName(id: String, name: String, updatedAt: Instant) = Unit
        override suspend fun archive(id: String, archivedAt: Instant) = Unit
        override suspend fun unarchive(id: String, unarchivedAt: Instant) = Unit
    }

    private class FakeCategoryRepository : CategoryRepository {
        val allCategories = MutableSharedFlow<List<Category>>(extraBufferCapacity = 4)
        var allFlowFactory: ((Int) -> Flow<List<Category>>)? = null
        var allFlow: Flow<List<Category>> = allCategories
        var observeAllCalls = 0

        override fun observeAll(): Flow<List<Category>> {
            observeAllCalls++
            allFlowFactory?.let { return it(observeAllCalls) }
            return allFlow
        }

        override fun observeActive(): Flow<List<Category>> = emptyFlow()
        override suspend fun create(category: Category) = Unit
        override suspend fun updateName(id: String, name: String, updatedAt: Instant) = Unit
        override suspend fun archive(id: String, archivedAt: Instant) = Unit
        override suspend fun unarchive(id: String, unarchivedAt: Instant) = Unit
    }

    private companion object {
        val timestamp: Instant = Instant.parse("2026-12-16T10:00:00Z")
    }
}
