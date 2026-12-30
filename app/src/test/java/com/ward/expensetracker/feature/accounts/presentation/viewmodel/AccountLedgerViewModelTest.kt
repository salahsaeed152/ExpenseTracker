package com.ward.expensetracker.feature.accounts.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferRateSnapshot
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.domain.usecase.CalculateAccountBalancesUseCase
import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceRepository
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveAllAccountsUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveAllOpeningBalancesUseCase
import com.ward.expensetracker.feature.accounts.presentation.model.AccountLedgerEntryUiModel
import com.ward.expensetracker.feature.accounts.presentation.model.AccountLedgerFilter
import com.ward.expensetracker.feature.categories.domain.repository.CategoryRepository
import com.ward.expensetracker.feature.categories.domain.usecase.ObserveAllCategoriesUseCase
import com.ward.expensetracker.feature.transactions.domain.repository.InvalidVoidTimestampException
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionAlreadyVoidedException
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionNotFoundException
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import com.ward.expensetracker.feature.transactions.domain.usecase.ObserveAllTransactionsUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.VoidTransactionUseCase
import com.ward.expensetracker.feature.transactions.presentation.model.LinkedTransferFeeStatus
import com.ward.expensetracker.feature.transactions.presentation.model.MoneyUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryItemUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryTitle
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryTypeFilter
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.TransactionOperation
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.TransactionsMutationError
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
import kotlinx.coroutines.flow.flowOf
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
class AccountLedgerViewModelTest {
    private lateinit var dispatcher: TestDispatcher
    private lateinit var accountRepository: FakeAccountRepository
    private lateinit var transactionRepository: FakeTransactionRepository
    private lateinit var openingBalanceRepository: FakeOpeningBalanceRepository
    private lateinit var categoryRepository: FakeCategoryRepository
    private lateinit var viewModelStore: ViewModelStore

    @Before
    fun setUp() {
        dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        accountRepository = FakeAccountRepository()
        transactionRepository = FakeTransactionRepository()
        openingBalanceRepository = FakeOpeningBalanceRepository()
        categoryRepository = FakeCategoryRepository()
        viewModelStore = ViewModelStore()
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun initialLoadingAndFullObservationPopulatesHeaderBalanceOpeningSummaryAndEntries() =
        runTest(dispatcher) {
            val viewModel = viewModel("acc-cash")
            assertTrue(viewModel.uiState.value.isLoading)
            assertEquals("acc-cash", viewModel.uiState.value.accountId)
            assertNull(viewModel.uiState.value.currentBalanceDisplay)
            assertNull(viewModel.uiState.value.currentBalance)
            assertNull(viewModel.uiState.value.openingBalanceSummary)
            assertEquals(AccountLedgerFilter(), viewModel.uiState.value.filter)
            runCurrent()

            val cash = account(id = "acc-cash", name = "Cash Wallet", type = AccountType.CASH, currency = Currency.EGP)
            val salary = category(id = "cat-salary", name = "Salary", type = CategoryType.INCOME)
            val ob = openingBalance(id = "ob-cash", accountId = cash.id, amount = Money(100_000L, Currency.EGP))
            val inc = income(
                id = "inc-1",
                destinationAccountId = cash.id,
                amount = Money(25_000L, Currency.EGP),
                categoryId = salary.id
            )

            accountRepository.allAccounts.emit(listOf(cash))
            transactionRepository.allTransactions.emit(listOf(inc))
            openingBalanceRepository.allOpeningBalances.emit(listOf(ob))
            categoryRepository.allCategories.emit(listOf(salary))
            runCurrent()

            val state = viewModel.uiState.value
            assertFalse(state.isLoading)
            assertFalse(state.isAccountMissing)
            assertFalse(state.isArchived)
            assertEquals("Cash Wallet", state.accountName)
            assertEquals(AccountType.CASH, state.accountType)
            assertEquals(Currency.EGP, state.currency)
            assertTrue(state.hasObservedAccounts)
            assertTrue(state.hasObservedTransactions)
            assertTrue(state.hasObservedOpeningBalances)
            assertTrue(state.hasObservedCategories)
            assertEquals("1,250.00 EGP", state.currentBalanceDisplay)
            assertEquals(MoneyUiModel(125_000L, Currency.EGP), state.currentBalance)
            assertEquals("+1,000.00 EGP", state.openingBalanceSummary?.formattedAmount)
            assertEquals(listOf("tx_inc-1", "ob_ob-cash"), state.entries.map { it.stableKey })
            val mappedInc = (state.entries[0] as AccountLedgerEntryUiModel.TransactionEntry).item
            assertEquals(TransactionHistoryTitle.Resolved("Salary"), mappedInc.title)
        }

    @Test
    fun missingAccountAndBlankSavedStateHandleMarkAccountMissingWithoutCrashing() =
        runTest(dispatcher) {
            val missingVm = viewModel("acc-unknown")
            runCurrent()
            accountRepository.allAccounts.emit(listOf(account(id = "acc-cash", name = "Cash")))
            transactionRepository.allTransactions.emit(emptyList())
            openingBalanceRepository.allOpeningBalances.emit(emptyList())
            runCurrent()

            val missingState = missingVm.uiState.value
            assertTrue(missingState.isAccountMissing)
            assertFalse(missingState.isLoading)
            assertNull(missingState.accountName)
            assertNull(missingState.currentBalanceDisplay)
            assertNull(missingState.currentBalance)
            assertNull(missingState.openingBalanceSummary)
            assertTrue(missingState.entries.isEmpty())

            val accountCallsBeforeBlank = accountRepository.observeAllCalls
            val transactionCallsBeforeBlank = transactionRepository.observeAllCalls
            val blankVm = viewModel("")
            runCurrent()
            val blankState = blankVm.uiState.value
            assertTrue(blankState.isAccountMissing)
            assertFalse(blankState.isLoading)
            assertEquals(accountCallsBeforeBlank, accountRepository.observeAllCalls)
            assertEquals(transactionCallsBeforeBlank, transactionRepository.observeAllCalls)
        }

    @Test
    fun archivedAccountRemainsInspectableWithHistoricalBalanceAndLedgerEntries() =
        runTest(dispatcher) {
            val archivedAt = timestamp.plusSeconds(60)
            val archivedAccount = account(
                id = "acc-old",
                name = "Legacy Bank",
                type = AccountType.BANK,
                currency = Currency.USD,
                archivedAt = archivedAt
            )
            val ob = openingBalance("ob-old", archivedAccount.id, Money(50_000L, Currency.USD))
            val exp = expense(
                id = "exp-old",
                accountId = archivedAccount.id,
                amount = Money(12_500L, Currency.USD),
                categoryId = "cat-food"
            )

            val viewModel = viewModel(archivedAccount.id)
            runCurrent()
            accountRepository.allAccounts.emit(listOf(archivedAccount))
            transactionRepository.allTransactions.emit(listOf(exp))
            openingBalanceRepository.allOpeningBalances.emit(listOf(ob))
            categoryRepository.allCategories.emit(listOf(category("cat-food", "Food")))
            runCurrent()

            val state = viewModel.uiState.value
            assertFalse(state.isAccountMissing)
            assertTrue(state.isArchived)
            assertEquals("Legacy Bank", state.accountName)
            assertEquals(AccountType.BANK, state.accountType)
            assertEquals(Currency.USD, state.currency)
            assertEquals("375.00 USD", state.currentBalanceDisplay)
            assertEquals(MoneyUiModel(37_500L, Currency.USD), state.currentBalance)
            assertEquals("+500.00 USD", state.openingBalanceSummary?.formattedAmount)
            assertEquals(listOf("tx_exp-old", "ob_ob-old"), state.entries.map { it.stableKey })
        }

    @Test
    fun supportsEmptyLedgerBothWithAndWithoutOpeningBalance() = runTest(dispatcher) {
        val cash = account(id = "acc-cash", name = "Cash")
        val viewModel = viewModel(cash.id)
        runCurrent()

        accountRepository.allAccounts.emit(listOf(cash))
        transactionRepository.allTransactions.emit(emptyList())
        openingBalanceRepository.allOpeningBalances.emit(emptyList())
        runCurrent()

        val emptyState = viewModel.uiState.value
        assertFalse(emptyState.isLoading)
        assertTrue(emptyState.hasObservedOpeningBalances)
        assertNull(emptyState.openingBalanceSummary)
        assertEquals("0.00 EGP", emptyState.currentBalanceDisplay)
        assertEquals(MoneyUiModel(0L, Currency.EGP), emptyState.currentBalance)
        assertTrue(emptyState.entries.isEmpty())

        val ob = openingBalance("ob-cash", cash.id, Money(20_000L, Currency.EGP))
        openingBalanceRepository.allOpeningBalances.emit(listOf(ob))
        runCurrent()

        val withObState = viewModel.uiState.value
        assertEquals("200.00 EGP", withObState.currentBalanceDisplay)
        assertEquals(MoneyUiModel(20_000L, Currency.EGP), withObState.currentBalance)
        assertEquals("+200.00 EGP", withObState.openingBalanceSummary?.formattedAmount)
        assertEquals(listOf("ob_ob-cash"), withObState.entries.map { it.stableKey })
    }

    @Test
    fun independentObservationErrorsAndSelectiveRetryDoNotRestartHealthyStreams() =
        runTest(dispatcher) {
            openingBalanceRepository.allFlowFactory = { attempt ->
                if (attempt == 1) {
                    flow { throw IllegalStateException("opening balances failed") }
                } else {
                    openingBalanceRepository.allOpeningBalances
                }
            }
            categoryRepository.allFlowFactory = { attempt ->
                if (attempt == 1) {
                    flow { throw IllegalStateException("categories failed") }
                } else {
                    categoryRepository.allCategories
                }
            }

            val cash = account(id = "acc-cash", name = "Cash")
            val exp = expense(id = "exp-1", accountId = cash.id, categoryId = "cat-food")
            val viewModel = viewModel(cash.id)
            runCurrent()

            accountRepository.allAccounts.emit(listOf(cash))
            transactionRepository.allTransactions.emit(listOf(exp))
            runCurrent()

            val errored = viewModel.uiState.value
            assertFalse(errored.isLoading)
            assertTrue(errored.hasObservedAccounts)
            assertTrue(errored.hasObservedTransactions)
            assertFalse(errored.hasObservedOpeningBalances)
            assertFalse(errored.hasObservedCategories)
            assertNull(errored.observationError)
            assertNull(errored.accountsObservationError)
            assertEquals(AccountLedgerObservationError.Unexpected, errored.openingBalancesObservationError)
            assertEquals(AccountLedgerObservationError.Unexpected, errored.categoriesObservationError)
            assertNull(errored.currentBalanceDisplay)
            assertNull(errored.currentBalance)
            assertNull(errored.openingBalanceSummary)
            assertEquals(listOf("tx_exp-1"), errored.entries.map { it.stableKey })
            assertEquals(1, accountRepository.observeAllCalls)
            assertEquals(1, transactionRepository.observeAllCalls)
            assertEquals(1, openingBalanceRepository.observeAllCalls)
            assertEquals(1, categoryRepository.observeAllCalls)

            viewModel.clearOpeningBalancesObservationError()
            viewModel.clearCategoriesObservationError()
            assertNull(viewModel.uiState.value.openingBalancesObservationError)
            assertNull(viewModel.uiState.value.categoriesObservationError)
            // Failed jobs are inactive, so retry restarts only those inactive streams.
            viewModel.retry()
            runCurrent()

            assertEquals(1, accountRepository.observeAllCalls)
            assertEquals(1, transactionRepository.observeAllCalls)
            assertEquals(2, openingBalanceRepository.observeAllCalls)
            assertEquals(2, categoryRepository.observeAllCalls)

            openingBalanceRepository.allOpeningBalances.emit(
                listOf(openingBalance("ob-cash", cash.id, Money(10_000L, Currency.EGP)))
            )
            categoryRepository.allCategories.emit(listOf(category("cat-food", "Food")))
            runCurrent()

            val recovered = viewModel.uiState.value
            assertTrue(recovered.hasObservedOpeningBalances)
            assertTrue(recovered.hasObservedCategories)
            assertEquals("75.00 EGP", recovered.currentBalanceDisplay)
            assertEquals(MoneyUiModel(7_500L, Currency.EGP), recovered.currentBalance)
            assertEquals("+100.00 EGP", recovered.openingBalanceSummary?.formattedAmount)
            val resolvedItem = (recovered.entries[0] as AccountLedgerEntryUiModel.TransactionEntry).item
            assertEquals(TransactionHistoryTitle.Resolved("Food"), resolvedItem.title)

            // Retry while all streams are healthy is a no-op.
            viewModel.retry()
            runCurrent()
            assertEquals(1, accountRepository.observeAllCalls)
            assertEquals(1, transactionRepository.observeAllCalls)
            assertEquals(2, openingBalanceRepository.observeAllCalls)
            assertEquals(2, categoryRepository.observeAllCalls)
        }

    @Test
    fun accountsAndTransactionsErrorsAreHandledIndependentlyAndRecoverViaRetry() =
        runTest(dispatcher) {
            accountRepository.allFlowFactory = { attempt ->
                if (attempt == 1) flow { throw IllegalStateException("accounts failed") }
                else accountRepository.allAccounts
            }
            transactionRepository.allFlowFactory = { attempt ->
                if (attempt == 1) flow { throw IllegalStateException("transactions failed") }
                else transactionRepository.allTransactions
            }

            val viewModel = viewModel("acc-cash")
            runCurrent()
            openingBalanceRepository.allOpeningBalances.emit(emptyList())
            runCurrent()

            val failed = viewModel.uiState.value
            assertFalse(failed.isLoading)
            assertEquals(AccountLedgerObservationError.Unexpected, failed.accountsObservationError)
            assertEquals(AccountLedgerObservationError.Unexpected, failed.observationError)
            assertNull(failed.currentBalanceDisplay)

            viewModel.clearAccountsObservationError()
            viewModel.clearObservationError()
            assertNull(viewModel.uiState.value.accountsObservationError)
            assertNull(viewModel.uiState.value.observationError)

            viewModel.retry()
            runCurrent()
            assertEquals(2, accountRepository.observeAllCalls)
            assertEquals(2, transactionRepository.observeAllCalls)
            assertEquals(1, openingBalanceRepository.observeAllCalls)
            assertEquals(1, categoryRepository.observeAllCalls)

            accountRepository.allAccounts.emit(listOf(account("acc-cash", "Cash")))
            transactionRepository.allTransactions.emit(listOf(income("inc-1", "acc-cash", Money(5_000L, Currency.EGP))))
            runCurrent()

            assertEquals("50.00 EGP", viewModel.uiState.value.currentBalanceDisplay)
            assertEquals(listOf("tx_inc-1"), viewModel.uiState.value.entries.map { it.stableKey })
        }

    @Test
    fun doesNotFabricateBalanceBeforeAllRequiredStreamsSucceed() = runTest(dispatcher) {
        val cash = account("acc-cash", "Cash")
        val viewModel = viewModel(cash.id)
        runCurrent()

        accountRepository.allAccounts.emit(listOf(cash))
        transactionRepository.allTransactions.emit(listOf(income("inc-1", cash.id, Money(5_000L, Currency.EGP))))
        runCurrent()

        // Opening balances haven't emitted yet -> no balance fabricated!
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.currentBalanceDisplay)
        assertNull(viewModel.uiState.value.currentBalance)
        assertNull(viewModel.uiState.value.openingBalanceSummary)
        assertEquals(listOf("tx_inc-1"), viewModel.uiState.value.entries.map { it.stableKey })

        openingBalanceRepository.allOpeningBalances.emit(emptyList())
        runCurrent()
        assertEquals("50.00 EGP", viewModel.uiState.value.currentBalanceDisplay)
        assertEquals(MoneyUiModel(5_000L, Currency.EGP), viewModel.uiState.value.currentBalance)
    }

    @Test
    fun filtersRunInMemoryWithoutRestartingStreamsAndNeverChangeCurrentBalanceDisplay() =
        runTest(dispatcher) {
            val cash = account("acc-cash", "Cash")
            val ob = openingBalance("ob-cash", cash.id, Money(100_000L, Currency.EGP))
            val inc = income(id = "inc-1", destinationAccountId = cash.id, amount = Money(50_000L, Currency.EGP))
            val exp = expense(id = "exp-1", accountId = cash.id, amount = Money(20_000L, Currency.EGP))
            val voidExp = expense(
                id = "exp-void",
                accountId = cash.id,
                amount = Money(9_000L, Currency.EGP),
                voidedAt = timestamp.plusSeconds(10)
            )
            val tr = sameCurrencyTransfer("tr-1", sourceId = cash.id, destinationId = "acc-bank")

            val viewModel = viewModel(cash.id)
            runCurrent()
            accountRepository.allAccounts.emit(listOf(cash, account("acc-bank", "Bank")))
            transactionRepository.allTransactions.emit(listOf(inc, exp, voidExp, tr))
            openingBalanceRepository.allOpeningBalances.emit(listOf(ob))
            runCurrent()

            val expectedBalance = "1,250.00 EGP" // 1000 + 500 - 200 - 50
            val expectedBalanceMoney = MoneyUiModel(125_000L, Currency.EGP)
            assertEquals(expectedBalance, viewModel.uiState.value.currentBalanceDisplay)
            assertEquals(expectedBalanceMoney, viewModel.uiState.value.currentBalance)

            viewModel.setTypeFilter(TransactionHistoryTypeFilter.EXPENSES)
            assertEquals(expectedBalance, viewModel.uiState.value.currentBalanceDisplay)
            assertEquals(expectedBalanceMoney, viewModel.uiState.value.currentBalance)
            assertEquals(listOf("tx_exp-1", "tx_exp-void"), viewModel.uiState.value.entries.map { it.stableKey })

            viewModel.setShowVoided(false)
            assertEquals(expectedBalance, viewModel.uiState.value.currentBalanceDisplay)
            assertEquals(expectedBalanceMoney, viewModel.uiState.value.currentBalance)
            assertEquals(listOf("tx_exp-1"), viewModel.uiState.value.entries.map { it.stableKey })

            viewModel.setTypeFilter(TransactionHistoryTypeFilter.INCOME)
            assertEquals(expectedBalance, viewModel.uiState.value.currentBalanceDisplay)
            assertEquals(expectedBalanceMoney, viewModel.uiState.value.currentBalance)
            assertEquals(listOf("tx_inc-1"), viewModel.uiState.value.entries.map { it.stableKey })

            viewModel.setTypeFilter(TransactionHistoryTypeFilter.TRANSFERS)
            assertEquals(expectedBalance, viewModel.uiState.value.currentBalanceDisplay)
            assertEquals(expectedBalanceMoney, viewModel.uiState.value.currentBalance)
            assertEquals(listOf("tx_tr-1"), viewModel.uiState.value.entries.map { it.stableKey })

            viewModel.clearFilters()
            assertEquals(AccountLedgerFilter(), viewModel.uiState.value.filter)
            assertEquals(expectedBalance, viewModel.uiState.value.currentBalanceDisplay)
            assertEquals(expectedBalanceMoney, viewModel.uiState.value.currentBalance)
            assertTrue(viewModel.uiState.value.entries.any { it.stableKey == "ob_ob-cash" })

            assertEquals(1, accountRepository.observeAllCalls)
            assertEquals(1, transactionRepository.observeAllCalls)
            assertEquals(1, openingBalanceRepository.observeAllCalls)
            assertEquals(1, categoryRepository.observeAllCalls)
        }

    @Test
    fun initialDuplicateFeeEmissionSurfacesMapperErrorWithoutFabricatingObservedState() =
        runTest(dispatcher) {
            val cash = account("acc-cash", "Cash")
            val viewModel = viewModel(cash.id)
            runCurrent()

            accountRepository.allAccounts.emit(listOf(cash, account("acc-bank", "Bank")))
            openingBalanceRepository.allOpeningBalances.emit(emptyList())
            val tr = sameCurrencyTransfer("tr-dup", sourceId = cash.id, destinationId = "acc-bank")
            val fee1 = expense("fee-1", accountId = cash.id, transferFeeForId = tr.id)
            val fee2 = expense("fee-2", accountId = cash.id, transferFeeForId = tr.id)
            transactionRepository.allTransactions.emit(listOf(tr, fee1, fee2))
            runCurrent()

            val state = viewModel.uiState.value
            assertFalse(state.isLoading)
            assertFalse(state.hasObservedTransactions)
            assertTrue(state.entries.isEmpty())
            assertNull(state.currentBalanceDisplay)
            assertEquals(AccountLedgerObservationError.InconsistentTransferFee, state.observationError)

            // Dismissing error banner does not mark invalid initial transactions as observed.
            viewModel.clearObservationError()
            assertNull(viewModel.uiState.value.observationError)
            assertFalse(viewModel.uiState.value.hasObservedTransactions)

            // Retrying with active streams doesn't restart healthy streams, and re-surfaces invalid data.
            viewModel.retry()
            runCurrent()
            assertEquals(1, accountRepository.observeAllCalls)
            assertEquals(1, transactionRepository.observeAllCalls)
            assertEquals(1, openingBalanceRepository.observeAllCalls)
            assertEquals(1, categoryRepository.observeAllCalls)
            assertEquals(AccountLedgerObservationError.InconsistentTransferFee, viewModel.uiState.value.observationError)
        }

    @Test
    fun financialCalculationExceptionsSurfaceSafelyAndClearBalanceWithoutCrashing() =
        runTest(dispatcher) {
            val cash = account("acc-cash", "Cash", currency = Currency.EGP)
            val viewModel = viewModel(cash.id)
            runCurrent()

            accountRepository.allAccounts.emit(listOf(cash))
            openingBalanceRepository.allOpeningBalances.emit(
                listOf(
                    openingBalance("ob-1", cash.id, Money(1_000L, Currency.EGP)),
                    openingBalance("ob-2", cash.id, Money(2_000L, Currency.EGP))
                )
            )
            runCurrent()
            transactionRepository.allTransactions.emit(listOf(income("inc-1", cash.id, Money(5_000L, Currency.EGP))))
            runCurrent()

            val multiObError = viewModel.uiState.value
            assertFalse(multiObError.isLoading)
            assertFalse(multiObError.hasObservedTransactions)
            assertTrue(multiObError.entries.isEmpty())
            assertEquals(AccountLedgerObservationError.CalculationFailed, multiObError.observationError)
            assertNull(multiObError.currentBalanceDisplay)
            assertNull(multiObError.openingBalanceSummary)

            // Retry after initial CalculationFailed re-evaluates without restarting healthy streams.
            viewModel.retry()
            runCurrent()
            assertEquals(1, accountRepository.observeAllCalls)
            assertEquals(1, transactionRepository.observeAllCalls)
            assertEquals(1, openingBalanceRepository.observeAllCalls)
            assertEquals(1, categoryRepository.observeAllCalls)
            assertFalse(viewModel.uiState.value.hasObservedTransactions)
            assertTrue(viewModel.uiState.value.entries.isEmpty())
            assertEquals(AccountLedgerObservationError.CalculationFailed, viewModel.uiState.value.observationError)

            // Clearing duplicate opening balances allows initial valid transaction to commit cleanly.
            openingBalanceRepository.allOpeningBalances.emit(emptyList())
            runCurrent()
            assertTrue(viewModel.uiState.value.hasObservedTransactions)
            assertEquals(listOf("tx_inc-1"), viewModel.uiState.value.entries.map { it.stableKey })
            assertEquals("50.00 EGP", viewModel.uiState.value.currentBalanceDisplay)
            assertNull(viewModel.uiState.value.observationError)

            // Subsequent orphan transfer fee is rejected atomically by CalculateAccountBalancesUseCase.
            val orphanFee = expense(
                id = "fee-orphan",
                accountId = cash.id,
                amount = Money(500L, Currency.EGP),
                transferFeeForId = "tr-nonexistent"
            )
            transactionRepository.allTransactions.emit(listOf(orphanFee))
            runCurrent()

            val orphanFeeState = viewModel.uiState.value
            assertTrue(orphanFeeState.hasObservedTransactions)
            assertEquals(listOf("tx_inc-1"), orphanFeeState.entries.map { it.stableKey })
            assertEquals(AccountLedgerObservationError.InconsistentTransferFee, orphanFeeState.observationError)
            assertNull(orphanFeeState.currentBalanceDisplay)
            assertNull(orphanFeeState.openingBalanceSummary)

            // Initial orphan transfer fee on a fresh ledger must not publish entries or mark observed.
            val orphanVm = viewModel(cash.id)
            runCurrent()
            accountRepository.allAccounts.emit(listOf(cash))
            openingBalanceRepository.allOpeningBalances.emit(emptyList())
            transactionRepository.allTransactions.emit(listOf(orphanFee))
            runCurrent()

            val initialOrphanState = orphanVm.uiState.value
            assertFalse(initialOrphanState.hasObservedTransactions)
            assertTrue(initialOrphanState.entries.isEmpty())
            assertEquals(AccountLedgerObservationError.InconsistentTransferFee, initialOrphanState.observationError)
            assertNull(initialOrphanState.currentBalanceDisplay)
        }

    @Test
    fun preservesLastValidEntriesDuringLaterInvalidEmissionsAndRecoversOnValidEmission() =
        runTest(dispatcher) {
            val cash = account("acc-cash", "Cash", currency = Currency.EGP)
            val bank = account("acc-bank", "Bank", currency = Currency.EGP)
            val viewModel = viewModel(cash.id)
            runCurrent()

            val validIncome = income("inc-1", cash.id, Money(50_000L, Currency.EGP))
            val ob = openingBalance("ob-cash", cash.id, Money(10_000L, Currency.EGP))
            accountRepository.allAccounts.emit(listOf(cash, bank))
            openingBalanceRepository.allOpeningBalances.emit(listOf(ob))
            transactionRepository.allTransactions.emit(listOf(validIncome))
            runCurrent()

            val initialEntries = viewModel.uiState.value.entries
            assertEquals("600.00 EGP", viewModel.uiState.value.currentBalanceDisplay)
            assertEquals(listOf("tx_inc-1", "ob_ob-cash"), initialEntries.map { it.stableKey })

            // Subsequent emission with duplicate fees fails mapping -> preserves initialEntries, clears balance.
            val trDup = sameCurrencyTransfer("tr-dup", cash.id, bank.id)
            val fee1 = expense("fee-1", cash.id, transferFeeForId = trDup.id)
            val fee2 = expense("fee-2", cash.id, transferFeeForId = trDup.id)
            transactionRepository.allTransactions.emit(listOf(validIncome, trDup, fee1, fee2))
            runCurrent()

            val dupState = viewModel.uiState.value
            assertEquals(initialEntries, dupState.entries)
            assertTrue(dupState.hasObservedTransactions)
            assertNull(dupState.currentBalanceDisplay)
            assertEquals(AccountLedgerObservationError.InconsistentTransferFee, dupState.observationError)

            // Filter changes while cached data is invalid do not crash and keep last valid entries.
            viewModel.setTypeFilter(TransactionHistoryTypeFilter.EXPENSES)
            assertEquals(initialEntries, viewModel.uiState.value.entries)
            assertEquals(
                AccountLedgerObservationError.InconsistentTransferFee,
                viewModel.uiState.value.observationError
            )
            viewModel.clearFilters()

            // Metadata emission during invalid state still delivers updates without killing collectors.
            categoryRepository.allCategories.emit(listOf(category("cat-fee", "Bank Fees")))
            runCurrent()
            assertTrue(viewModel.uiState.value.hasObservedCategories)

            // Recover with valid transactions (transfer + single fee + existing income).
            val validTransfer = sameCurrencyTransfer("tr-valid", cash.id, bank.id)
            val validFee = expense(
                id = "fee-valid",
                accountId = cash.id,
                amount = Money(500L, Currency.EGP),
                categoryId = "cat-fee",
                transferFeeForId = validTransfer.id
            )
            transactionRepository.allTransactions.emit(listOf(validIncome, validTransfer, validFee))
            runCurrent()

            val recovered = viewModel.uiState.value
            assertNull(recovered.observationError)
            // 100.00 + 500.00 - 50.00 - 5.00 = 545.00 EGP
            assertEquals("545.00 EGP", recovered.currentBalanceDisplay)
            assertEquals("+100.00 EGP", recovered.openingBalanceSummary?.formattedAmount)
            assertEquals(
                listOf("tx_fee-valid", "tx_inc-1", "tx_tr-valid", "ob_ob-cash"),
                recovered.entries.map { it.stableKey }
            )
        }

    @Test
    fun voidingParentTransferReactivelyUpdatesBalanceFeeExclusionAndDestinationLinkedFee() =
        runTest(dispatcher) {
            val src = account("src", "USD Cash", currency = Currency.USD)
            val dst = account("dst", "EGP Bank", currency = Currency.EGP)
            val srcOb = openingBalance("ob-src", src.id, Money(20_000L, Currency.USD))
            val dstOb = openingBalance("ob-dst", dst.id, Money(100_000L, Currency.EGP))
            val transfer = TransferTransaction(
                id = "tr-1",
                occurredAt = timestamp,
                createdAt = timestamp,
                sourceAccountId = src.id,
                destinationAccountId = dst.id,
                sentAmount = Money(5_000L, Currency.USD),
                receivedAmount = Money(250_000L, Currency.EGP),
                appliedRate = TransferRateSnapshot(
                    fromCurrency = Currency.USD,
                    toCurrency = Currency.EGP,
                    toPerFrom = BigDecimal("50.00"),
                    appliedAt = timestamp
                )
            )
            val fee = expense(
                id = "fee-1",
                accountId = src.id,
                amount = Money(200L, Currency.USD),
                transferFeeForId = transfer.id
            )

            val srcVm = viewModel(src.id)
            val dstVm = viewModel(dst.id)
            runCurrent()

            accountRepository.allAccounts.emit(listOf(src, dst))
            openingBalanceRepository.allOpeningBalances.emit(listOf(srcOb, dstOb))
            transactionRepository.allTransactions.emit(listOf(transfer, fee))
            runCurrent()

            assertEquals("148.00 USD", srcVm.uiState.value.currentBalanceDisplay)
            assertEquals("3,500.00 EGP", dstVm.uiState.value.currentBalanceDisplay)
            assertFalse(dstVm.uiState.value.entries.any { it.stableKey == "tx_fee-1" })
            val initialDstTransfer = dstVm.uiState.value.entries
                .filterIsInstance<AccountLedgerEntryUiModel.TransactionEntry>()
                .first { it.item.id == transfer.id }
                .item as TransactionHistoryItemUiModel.Transfer
            assertEquals(LinkedTransferFeeStatus.ACTIVE, initialDstTransfer.linkedFee?.status)

            var voidSucceeded = false
            srcVm.voidTransaction(transfer.id) { voidSucceeded = true }
            advanceUntilIdle()
            assertTrue(voidSucceeded)
            assertEquals(transfer.id, transactionRepository.voidedId)

            val voidedTransfer = transfer.copy(voidedAt = timestamp.plusSeconds(30))
            transactionRepository.allTransactions.emit(listOf(voidedTransfer, fee))
            runCurrent()

            assertEquals("200.00 USD", srcVm.uiState.value.currentBalanceDisplay)
            assertEquals("1,000.00 EGP", dstVm.uiState.value.currentBalanceDisplay)

            val srcFeeItem = srcVm.uiState.value.entries
                .filterIsInstance<AccountLedgerEntryUiModel.TransactionEntry>()
                .first { it.item.id == fee.id }
                .item
            assertFalse(srcFeeItem.isVoided)
            assertTrue(srcFeeItem.isExcludedByVoidedParentTransfer)
            assertTrue(srcFeeItem.isExcludedFromCalculations)

            assertFalse(dstVm.uiState.value.entries.any { it.stableKey == "tx_fee-1" })
            val dstTransferItem = dstVm.uiState.value.entries
                .filterIsInstance<AccountLedgerEntryUiModel.TransactionEntry>()
                .first { it.item.id == transfer.id }
                .item as TransactionHistoryItemUiModel.Transfer
            assertEquals(LinkedTransferFeeStatus.EXCLUDED_BY_VOIDED_PARENT, dstTransferItem.linkedFee?.status)
        }

    @Test
    fun voidGuardsConcurrencyMapsFailuresAndHandlesCancellationAndStoreCleanup() =
        runTest(dispatcher) {
            val gate = CompletableDeferred<Unit>()
            transactionRepository.voidGate = gate
            val viewModel = viewModel("acc-cash")
            var firstOk = false
            var secondOk = false

            viewModel.voidTransaction("tx-1") { firstOk = true }
            viewModel.voidTransaction("tx-2") { secondOk = true }
            assertEquals(TransactionOperation.VOID, viewModel.uiState.value.activeOperation)
            runCurrent()

            assertEquals("tx-1", transactionRepository.voidedId)
            assertEquals(1, transactionRepository.voidCalls)
            assertFalse(firstOk)
            assertFalse(secondOk)

            gate.complete(Unit)
            advanceUntilIdle()
            assertTrue(firstOk)
            assertFalse(secondOk)
            assertNull(viewModel.uiState.value.activeOperation)

            transactionRepository.voidGate = null
            val failures = listOf(
                TransactionNotFoundException("missing") to TransactionsMutationError.TransactionNotFound,
                TransactionAlreadyVoidedException("voided") to TransactionsMutationError.TransactionAlreadyVoided,
                InvalidVoidTimestampException("bad-time", timestamp) to TransactionsMutationError.InvalidVoidTimestamp,
                IllegalStateException("unexpected") to TransactionsMutationError.Unexpected
            )
            for ((failure, expectedError) in failures) {
                transactionRepository.voidFailure = failure
                var ok = false
                viewModel.voidTransaction("tx-err") { ok = true }
                advanceUntilIdle()
                assertFalse(ok)
                assertEquals(expectedError, viewModel.uiState.value.mutationError)
                assertNull(viewModel.uiState.value.activeOperation)
            }
            viewModel.clearMutationError()
            assertNull(viewModel.uiState.value.mutationError)

            transactionRepository.voidFailure = CancellationException("cancelled")
            var cancelOk = false
            viewModel.voidTransaction("tx-cancel") { cancelOk = true }
            advanceUntilIdle()
            assertFalse(cancelOk)
            assertNull(viewModel.uiState.value.mutationError)
            assertNull(viewModel.uiState.value.activeOperation)
        }

    @Test
    fun cancellationExceptionsInStreamsDoNotProduceErrorsAndStoreClearReleasesVoidLock() =
        runTest(dispatcher) {
            accountRepository.allFlow = flow { throw CancellationException("accounts cancelled") }
            transactionRepository.allFlow = flow { throw CancellationException("tx cancelled") }
            openingBalanceRepository.allFlow = flow { throw CancellationException("ob cancelled") }
            categoryRepository.allFlow = flow { throw CancellationException("cat cancelled") }

            val viewModel = viewModel("acc-cash")
            runCurrent()

            assertNull(viewModel.uiState.value.observationError)
            assertNull(viewModel.uiState.value.accountsObservationError)
            assertNull(viewModel.uiState.value.openingBalancesObservationError)
            assertNull(viewModel.uiState.value.categoriesObservationError)

            viewModel.voidTransaction("tx-1")
            assertEquals(TransactionOperation.VOID, viewModel.uiState.value.activeOperation)

            viewModelStore.clear()
            runCurrent()
            assertNull(viewModel.uiState.value.activeOperation)
            assertNull(transactionRepository.voidedId)
        }

    @Test
    fun releasesVoidLockIfLaunchFailsSynchronously() {
        val viewModel = viewModel("acc-cash")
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
    fun callbackExceptionIsNotSwallowedOrClassifiedAsMutationErrorAndReleasesLock() {
        val viewModel = viewModel("acc-cash")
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
    fun dismissingStreamErrorAfterValidEmissionDoesNotTreatTerminatedStreamAsHealthyOrFabricateBalance() =
        runTest(dispatcher) {
            val cash = account("acc-cash", "Cash", currency = Currency.EGP)
            val inc = income("inc-1", cash.id, Money(25_000L, Currency.EGP))
            val ob = openingBalance("ob-cash", cash.id, Money(100_000L, Currency.EGP))
            val streamControl = MutableSharedFlow<Result<List<Transaction>>>(extraBufferCapacity = 4)
            transactionRepository.allFlowFactory = { attempt ->
                if (attempt == 1) {
                    flow {
                        streamControl.collect { result ->
                            emit(result.getOrThrow())
                        }
                    }
                } else {
                    transactionRepository.allTransactions
                }
            }

            val controlledVm = viewModel(cash.id)
            runCurrent()
            accountRepository.allAccounts.emit(listOf(cash))
            openingBalanceRepository.allOpeningBalances.emit(listOf(ob))
            streamControl.emit(Result.success(listOf(inc)))
            runCurrent()

            assertEquals("1,250.00 EGP", controlledVm.uiState.value.currentBalanceDisplay)
            assertEquals(listOf("tx_inc-1", "ob_ob-cash"), controlledVm.uiState.value.entries.map { it.stableKey })

            // Terminating transactions stream surfaces error and clears verified balance.
            streamControl.emit(Result.failure(IllegalStateException("transactions stream died")))
            runCurrent()
            assertEquals(AccountLedgerObservationError.Unexpected, controlledVm.uiState.value.observationError)
            assertNull(controlledVm.uiState.value.currentBalanceDisplay)

            // Dismissing error banner does NOT mark terminated stream healthy.
            controlledVm.clearObservationError()
            assertNull(controlledVm.uiState.value.observationError)
            assertNull(controlledVm.uiState.value.currentBalanceDisplay)

            // Filter change & another stream emission trigger rebuildUiState() — balance MUST remain unverified (null).
            controlledVm.setTypeFilter(TransactionHistoryTypeFilter.INCOME)
            openingBalanceRepository.allOpeningBalances.emit(
                listOf(openingBalance("ob-cash", cash.id, Money(200_000L, Currency.EGP)))
            )
            runCurrent()
            assertNull(controlledVm.uiState.value.currentBalanceDisplay)
            assertNull(controlledVm.uiState.value.observationError)
            assertEquals(listOf("tx_inc-1"), controlledVm.uiState.value.entries.map { it.stableKey })

            val callsBeforeRetryAccounts = accountRepository.observeAllCalls
            val callsBeforeRetryTx = transactionRepository.observeAllCalls
            val callsBeforeRetryOb = openingBalanceRepository.observeAllCalls
            val callsBeforeRetryCat = categoryRepository.observeAllCalls

            // Retry restarts ONLY the failed transactions stream and stays pending/unverified before emission.
            controlledVm.retry()
            runCurrent()
            assertEquals(callsBeforeRetryAccounts, accountRepository.observeAllCalls)
            assertEquals(callsBeforeRetryTx + 1, transactionRepository.observeAllCalls)
            assertEquals(callsBeforeRetryOb, openingBalanceRepository.observeAllCalls)
            assertEquals(callsBeforeRetryCat, categoryRepository.observeAllCalls)
            assertTrue(controlledVm.uiState.value.isLoading)
            assertNull(controlledVm.uiState.value.currentBalanceDisplay)
            assertNull(controlledVm.uiState.value.openingBalanceSummary)
            assertEquals(listOf("tx_inc-1"), controlledVm.uiState.value.entries.map { it.stableKey })

            // Other streams emitting while transactions retry is pending must not verify balance or leak unvalidated snapshot.
            val obPending = openingBalance("ob-cash", cash.id, Money(300_000L, Currency.EGP))
            openingBalanceRepository.allOpeningBalances.emit(listOf(obPending))
            controlledVm.setTypeFilter(TransactionHistoryTypeFilter.ALL)
            runCurrent()
            assertTrue(controlledVm.uiState.value.isLoading)
            assertNull(controlledVm.uiState.value.currentBalanceDisplay)
            assertNull(controlledVm.uiState.value.openingBalanceSummary)
            assertEquals(listOf("tx_inc-1", "ob_ob-cash"), controlledVm.uiState.value.entries.map { it.stableKey })

            // Valid new emission restores healthy state and recomputes verified balance (3000 + 250 + 500 = 3750).
            val inc2 = income("inc-2", cash.id, Money(50_000L, Currency.EGP))
            transactionRepository.allTransactions.emit(listOf(inc, inc2))
            runCurrent()
            assertFalse(controlledVm.uiState.value.isLoading)
            assertEquals("3,750.00 EGP", controlledVm.uiState.value.currentBalanceDisplay)
            assertEquals("+3,000.00 EGP", controlledVm.uiState.value.openingBalanceSummary?.formattedAmount)
            assertEquals(listOf("tx_inc-1", "tx_inc-2", "ob_ob-cash"), controlledVm.uiState.value.entries.map { it.stableKey })
        }

    @Test
    fun dismissingAccountsErrorAfterValidEmissionDoesNotTreatTerminatedStreamAsHealthy() =
        runTest(dispatcher) {
            val streamControl = MutableSharedFlow<Result<List<Account>>>(extraBufferCapacity = 4)
            accountRepository.allFlowFactory = { attempt ->
                if (attempt == 1) {
                    flow {
                        streamControl.collect { result ->
                            emit(result.getOrThrow())
                        }
                    }
                } else {
                    accountRepository.allAccounts
                }
            }
            val cash = account("acc-cash", "Cash", currency = Currency.EGP)
            val inc = income("inc-1", cash.id, Money(25_000L, Currency.EGP))
            val ob = openingBalance("ob-cash", cash.id, Money(100_000L, Currency.EGP))

            val viewModel = viewModel(cash.id)
            runCurrent()
            streamControl.emit(Result.success(listOf(cash)))
            transactionRepository.allTransactions.emit(listOf(inc))
            openingBalanceRepository.allOpeningBalances.emit(listOf(ob))
            runCurrent()
            assertEquals("1,250.00 EGP", viewModel.uiState.value.currentBalanceDisplay)
            assertEquals("+1,000.00 EGP", viewModel.uiState.value.openingBalanceSummary?.formattedAmount)

            streamControl.emit(Result.failure(IllegalStateException("accounts stream died")))
            runCurrent()
            assertEquals(AccountLedgerObservationError.Unexpected, viewModel.uiState.value.accountsObservationError)
            assertNull(viewModel.uiState.value.currentBalanceDisplay)
            assertNull(viewModel.uiState.value.openingBalanceSummary)

            viewModel.clearAccountsObservationError()
            assertNull(viewModel.uiState.value.accountsObservationError)
            assertNull(viewModel.uiState.value.currentBalanceDisplay)
            assertNull(viewModel.uiState.value.openingBalanceSummary)

            // Filter change & transaction emission trigger rebuildUiState() — balance must remain null & last validated entries preserved.
            viewModel.setTypeFilter(TransactionHistoryTypeFilter.ALL)
            val inc2 = income("inc-2", cash.id, Money(10_000L, Currency.EGP))
            transactionRepository.allTransactions.emit(listOf(inc, inc2))
            runCurrent()
            assertNull(viewModel.uiState.value.currentBalanceDisplay)
            assertNull(viewModel.uiState.value.openingBalanceSummary)
            assertEquals(listOf("tx_inc-1", "ob_ob-cash"), viewModel.uiState.value.entries.map { it.stableKey })

            // Selective retry restarts only accounts and keeps balance/summary null until accounts emits.
            viewModel.retry()
            runCurrent()
            assertEquals(2, accountRepository.observeAllCalls)
            assertEquals(1, transactionRepository.observeAllCalls)
            assertEquals(1, openingBalanceRepository.observeAllCalls)
            assertEquals(1, categoryRepository.observeAllCalls)
            assertNull(viewModel.uiState.value.currentBalanceDisplay)
            assertNull(viewModel.uiState.value.openingBalanceSummary)
            assertEquals(listOf("tx_inc-1", "ob_ob-cash"), viewModel.uiState.value.entries.map { it.stableKey })

            // Another healthy stream emission while accounts is pending retry still does not verify balance.
            val inc3 = income("inc-3", cash.id, Money(5_000L, Currency.EGP))
            transactionRepository.allTransactions.emit(listOf(inc, inc2, inc3))
            runCurrent()
            assertNull(viewModel.uiState.value.currentBalanceDisplay)
            assertNull(viewModel.uiState.value.openingBalanceSummary)
            assertEquals(listOf("tx_inc-1", "ob_ob-cash"), viewModel.uiState.value.entries.map { it.stableKey })

            accountRepository.allAccounts.emit(listOf(cash))
            runCurrent()
            assertEquals("1,400.00 EGP", viewModel.uiState.value.currentBalanceDisplay)
            assertEquals("+1,000.00 EGP", viewModel.uiState.value.openingBalanceSummary?.formattedAmount)
            assertEquals(
                listOf("tx_inc-1", "tx_inc-2", "tx_inc-3", "ob_ob-cash"),
                viewModel.uiState.value.entries.map { it.stableKey }
            )
        }

    @Test
    fun openingBalanceFailureAfterValidEmissionPreservesOpeningBalanceEntryWithoutVerifyingBalance() =
        runTest(dispatcher) {
            val streamControl = MutableSharedFlow<Result<List<OpeningBalance>>>(extraBufferCapacity = 4)
            openingBalanceRepository.allFlowFactory = { attempt ->
                if (attempt == 1) {
                    flow {
                        streamControl.collect { result ->
                            emit(result.getOrThrow())
                        }
                    }
                } else {
                    openingBalanceRepository.allOpeningBalances
                }
            }
            val cash = account("acc-cash", "Cash", currency = Currency.EGP)
            val inc = income("inc-1", cash.id, Money(25_000L, Currency.EGP))
            val ob1 = openingBalance("ob-1", cash.id, Money(100_000L, Currency.EGP))

            val viewModel = viewModel(cash.id)
            runCurrent()
            accountRepository.allAccounts.emit(listOf(cash))
            transactionRepository.allTransactions.emit(listOf(inc))
            streamControl.emit(Result.success(listOf(ob1)))
            runCurrent()

            assertEquals("1,250.00 EGP", viewModel.uiState.value.currentBalanceDisplay)
            assertEquals("+1,000.00 EGP", viewModel.uiState.value.openingBalanceSummary?.formattedAmount)
            assertEquals(listOf("tx_inc-1", "ob_ob-1"), viewModel.uiState.value.entries.map { it.stableKey })

            // Subsequent opening-balance stream failure preserves OpeningBalanceEntry, clears verified balance/summary.
            streamControl.emit(Result.failure(IllegalStateException("opening balance stream died")))
            runCurrent()

            val errored = viewModel.uiState.value
            assertEquals(AccountLedgerObservationError.Unexpected, errored.openingBalancesObservationError)
            assertNull(errored.currentBalanceDisplay)
            assertNull(errored.openingBalanceSummary)
            assertEquals(listOf("tx_inc-1", "ob_ob-1"), errored.entries.map { it.stableKey })

            // Dismissing error & toggling filters still keeps cached OpeningBalanceEntry and unverified balance.
            viewModel.clearOpeningBalancesObservationError()
            viewModel.setTypeFilter(TransactionHistoryTypeFilter.INCOME)
            assertEquals(listOf("tx_inc-1"), viewModel.uiState.value.entries.map { it.stableKey })
            assertNull(viewModel.uiState.value.currentBalanceDisplay)
            assertNull(viewModel.uiState.value.openingBalanceSummary)
            viewModel.setTypeFilter(TransactionHistoryTypeFilter.ALL)
            assertEquals(listOf("tx_inc-1", "ob_ob-1"), viewModel.uiState.value.entries.map { it.stableKey })
            assertNull(viewModel.uiState.value.currentBalanceDisplay)

            // Selective retry restarts only openingBalances; before emission, balance/summary stay null and validated entries stay intact.
            viewModel.retry()
            runCurrent()
            assertEquals(1, accountRepository.observeAllCalls)
            assertEquals(1, transactionRepository.observeAllCalls)
            assertEquals(2, openingBalanceRepository.observeAllCalls)
            assertEquals(1, categoryRepository.observeAllCalls)
            assertNull(viewModel.uiState.value.currentBalanceDisplay)
            assertNull(viewModel.uiState.value.openingBalanceSummary)
            assertEquals(listOf("tx_inc-1", "ob_ob-1"), viewModel.uiState.value.entries.map { it.stableKey })

            // Transactions continuing to emit while openingBalances is pending retry stays unverified until ob2 arrives.
            val inc2 = income("inc-2", cash.id, Money(15_000L, Currency.EGP))
            transactionRepository.allTransactions.emit(listOf(inc, inc2))
            runCurrent()
            assertNull(viewModel.uiState.value.currentBalanceDisplay)
            assertNull(viewModel.uiState.value.openingBalanceSummary)
            assertEquals(listOf("tx_inc-1", "ob_ob-1"), viewModel.uiState.value.entries.map { it.stableKey })

            val ob2 = openingBalance("ob-2", cash.id, Money(200_000L, Currency.EGP))
            openingBalanceRepository.allOpeningBalances.emit(listOf(ob2))
            runCurrent()

            val recovered = viewModel.uiState.value
            assertNull(recovered.openingBalancesObservationError)
            assertEquals("2,400.00 EGP", recovered.currentBalanceDisplay)
            assertEquals("+2,000.00 EGP", recovered.openingBalanceSummary?.formattedAmount)
            assertEquals(listOf("tx_inc-1", "tx_inc-2", "ob_ob-2"), recovered.entries.map { it.stableKey })
        }

    @Test
    fun categoriesStreamFailureAfterValidEmissionPreservesCachedTitlesAndSelectivelyRetries() =
        runTest(dispatcher) {
            val streamControl = MutableSharedFlow<Result<List<Category>>>(extraBufferCapacity = 4)
            categoryRepository.allFlowFactory = { attempt ->
                if (attempt == 1) {
                    flow {
                        streamControl.collect { result ->
                            emit(result.getOrThrow())
                        }
                    }
                } else {
                    categoryRepository.allCategories
                }
            }
            val cash = account("acc-cash", "Cash", currency = Currency.EGP)
            val exp = expense("exp-1", cash.id, Money(2_500L, Currency.EGP), categoryId = "cat-food")
            val food = category("cat-food", "Food")

            val viewModel = viewModel(cash.id)
            runCurrent()
            accountRepository.allAccounts.emit(listOf(cash))
            transactionRepository.allTransactions.emit(listOf(exp))
            openingBalanceRepository.allOpeningBalances.emit(emptyList())
            streamControl.emit(Result.success(listOf(food)))
            runCurrent()

            val initialItem = (viewModel.uiState.value.entries.single() as AccountLedgerEntryUiModel.TransactionEntry).item
            assertEquals(TransactionHistoryTitle.Resolved("Food"), initialItem.title)

            streamControl.emit(Result.failure(IllegalStateException("categories died")))
            runCurrent()

            val errored = viewModel.uiState.value
            assertEquals(AccountLedgerObservationError.Unexpected, errored.categoriesObservationError)
            assertEquals("-25.00 EGP", errored.currentBalanceDisplay)
            val cachedItem = (errored.entries.single() as AccountLedgerEntryUiModel.TransactionEntry).item
            assertEquals(TransactionHistoryTitle.Resolved("Food"), cachedItem.title)

            viewModel.retry()
            runCurrent()
            assertEquals(1, accountRepository.observeAllCalls)
            assertEquals(1, transactionRepository.observeAllCalls)
            assertEquals(1, openingBalanceRepository.observeAllCalls)
            assertEquals(2, categoryRepository.observeAllCalls)

            categoryRepository.allCategories.emit(listOf(category("cat-food", "Dining")))
            runCurrent()
            assertNull(viewModel.uiState.value.categoriesObservationError)
            val updatedItem = (viewModel.uiState.value.entries.single() as AccountLedgerEntryUiModel.TransactionEntry).item
            assertEquals(TransactionHistoryTitle.Resolved("Dining"), updatedItem.title)
        }

    @Test
    fun atomicValidationPreservesValidStateAcrossCalculationFailuresAndRecoversOnValidEmission() =
        runTest(dispatcher) {
            val cash = account("acc-cash", "Cash", currency = Currency.EGP)
            val validIncome = income("inc-1", cash.id, Money(50_000L, Currency.EGP))
            val obValid = openingBalance("ob-cash", cash.id, Money(10_000L, Currency.EGP))

            val viewModel = viewModel(cash.id)
            runCurrent()
            accountRepository.allAccounts.emit(listOf(cash))
            transactionRepository.allTransactions.emit(listOf(validIncome))
            openingBalanceRepository.allOpeningBalances.emit(listOf(obValid))
            runCurrent()

            val initialEntries = viewModel.uiState.value.entries
            assertEquals("600.00 EGP", viewModel.uiState.value.currentBalanceDisplay)
            assertEquals("+100.00 EGP", viewModel.uiState.value.openingBalanceSummary?.formattedAmount)
            assertEquals(listOf("tx_inc-1", "ob_ob-cash"), initialEntries.map { it.stableKey })

            // Subsequent MultipleOpeningBalancesException must preserve previous valid entries & not publish ob-new-1.
            val obNew1 = openingBalance("ob-new-1", cash.id, Money(99_000L, Currency.EGP))
            val obNew2 = openingBalance("ob-new-2", cash.id, Money(88_000L, Currency.EGP))
            openingBalanceRepository.allOpeningBalances.emit(listOf(obNew1, obNew2))
            runCurrent()

            val multiObState = viewModel.uiState.value
            assertTrue(multiObState.hasObservedTransactions)
            assertEquals(initialEntries, multiObState.entries)
            assertNull(multiObState.currentBalanceDisplay)
            assertNull(multiObState.openingBalanceSummary)
            assertEquals(AccountLedgerObservationError.CalculationFailed, multiObState.observationError)

            // Retry after CalculationFailed rebuilds without restarting healthy streams.
            viewModel.retry()
            runCurrent()
            assertEquals(1, accountRepository.observeAllCalls)
            assertEquals(1, transactionRepository.observeAllCalls)
            assertEquals(1, openingBalanceRepository.observeAllCalls)
            assertEquals(1, categoryRepository.observeAllCalls)
            assertEquals(initialEntries, viewModel.uiState.value.entries)
            assertEquals(AccountLedgerObservationError.CalculationFailed, viewModel.uiState.value.observationError)

            // Even after dismissing the error banner, retry still re-validates cached state without restarting streams.
            viewModel.clearObservationError()
            assertNull(viewModel.uiState.value.observationError)
            viewModel.retry()
            runCurrent()
            assertEquals(1, accountRepository.observeAllCalls)
            assertEquals(1, transactionRepository.observeAllCalls)
            assertEquals(1, openingBalanceRepository.observeAllCalls)
            assertEquals(AccountLedgerObservationError.CalculationFailed, viewModel.uiState.value.observationError)

            // Metadata collectors remain active during CalculationFailed.
            categoryRepository.allCategories.emit(listOf(category("cat-salary", "Salary", CategoryType.INCOME)))
            runCurrent()
            assertTrue(viewModel.uiState.value.hasObservedCategories)
            assertEquals(AccountLedgerObservationError.CalculationFailed, viewModel.uiState.value.observationError)

            // CurrencyMismatchException also preserves last valid entries and surfaces CalculationFailed.
            openingBalanceRepository.allOpeningBalances.emit(listOf(obValid))
            val mismatchedExpense = expense(
                id = "exp-usd-mismatch",
                accountId = cash.id,
                amount = Money(1_000L, Currency.USD)
            )
            transactionRepository.allTransactions.emit(listOf(validIncome, mismatchedExpense))
            runCurrent()

            val mismatchState = viewModel.uiState.value
            assertEquals(initialEntries, mismatchState.entries)
            assertFalse(mismatchState.entries.any { it.stableKey == "tx_exp-usd-mismatch" })
            assertNull(mismatchState.currentBalanceDisplay)
            assertNull(mismatchState.openingBalanceSummary)
            assertEquals(AccountLedgerObservationError.CalculationFailed, mismatchState.observationError)

            // Subsequent valid emission atomically replaces prior state and clears CalculationFailed.
            val newValidOb = openingBalance("ob-cash-2", cash.id, Money(20_000L, Currency.EGP))
            val newValidIncome = income(
                id = "inc-2",
                destinationAccountId = cash.id,
                amount = Money(30_000L, Currency.EGP),
                categoryId = "cat-salary"
            )
            openingBalanceRepository.allOpeningBalances.emit(listOf(newValidOb))
            transactionRepository.allTransactions.emit(listOf(newValidIncome))
            runCurrent()

            val recovered = viewModel.uiState.value
            assertNull(recovered.observationError)
            assertEquals("500.00 EGP", recovered.currentBalanceDisplay)
            assertEquals("+200.00 EGP", recovered.openingBalanceSummary?.formattedAmount)
            assertEquals(listOf("tx_inc-2", "ob_ob-cash-2"), recovered.entries.map { it.stableKey })
            val resolvedItem = (recovered.entries[0] as AccountLedgerEntryUiModel.TransactionEntry).item
            assertEquals(TransactionHistoryTitle.Resolved("Salary"), resolvedItem.title)
        }

    @Test
    fun duplicateOpeningBalancesBeforeFirstTransactionsAreNotPublishedAndTriggerCalculationFailedOnCompletion() =
        runTest(dispatcher) {
            val cash = account("acc-cash", "Cash", currency = Currency.EGP)
            val viewModel = viewModel(cash.id)
            runCurrent()

            accountRepository.allAccounts.emit(listOf(cash))
            val obDup1 = openingBalance("ob-dup-1", cash.id, Money(10_000L, Currency.EGP))
            val obDup2 = openingBalance("ob-dup-2", cash.id, Money(20_000L, Currency.EGP))
            openingBalanceRepository.allOpeningBalances.emit(listOf(obDup1, obDup2))
            runCurrent()

            // Duplicate opening balances arriving before transactions must NEVER be published as entries or summary.
            val beforeTx = viewModel.uiState.value
            assertTrue(beforeTx.isLoading)
            assertTrue(beforeTx.entries.isEmpty())
            assertNull(beforeTx.openingBalanceSummary)
            assertNull(beforeTx.currentBalanceDisplay)
            assertNull(beforeTx.observationError)

            // First complete candidate triggers MultipleOpeningBalancesException without publishing obDup1.
            val inc = income("inc-1", cash.id, Money(50_000L, Currency.EGP))
            transactionRepository.allTransactions.emit(listOf(inc))
            runCurrent()

            val afterTx = viewModel.uiState.value
            assertFalse(afterTx.isLoading)
            assertFalse(afterTx.hasObservedTransactions)
            assertTrue(afterTx.entries.isEmpty())
            assertNull(afterTx.openingBalanceSummary)
            assertNull(afterTx.currentBalanceDisplay)
            assertEquals(AccountLedgerObservationError.CalculationFailed, afterTx.observationError)

            // Valid candidate commits atomically; subsequent duplicate opening balances preserve valid state.
            val obValid = openingBalance("ob-valid", cash.id, Money(10_000L, Currency.EGP))
            openingBalanceRepository.allOpeningBalances.emit(listOf(obValid))
            runCurrent()

            val validState = viewModel.uiState.value
            assertTrue(validState.hasObservedTransactions)
            assertNull(validState.observationError)
            assertEquals("600.00 EGP", validState.currentBalanceDisplay)
            assertEquals("+100.00 EGP", validState.openingBalanceSummary?.formattedAmount)
            assertEquals(listOf("tx_inc-1", "ob_ob-valid"), validState.entries.map { it.stableKey })

            openingBalanceRepository.allOpeningBalances.emit(listOf(obDup1, obDup2))
            runCurrent()

            val rejectedState = viewModel.uiState.value
            assertEquals(AccountLedgerObservationError.CalculationFailed, rejectedState.observationError)
            assertEquals(listOf("tx_inc-1", "ob_ob-valid"), rejectedState.entries.map { it.stableKey })
            assertNull(rejectedState.openingBalanceSummary)
            assertNull(rejectedState.currentBalanceDisplay)
        }

    @Test
    fun crossStreamFailuresDoNotBypassCalculationValidationOrCommitInvalidRawSnapshots() =
        runTest(dispatcher) {
            val cash = account("acc-cash", "Cash", currency = Currency.EGP)
            val validInc = income("inc-1", cash.id, Money(50_000L, Currency.EGP))
            val mismatchExp = expense("exp-usd-mismatch", cash.id, Money(1_000L, Currency.USD))
            val obValid = openingBalance("ob-valid", cash.id, Money(10_000L, Currency.EGP))

            // 1. Initial CurrencyMismatchException is NOT bypassed when openingBalances fails immediately.
            openingBalanceRepository.allFlowFactory = { attempt ->
                if (attempt == 1) flow { throw IllegalStateException("ob failed initially") }
                else openingBalanceRepository.allOpeningBalances
            }
            val initialMismatchVm = viewModel(cash.id)
            runCurrent()
            accountRepository.allAccounts.emit(listOf(cash))
            transactionRepository.allTransactions.emit(listOf(validInc, mismatchExp))
            runCurrent()

            assertFalse(initialMismatchVm.uiState.value.hasObservedTransactions)
            assertTrue(initialMismatchVm.uiState.value.entries.isEmpty())
            assertNull(initialMismatchVm.uiState.value.currentBalanceDisplay)
            assertEquals(AccountLedgerObservationError.CalculationFailed, initialMismatchVm.uiState.value.observationError)
            assertEquals(
                AccountLedgerObservationError.Unexpected,
                initialMismatchVm.uiState.value.openingBalancesObservationError
            )

            // 2. Valid state -> CurrencyMismatchException -> openingBalances dies -> invalid raw emission does NOT become validated.
            openingBalanceRepository.observeAllCalls = 0
            transactionRepository.observeAllCalls = 0
            val obControl = MutableSharedFlow<Result<List<OpeningBalance>>>(extraBufferCapacity = 4)
            val txControl = MutableSharedFlow<Result<List<Transaction>>>(extraBufferCapacity = 4)
            openingBalanceRepository.allFlowFactory = { attempt ->
                if (attempt == 1) flow { obControl.collect { emit(it.getOrThrow()) } }
                else openingBalanceRepository.allOpeningBalances
            }
            transactionRepository.allFlowFactory = { attempt ->
                if (attempt == 1) flow { txControl.collect { emit(it.getOrThrow()) } }
                else transactionRepository.allTransactions
            }

            val vm = viewModel(cash.id)
            runCurrent()
            accountRepository.allAccounts.emit(listOf(cash))
            txControl.emit(Result.success(listOf(validInc)))
            obControl.emit(Result.success(listOf(obValid)))
            runCurrent()
            assertEquals("600.00 EGP", vm.uiState.value.currentBalanceDisplay)
            assertEquals(listOf("tx_inc-1", "ob_ob-valid"), vm.uiState.value.entries.map { it.stableKey })

            // Emit invalid currency-mismatched expense -> CalculationFailed, preserves [tx_inc-1, ob_ob-valid].
            txControl.emit(Result.success(listOf(validInc, mismatchExp)))
            runCurrent()
            assertEquals(AccountLedgerObservationError.CalculationFailed, vm.uiState.value.observationError)
            assertEquals(listOf("tx_inc-1", "ob_ob-valid"), vm.uiState.value.entries.map { it.stableKey })

            // Now openingBalances stream fails -> mismatchExp MUST still NOT leak into entries or lastValidatedSnapshot.
            obControl.emit(Result.failure(IllegalStateException("ob stream died")))
            runCurrent()
            assertEquals(
                AccountLedgerObservationError.Unexpected,
                vm.uiState.value.openingBalancesObservationError
            )
            assertEquals(listOf("tx_inc-1", "ob_ob-valid"), vm.uiState.value.entries.map { it.stableKey })
            assertNull(vm.uiState.value.currentBalanceDisplay)
            assertNull(vm.uiState.value.currentBalance)
            assertNull(vm.uiState.value.openingBalanceSummary)

            // Retry restarts ONLY openingBalances (not transactions) and keeps last validated snapshot while pending.
            val txCallsBeforeRetry = transactionRepository.observeAllCalls
            val obCallsBeforeRetry = openingBalanceRepository.observeAllCalls
            vm.retry()
            runCurrent()
            assertEquals(txCallsBeforeRetry, transactionRepository.observeAllCalls)
            assertEquals(obCallsBeforeRetry + 1, openingBalanceRepository.observeAllCalls)
            assertEquals(listOf("tx_inc-1", "ob_ob-valid"), vm.uiState.value.entries.map { it.stableKey })
            assertNull(vm.uiState.value.currentBalanceDisplay)
            assertNull(vm.uiState.value.currentBalance)

            // Once openingBalances emits, complete candidate re-triggers CalculationFailed on mismatchExp!
            openingBalanceRepository.allOpeningBalances.emit(listOf(obValid))
            runCurrent()
            assertEquals(AccountLedgerObservationError.CalculationFailed, vm.uiState.value.observationError)
            assertEquals(listOf("tx_inc-1", "ob_ob-valid"), vm.uiState.value.entries.map { it.stableKey })
            assertNull(vm.uiState.value.currentBalanceDisplay)
            assertNull(vm.uiState.value.currentBalance)

            // Valid candidate recovery updates all state atomically.
            val inc2 = income("inc-2", cash.id, Money(20_000L, Currency.EGP))
            txControl.emit(Result.success(listOf(validInc, inc2)))
            runCurrent()
            assertNull(vm.uiState.value.observationError)
            assertEquals("800.00 EGP", vm.uiState.value.currentBalanceDisplay)
            assertEquals(MoneyUiModel(80_000L, Currency.EGP), vm.uiState.value.currentBalance)
            assertEquals(listOf("tx_inc-1", "tx_inc-2", "ob_ob-valid"), vm.uiState.value.entries.map { it.stableKey })

            // 3. Duplicate opening balances followed by transactions failure must NOT publish ob-dup-1.
            val obDup1 = openingBalance("ob-dup-1", cash.id, Money(90_000L, Currency.EGP))
            val obDup2 = openingBalance("ob-dup-2", cash.id, Money(91_000L, Currency.EGP))
            openingBalanceRepository.allOpeningBalances.emit(listOf(obDup1, obDup2))
            runCurrent()
            assertEquals(AccountLedgerObservationError.CalculationFailed, vm.uiState.value.observationError)
            assertEquals(listOf("tx_inc-1", "tx_inc-2", "ob_ob-valid"), vm.uiState.value.entries.map { it.stableKey })

            txControl.emit(Result.failure(IllegalStateException("tx stream died")))
            runCurrent()
            assertEquals(AccountLedgerObservationError.Unexpected, vm.uiState.value.observationError)
            assertEquals(listOf("tx_inc-1", "tx_inc-2", "ob_ob-valid"), vm.uiState.value.entries.map { it.stableKey })
            assertNull(vm.uiState.value.openingBalanceSummary)
            assertNull(vm.uiState.value.currentBalanceDisplay)
            assertNull(vm.uiState.value.currentBalance)
        }

    @Test
    fun finiteFlowsCompletingWithValidDataRemainVerifiedAcrossFiltersOtherEmissionsAndRetry() =
        runTest(dispatcher) {
            val cash = account("acc-cash", "Cash", currency = Currency.EGP)
            val ob = openingBalance("ob-cash", cash.id, Money(100_000L, Currency.EGP))
            val food = category("cat-food", "Food")
            val inc1 = income("inc-1", cash.id, Money(50_000L, Currency.EGP))
            val exp1 = expense("exp-1", cash.id, Money(20_000L, Currency.EGP), categoryId = food.id)

            accountRepository.allFlowFactory = { flowOf(listOf(cash)) }
            openingBalanceRepository.allFlowFactory = { flowOf(listOf(ob)) }
            categoryRepository.allFlowFactory = { flowOf(listOf(food)) }
            transactionRepository.allFlowFactory = { attempt ->
                if (attempt == 1) flowOf(listOf(inc1, exp1))
                else transactionRepository.allTransactions
            }

            // All 4 finite flows complete normally with valid data -> verified balance, no errors, no-op retry.
            val allFiniteVm = viewModel(cash.id)
            runCurrent()

            val allFiniteState = allFiniteVm.uiState.value
            assertFalse(allFiniteState.isLoading)
            assertTrue(allFiniteState.hasObservedAccounts)
            assertTrue(allFiniteState.hasObservedTransactions)
            assertTrue(allFiniteState.hasObservedOpeningBalances)
            assertTrue(allFiniteState.hasObservedCategories)
            assertNull(allFiniteState.observationError)
            assertNull(allFiniteState.accountsObservationError)
            assertNull(allFiniteState.openingBalancesObservationError)
            assertNull(allFiniteState.categoriesObservationError)
            assertEquals("1,300.00 EGP", allFiniteState.currentBalanceDisplay)
            assertEquals(MoneyUiModel(130_000L, Currency.EGP), allFiniteState.currentBalance)
            assertEquals("+1,000.00 EGP", allFiniteState.openingBalanceSummary?.formattedAmount)
            assertEquals(listOf("tx_exp-1", "tx_inc-1", "ob_ob-cash"), allFiniteState.entries.map { it.stableKey })

            // Filter changes after normal completion preserve verified balance and opening balance summary.
            allFiniteVm.setTypeFilter(TransactionHistoryTypeFilter.EXPENSES)
            assertEquals("1,300.00 EGP", allFiniteVm.uiState.value.currentBalanceDisplay)
            assertEquals(MoneyUiModel(130_000L, Currency.EGP), allFiniteVm.uiState.value.currentBalance)
            assertEquals("+1,000.00 EGP", allFiniteVm.uiState.value.openingBalanceSummary?.formattedAmount)
            assertEquals(listOf("tx_exp-1"), allFiniteVm.uiState.value.entries.map { it.stableKey })
            allFiniteVm.setTypeFilter(TransactionHistoryTypeFilter.ALL)
            assertEquals("1,300.00 EGP", allFiniteVm.uiState.value.currentBalanceDisplay)
            assertEquals(MoneyUiModel(130_000L, Currency.EGP), allFiniteVm.uiState.value.currentBalance)

            // Retry does NOT restart normally completed flows that supplied valid data.
            allFiniteVm.retry()
            runCurrent()
            assertEquals(1, accountRepository.observeAllCalls)
            assertEquals(1, transactionRepository.observeAllCalls)
            assertEquals(1, openingBalanceRepository.observeAllCalls)
            assertEquals(1, categoryRepository.observeAllCalls)
            assertEquals("1,300.00 EGP", allFiniteVm.uiState.value.currentBalanceDisplay)
            assertEquals(MoneyUiModel(130_000L, Currency.EGP), allFiniteVm.uiState.value.currentBalance)

            // Active transactions stream emitting after finite accounts/openingBalances/categories completed keeps balance accurate.
            transactionRepository.allFlowFactory = null
            val activeTxVm = viewModel(cash.id)
            runCurrent()
            transactionRepository.allTransactions.emit(listOf(inc1))
            runCurrent()
            assertEquals("1,500.00 EGP", activeTxVm.uiState.value.currentBalanceDisplay)
            assertEquals(MoneyUiModel(150_000L, Currency.EGP), activeTxVm.uiState.value.currentBalance)

            transactionRepository.allTransactions.emit(listOf(inc1, exp1))
            runCurrent()
            assertEquals("1,300.00 EGP", activeTxVm.uiState.value.currentBalanceDisplay)
            assertEquals(MoneyUiModel(130_000L, Currency.EGP), activeTxVm.uiState.value.currentBalance)
        }

    @Test
    fun finiteFlowsCompletingWithoutEmittingStopLoadingWithoutFabricatingDataAndRetryRestartsOnlyEmptyOrFailedStreams() =
        runTest(dispatcher) {
            val cash = account("acc-cash", "Cash", currency = Currency.EGP)
            val ob = openingBalance("ob-cash", cash.id, Money(100_000L, Currency.EGP))
            val inc = income("inc-1", cash.id, Money(25_000L, Currency.EGP))

            // 1. Accounts completes normally with data; transactions and openingBalances complete empty without emitting.
            accountRepository.allFlowFactory = { flowOf(listOf(cash)) }
            transactionRepository.allFlowFactory = { attempt ->
                if (attempt == 1) emptyFlow() else transactionRepository.allTransactions
            }
            openingBalanceRepository.allFlowFactory = { attempt ->
                if (attempt == 1) emptyFlow() else openingBalanceRepository.allOpeningBalances
            }
            categoryRepository.allFlowFactory = { emptyFlow() }

            val vm = viewModel(cash.id)
            runCurrent()

            val emptyCompleted = vm.uiState.value
            assertFalse(emptyCompleted.isLoading)
            assertTrue(emptyCompleted.hasObservedAccounts)
            assertFalse(emptyCompleted.hasObservedTransactions)
            assertFalse(emptyCompleted.hasObservedOpeningBalances)
            assertFalse(emptyCompleted.hasObservedCategories)
            assertNull(emptyCompleted.observationError)
            assertNull(emptyCompleted.accountsObservationError)
            assertNull(emptyCompleted.openingBalancesObservationError)
            assertNull(emptyCompleted.categoriesObservationError)
            assertNull(emptyCompleted.currentBalanceDisplay)
            assertNull(emptyCompleted.currentBalance)
            assertNull(emptyCompleted.openingBalanceSummary)
            assertTrue(emptyCompleted.entries.isEmpty())

            // Retry leaves completed-with-data accounts untouched, while restarting empty-completed streams.
            vm.retry()
            runCurrent()
            assertEquals(1, accountRepository.observeAllCalls)
            assertEquals(2, transactionRepository.observeAllCalls)
            assertEquals(2, openingBalanceRepository.observeAllCalls)
            assertEquals(2, categoryRepository.observeAllCalls)

            transactionRepository.allTransactions.emit(listOf(inc))
            openingBalanceRepository.allOpeningBalances.emit(listOf(ob))
            runCurrent()
            assertEquals("1,250.00 EGP", vm.uiState.value.currentBalanceDisplay)
            assertEquals(MoneyUiModel(125_000L, Currency.EGP), vm.uiState.value.currentBalance)
            assertEquals("+1,000.00 EGP", vm.uiState.value.openingBalanceSummary?.formattedAmount)

            // 2. Accounts itself completing empty stops loading without marking account missing or throwing error.
            accountRepository.allFlowFactory = { emptyFlow() }
            transactionRepository.allFlowFactory = { emptyFlow() }
            val emptyAccountsVm = viewModel(cash.id)
            runCurrent()

            assertFalse(emptyAccountsVm.uiState.value.isLoading)
            assertFalse(emptyAccountsVm.uiState.value.isAccountMissing)
            assertFalse(emptyAccountsVm.uiState.value.hasObservedAccounts)
            assertNull(emptyAccountsVm.uiState.value.accountsObservationError)
            assertNull(emptyAccountsVm.uiState.value.observationError)
            assertNull(emptyAccountsVm.uiState.value.currentBalanceDisplay)
            assertNull(emptyAccountsVm.uiState.value.currentBalance)
        }

    private fun viewModel(accountId: String) = AccountLedgerViewModel(
        savedStateHandle = SavedStateHandle(mapOf(AccountLedgerViewModel.ACCOUNT_ID_ARG to accountId)),
        observeAllAccountsUseCase = ObserveAllAccountsUseCase(accountRepository),
        observeAllTransactionsUseCase = ObserveAllTransactionsUseCase(transactionRepository),
        observeAllOpeningBalancesUseCase = ObserveAllOpeningBalancesUseCase(openingBalanceRepository),
        observeAllCategoriesUseCase = ObserveAllCategoriesUseCase(categoryRepository),
        calculateAccountBalancesUseCase = CalculateAccountBalancesUseCase(),
        voidTransactionUseCase = VoidTransactionUseCase(transactionRepository)
    ).also { viewModelStore.put("ledger-$accountId-${System.identityHashCode(it)}", it) }

    private fun account(
        id: String,
        name: String = id,
        type: AccountType = AccountType.CASH,
        currency: Currency = Currency.EGP,
        archivedAt: Instant? = null
    ) = Account(
        id = id,
        name = name,
        type = type,
        currency = currency,
        createdAt = timestamp,
        updatedAt = archivedAt ?: timestamp,
        archivedAt = archivedAt
    )

    private fun category(
        id: String,
        name: String = id,
        type: CategoryType = CategoryType.EXPENSE,
        archivedAt: Instant? = null
    ) = Category(
        id = id,
        name = name,
        type = type,
        createdAt = timestamp,
        updatedAt = archivedAt ?: timestamp,
        archivedAt = archivedAt
    )

    private fun openingBalance(
        id: String,
        accountId: String,
        amount: Money,
        effectiveAt: Instant = timestamp.minusSeconds(60)
    ) = OpeningBalance(
        id = id,
        accountId = accountId,
        amount = amount,
        effectiveAt = effectiveAt,
        createdAt = effectiveAt
    )

    private fun income(
        id: String,
        destinationAccountId: String,
        amount: Money = Money(10_000L, Currency.EGP),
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
        accountId: String,
        amount: Money = Money(2_500L, Currency.EGP),
        categoryId: String = "cat-food",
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
        amount: Money = Money(5_000L, Currency.EGP),
        voidedAt: Instant? = null
    ) = TransferTransaction(
        id = id,
        occurredAt = timestamp,
        createdAt = timestamp,
        voidedAt = voidedAt,
        sourceAccountId = sourceId,
        destinationAccountId = destinationId,
        sentAmount = amount,
        receivedAmount = amount
    )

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

    private class FakeTransactionRepository : TransactionRepository {
        val allTransactions = MutableSharedFlow<List<Transaction>>(extraBufferCapacity = 4)
        var allFlowFactory: ((Int) -> Flow<List<Transaction>>)? = null
        var allFlow: Flow<List<Transaction>> = allTransactions
        var observeAllCalls = 0
        var voidGate: CompletableDeferred<Unit>? = null
        var voidFailure: Exception? = null
        var voidedId: String? = null
        var voidCalls = 0

        override fun observeAll(): Flow<List<Transaction>> {
            observeAllCalls++
            allFlowFactory?.let { return it(observeAllCalls) }
            return allFlow
        }

        override fun observeForAccount(accountId: String): Flow<List<Transaction>> = emptyFlow()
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

    private class FakeOpeningBalanceRepository : OpeningBalanceRepository {
        val allOpeningBalances = MutableSharedFlow<List<OpeningBalance>>(extraBufferCapacity = 4)
        var allFlowFactory: ((Int) -> Flow<List<OpeningBalance>>)? = null
        var allFlow: Flow<List<OpeningBalance>> = allOpeningBalances
        var observeAllCalls = 0

        override fun observeAll(): Flow<List<OpeningBalance>> {
            observeAllCalls++
            allFlowFactory?.let { return it(observeAllCalls) }
            return allFlow
        }

        override suspend fun getById(id: String): OpeningBalance? = null
        override suspend fun getByAccountId(accountId: String): OpeningBalance? = null
        override suspend fun create(openingBalance: OpeningBalance) = Unit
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
        val timestamp: Instant = Instant.parse("2026-12-20T10:00:00Z")
    }
}
