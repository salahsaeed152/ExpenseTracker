package com.ward.expensetracker.feature.home.presentation.viewmodel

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
import com.ward.expensetracker.domain.usecase.ObserveAccountBalancesUseCase
import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceRepository
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveAllAccountsUseCase
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.categories.domain.repository.CategoryRepository
import com.ward.expensetracker.feature.categories.domain.usecase.ObserveAllCategoriesUseCase
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import com.ward.expensetracker.feature.transactions.domain.usecase.ObserveAllTransactionsUseCase
import com.ward.expensetracker.feature.transactions.presentation.model.MoneyUiModel
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private lateinit var dispatcher: TestDispatcher
    private lateinit var accountRepository: FakeAccountRepository
    private lateinit var transactionRepository: FakeTransactionRepository
    private lateinit var categoryRepository: FakeCategoryRepository
    private lateinit var openingBalanceRepository: FakeOpeningBalanceRepository

    @Before
    fun setUp() {
        dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        accountRepository = FakeAccountRepository()
        transactionRepository = FakeTransactionRepository()
        categoryRepository = FakeCategoryRepository()
        openingBalanceRepository = FakeOpeningBalanceRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun startsLoadingUntilCoreStreamsEmitEmptyState() = runTest(dispatcher) {
        val viewModel = createViewModel()
        assertTrue(viewModel.uiState.value.isLoading)
        assertFalse(viewModel.uiState.value.hasObservedAccounts)
        assertFalse(viewModel.uiState.value.hasObservedTransactions)

        runCurrent()
        accountRepository.allAccounts.emit(emptyList())
        runCurrent()
        assertTrue(viewModel.uiState.value.isLoading)
        assertTrue(viewModel.uiState.value.hasObservedAccounts)

        transactionRepository.allTransactions.emit(emptyList())
        runCurrent()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertTrue(state.hasObservedAccounts)
        assertTrue(state.hasObservedTransactions)
        assertTrue(state.activeAccounts.isEmpty())
        assertTrue(state.recentTransactions.isEmpty())
        assertNull(state.observationError)
        assertFalse(state.categoryLookupUnavailable)
    }

    @Test
    fun filtersArchivedAccountsFromOverviewButResolvesNamesOnTransactions() = runTest(dispatcher) {
        val viewModel = createViewModel()
        runCurrent()

        val activeAccount = account(id = "cash", name = "Cash", archivedAt = null)
        val archivedAccount = account(
            id = "old-bank",
            name = "Old Bank",
            archivedAt = Instant.parse("2026-01-05T10:00:00Z")
        )
        val tx = income(
            id = "tx-1",
            destinationAccountId = archivedAccount.id,
            minorUnits = 125_050L,
            categoryId = null
        )

        accountRepository.allAccounts.emit(listOf(activeAccount, archivedAccount))
        transactionRepository.allTransactions.emit(listOf(tx))
        categoryRepository.activeCategories.emit(emptyList())
        runCurrent()

        val state = viewModel.uiState.value
        assertEquals(listOf("cash"), state.activeAccounts.map { it.id })
        val item = state.recentTransactions.single()
        assertEquals(HomeTransactionTitle.IncomeDefault, item.title)
        assertEquals(HomeTransactionAccountLabel.Single("Old Bank"), item.accountLabel)
        assertEquals("+1,250.50 EGP", item.amountDisplay)
        assertEquals(MoneyUiModel(125_050L, Currency.EGP), item.primaryMoney)
        assertEquals("+", item.primaryPrefix)
        assertNull(item.secondaryMoney)
    }

    @Test
    fun excludesVoidedTransactionsAndFeesLinkedToVoidedTransfersAndLimitsToFive() = runTest(dispatcher) {
        val viewModel = createViewModel()
        runCurrent()

        val cash = account(id = "cash", name = "Cash")
        val bank = account(id = "bank", name = "Bank", currency = Currency.USD)
        val food = category(id = "food", name = "Food", type = CategoryType.EXPENSE)
        val salary = category(id = "salary", name = "Salary", type = CategoryType.INCOME)

        val voidedTransfer = transfer(
            id = "t-void",
            sourceAccountId = "cash",
            destinationAccountId = "bank",
            sent = Money(10_000, Currency.EGP),
            received = Money(200, Currency.USD),
            voidedAt = Instant.parse("2026-01-10T10:00:00Z")
        )
        val linkedFeeOfVoidedTransfer = expense(
            id = "fee-void",
            sourceAccountId = "cash",
            categoryId = "food",
            minorUnits = 500,
            transferFeeForId = "t-void"
        )
        val voidedExpense = expense(
            id = "exp-void",
            sourceAccountId = "cash",
            categoryId = "food",
            minorUnits = 100,
            voidedAt = Instant.parse("2026-01-10T11:00:00Z")
        )
        val validItems = (1..6).map { index ->
            if (index == 1) {
                income(
                    id = "tx-$index",
                    destinationAccountId = "cash",
                    minorUnits = 5_000,
                    categoryId = "salary"
                )
            } else {
                expense(
                    id = "tx-$index",
                    sourceAccountId = "cash",
                    categoryId = "food",
                    minorUnits = index * 100L
                )
            }
        }

        accountRepository.allAccounts.emit(listOf(cash, bank))
        categoryRepository.activeCategories.emit(listOf(food, salary))
        transactionRepository.allTransactions.emit(
            listOf(voidedTransfer, linkedFeeOfVoidedTransfer, voidedExpense) + validItems
        )
        runCurrent()

        val recent = viewModel.uiState.value.recentTransactions
        assertEquals(HomeViewModel.MAX_RECENT_TRANSACTIONS, recent.size)
        assertEquals(listOf("tx-1", "tx-2", "tx-3", "tx-4", "tx-5"), recent.map { it.id })
        assertEquals(HomeTransactionTitle.Resolved("Salary"), recent.first().title)
        assertEquals(HomeTransactionTitle.Resolved("Food"), recent[1].title)
    }

    @Test
    fun resolvesCrossCurrencyTransferAndTransferFeeAndUnavailableCategory() = runTest(dispatcher) {
        val viewModel = createViewModel()
        runCurrent()

        val egp = account(id = "egp", name = "EGP Wallet", currency = Currency.EGP)
        val usd = account(id = "usd", name = "USD Card", currency = Currency.USD)

        val crossCurrency = transfer(
            id = "tr-1",
            sourceAccountId = "usd",
            destinationAccountId = "egp",
            sent = Money(10_000, Currency.USD),
            received = Money(500_000, Currency.EGP)
        )
        val activeFee = expense(
            id = "fee-1",
            sourceAccountId = "usd",
            categoryId = "fees",
            currency = Currency.USD,
            minorUnits = 250,
            transferFeeForId = "tr-1"
        )
        val missingCategoryExpense = expense(
            id = "exp-missing",
            sourceAccountId = "egp",
            categoryId = "archived-cat",
            minorUnits = 1_000,
            note = "  Coffee  "
        )

        accountRepository.allAccounts.emit(listOf(egp, usd))
        categoryRepository.activeCategories.emit(emptyList())
        transactionRepository.allTransactions.emit(listOf(crossCurrency, activeFee, missingCategoryExpense))
        runCurrent()

        val recent = viewModel.uiState.value.recentTransactions
        assertEquals(3, recent.size)

        val trItem = recent[0]
        assertEquals(HomeTransactionType.TRANSFER, trItem.type)
        assertEquals(HomeTransactionTitle.TransferDefault, trItem.title)
        assertEquals(
            HomeTransactionAccountLabel.Transfer(
                sourceAccountName = "USD Card",
                destinationAccountName = "EGP Wallet"
            ),
            trItem.accountLabel
        )
        assertEquals("100.00 USD", trItem.amountDisplay)
        assertEquals("5,000.00 EGP", trItem.secondaryAmountDisplay)
        assertEquals(MoneyUiModel(10_000L, Currency.USD), trItem.primaryMoney)
        assertEquals("", trItem.primaryPrefix)
        assertEquals(MoneyUiModel(500_000L, Currency.EGP), trItem.secondaryMoney)

        val feeItem = recent[1]
        assertEquals(HomeTransactionTitle.TransferFee, feeItem.title)
        assertEquals("-2.50 USD", feeItem.amountDisplay)
        assertEquals(MoneyUiModel(250L, Currency.USD), feeItem.primaryMoney)
        assertEquals("-", feeItem.primaryPrefix)
        assertNull(feeItem.secondaryMoney)

        val missingCatItem = recent[2]
        assertEquals(HomeTransactionTitle.UnavailableCategory, missingCatItem.title)
        assertEquals("Coffee", missingCatItem.note)
        assertEquals("archived-cat", missingCatItem.categoryId)
        assertEquals(MoneyUiModel(1_000L, Currency.EGP), missingCatItem.primaryMoney)
        assertEquals("-", missingCatItem.primaryPrefix)
        assertNull(missingCatItem.secondaryMoney)
    }

    @Test
    fun propagatesCategoryIdOnIncomeAndExpenseWithoutChangingResolvedTitle() = runTest(dispatcher) {
        val viewModel = createViewModel()
        runCurrent()

        val cash = account(id = "cash", name = "Cash")
        val starterFood = category(id = "seed-expense-food", name = "Food & Dining", type = CategoryType.EXPENSE)
        val customSalary = category(id = "custom-sal", name = "Consulting", type = CategoryType.INCOME)

        val exp = expense(id = "exp-1", sourceAccountId = "cash", categoryId = starterFood.id, minorUnits = 5_000)
        val inc = income(id = "inc-1", destinationAccountId = "cash", categoryId = customSalary.id, minorUnits = 20_000)
        val tr = transfer(
            id = "tr-1",
            sourceAccountId = "cash",
            destinationAccountId = "cash-2",
            sent = Money(1_000, Currency.EGP),
            received = Money(1_000, Currency.EGP)
        )

        accountRepository.allAccounts.emit(listOf(cash))
        categoryRepository.activeCategories.emit(listOf(starterFood, customSalary))
        transactionRepository.allTransactions.emit(listOf(exp, inc, tr))
        runCurrent()

        val recent = viewModel.uiState.value.recentTransactions
        assertEquals(HomeTransactionTitle.Resolved("Food & Dining"), recent[0].title)
        assertEquals("seed-expense-food", recent[0].categoryId)
        assertEquals(MoneyUiModel(5_000L, Currency.EGP), recent[0].primaryMoney)
        assertEquals("-", recent[0].primaryPrefix)
        assertNull(recent[0].secondaryMoney)

        assertEquals(HomeTransactionTitle.Resolved("Consulting"), recent[1].title)
        assertEquals("custom-sal", recent[1].categoryId)
        assertEquals(MoneyUiModel(20_000L, Currency.EGP), recent[1].primaryMoney)
        assertEquals("+", recent[1].primaryPrefix)
        assertNull(recent[1].secondaryMoney)

        assertEquals(HomeTransactionTitle.TransferDefault, recent[2].title)
        assertNull(recent[2].categoryId)
        assertEquals(MoneyUiModel(1_000L, Currency.EGP), recent[2].primaryMoney)
        assertEquals("", recent[2].primaryPrefix)
        assertNull(recent[2].secondaryMoney)
    }

    @Test
    fun reportsCoreErrorsAndRecoversOnRetryAndHandlesCategoryFailureSeparately() = runTest(dispatcher) {
        accountRepository.shouldFailNext = true
        transactionRepository.shouldFailNext = true
        categoryRepository.shouldFailNext = true

        val viewModel = createViewModel()
        runCurrent()

        val failedState = viewModel.uiState.value
        assertFalse(failedState.isLoading)
        assertEquals(HomeObservationError.ALL, failedState.observationError)
        assertTrue(failedState.categoryLookupUnavailable)

        viewModel.dismissCategoryWarning()
        assertFalse(viewModel.uiState.value.categoryLookupUnavailable)

        accountRepository.shouldFailNext = false
        transactionRepository.shouldFailNext = false
        categoryRepository.shouldFailNext = false

        viewModel.retry()
        runCurrent()
        accountRepository.allAccounts.emit(listOf(account(id = "cash", name = "Cash")))
        transactionRepository.allTransactions.emit(emptyList())
        categoryRepository.activeCategories.emit(emptyList())
        runCurrent()

        val recovered = viewModel.uiState.value
        assertFalse(recovered.isLoading)
        assertNull(recovered.observationError)
        assertFalse(recovered.categoryLookupUnavailable)
        assertEquals(listOf("cash"), recovered.activeAccounts.map { it.id })
    }

    @Test
    fun displaysPositiveNegativeAndZeroBalancesAndSeparateTotalsInDeterministicOrder() =
        runTest(dispatcher) {
            val viewModel = createViewModel()
            runCurrent()

            val usd = account(id = "usd", name = "USD Card", currency = Currency.USD)
            val sar = account(id = "sar", name = "SAR Wallet", currency = Currency.SAR)
            val egp = account(id = "egp", name = "EGP Cash", currency = Currency.EGP)

            val obs = listOf(
                openingBalance("ob-usd", "usd", -25_000L, Currency.USD),
                openingBalance("ob-sar", "sar", 0L, Currency.SAR),
                openingBalance("ob-egp", "egp", 100_000L, Currency.EGP)
            )
            val txs = listOf(
                income("inc-egp", "egp", 25_050L, Currency.EGP),
                expense(
                    id = "exp-usd",
                    sourceAccountId = "usd",
                    minorUnits = 5_000L,
                    currency = Currency.USD
                )
            )

            // Emit in reverse currency order to verify deterministic enum ordering: EGP, SAR, USD.
            accountRepository.allAccounts.emit(listOf(usd, sar, egp))
            transactionRepository.allTransactions.emit(txs)
            runCurrent()

            // Before balances emit, active account balance displays must stay null (no fake zero).
            assertFalse(viewModel.uiState.value.isLoading)
            assertFalse(viewModel.uiState.value.hasObservedBalances)
            assertTrue(viewModel.uiState.value.activeAccounts.all { it.currentBalanceDisplay == null })
            assertTrue(viewModel.uiState.value.activeAccounts.all { it.currentBalance == null })
            assertTrue(viewModel.uiState.value.currencyTotals.isEmpty())

            openingBalanceRepository.allOpeningBalances.emit(obs)
            runCurrent()

            val state = viewModel.uiState.value
            assertTrue(state.hasObservedBalances)
            assertFalse(state.balancesUnavailable)

            val byId = state.activeAccounts.associateBy { it.id }
            assertEquals("1,250.50 EGP", byId.getValue("egp").currentBalanceDisplay)
            assertEquals(MoneyUiModel(125_050L, Currency.EGP), byId.getValue("egp").currentBalance)
            assertEquals("0.00 SAR", byId.getValue("sar").currentBalanceDisplay)
            assertEquals(MoneyUiModel(0L, Currency.SAR), byId.getValue("sar").currentBalance)
            assertEquals("-300.00 USD", byId.getValue("usd").currentBalanceDisplay)
            assertEquals(MoneyUiModel(-30_000L, Currency.USD), byId.getValue("usd").currentBalance)

            assertEquals(
                listOf(
                    HomeCurrencyTotalUiModel("EGP", "1,250.50 EGP", MoneyUiModel(125_050L, Currency.EGP)),
                    HomeCurrencyTotalUiModel("SAR", "0.00 SAR", MoneyUiModel(0L, Currency.SAR)),
                    HomeCurrencyTotalUiModel("USD", "-300.00 USD", MoneyUiModel(-30_000L, Currency.USD))
                ),
                state.currencyTotals
            )
        }

    @Test
    fun leavesMissingAccountBalanceEntryNullWithoutFabricatingZero() = runTest(dispatcher) {
        val cash = account(id = "cash", name = "Cash", currency = Currency.EGP)
        val missing = account(id = "new-usd", name = "New USD", currency = Currency.USD)
        accountRepository.allAccountsFlowFactory = { callIndex ->
            if (callIndex == 1) {
                flow { emit(listOf(cash, missing)) }
            } else {
                // Balance observer only sees `cash` — `missing` must remain null.
                flow { emit(listOf(cash)) }
            }
        }

        val viewModel = createViewModel()
        runCurrent()
        transactionRepository.allTransactions.emit(emptyList())
        openingBalanceRepository.allOpeningBalances.emit(
            listOf(openingBalance("ob-cash", "cash", 10_000L, Currency.EGP))
        )
        runCurrent()

        val byId = viewModel.uiState.value.activeAccounts.associateBy { it.id }
        assertEquals("100.00 EGP", byId.getValue("cash").currentBalanceDisplay)
        assertEquals(MoneyUiModel(10_000L, Currency.EGP), byId.getValue("cash").currentBalance)
        assertNull(byId.getValue("new-usd").currentBalanceDisplay)
        assertNull(byId.getValue("new-usd").currentBalance)
    }

    @Test
    fun includesArchivedAccountsInTotalsEvenWhenNoActiveAccountsExist() = runTest(dispatcher) {
        val archivedEgp = account(
            id = "arch-egp",
            name = "Old EGP",
            currency = Currency.EGP,
            archivedAt = Instant.parse("2026-01-10T00:00:00Z")
        )
        val archivedUsd = account(
            id = "arch-usd",
            name = "Old USD",
            currency = Currency.USD,
            archivedAt = Instant.parse("2026-01-10T00:00:00Z")
        )

        val viewModel = createViewModel()
        runCurrent()

        accountRepository.allAccounts.emit(listOf(archivedEgp, archivedUsd))
        transactionRepository.allTransactions.emit(
            listOf(income("inc-1", "arch-egp", 50_000L, Currency.EGP))
        )
        openingBalanceRepository.allOpeningBalances.emit(
            listOf(
                openingBalance("ob-egp", "arch-egp", 25_000L, Currency.EGP),
                openingBalance("ob-usd", "arch-usd", 0L, Currency.USD)
            )
        )
        runCurrent()

        val state = viewModel.uiState.value
        assertTrue(state.activeAccounts.isEmpty())
        assertTrue(state.hasObservedBalances)
        assertEquals(
            listOf(
                HomeCurrencyTotalUiModel("EGP", "750.00 EGP", MoneyUiModel(75_000L, Currency.EGP)),
                HomeCurrencyTotalUiModel("USD", "0.00 USD", MoneyUiModel(0L, Currency.USD))
            ),
            state.currencyTotals
        )
    }

    @Test
    fun updatesBalancesAndTotalsReactivelyOnAccountTransactionAndOpeningBalanceChanges() =
        runTest(dispatcher) {
            val cash = account(id = "cash", name = "Cash", currency = Currency.EGP)
            val usd = account(id = "usd", name = "USD Bank", currency = Currency.USD)
            val viewModel = createViewModel()
            runCurrent()

            accountRepository.allAccounts.emit(listOf(cash))
            transactionRepository.allTransactions.emit(emptyList())
            openingBalanceRepository.allOpeningBalances.emit(emptyList())
            runCurrent()

            assertEquals(
                listOf(HomeCurrencyTotalUiModel("EGP", "0.00 EGP", MoneyUiModel(0L, Currency.EGP))),
                viewModel.uiState.value.currencyTotals
            )

            // Account change adds USD.
            accountRepository.allAccounts.emit(listOf(cash, usd))
            runCurrent()
            assertEquals(
                listOf(
                    HomeCurrencyTotalUiModel("EGP", "0.00 EGP", MoneyUiModel(0L, Currency.EGP)),
                    HomeCurrencyTotalUiModel("USD", "0.00 USD", MoneyUiModel(0L, Currency.USD))
                ),
                viewModel.uiState.value.currencyTotals
            )

            // Opening balance change updates cash and EGP total.
            openingBalanceRepository.allOpeningBalances.emit(
                listOf(openingBalance("ob-cash", "cash", 20_000L, Currency.EGP))
            )
            runCurrent()
            assertEquals(
                "200.00 EGP",
                viewModel.uiState.value.activeAccounts.first { it.id == "cash" }.currentBalanceDisplay
            )
            assertEquals(
                listOf(
                    HomeCurrencyTotalUiModel("EGP", "200.00 EGP", MoneyUiModel(20_000L, Currency.EGP)),
                    HomeCurrencyTotalUiModel("USD", "0.00 USD", MoneyUiModel(0L, Currency.USD))
                ),
                viewModel.uiState.value.currencyTotals
            )

            // Transaction change updates usd and USD total.
            transactionRepository.allTransactions.emit(
                listOf(income("inc-usd", "usd", 15_000L, Currency.USD))
            )
            runCurrent()
            assertEquals(
                "150.00 USD",
                viewModel.uiState.value.activeAccounts.first { it.id == "usd" }.currentBalanceDisplay
            )
            assertEquals(
                listOf(
                    HomeCurrencyTotalUiModel("EGP", "200.00 EGP", MoneyUiModel(20_000L, Currency.EGP)),
                    HomeCurrencyTotalUiModel("USD", "150.00 USD", MoneyUiModel(15_000L, Currency.USD))
                ),
                viewModel.uiState.value.currencyTotals
            )
        }

    @Test
    fun balanceFailureIsIndependentPreservesLastSnapshotDismissesAndRetriesOnlyBalanceCollector() =
        runTest(dispatcher) {
            val cash = account(id = "cash", name = "Cash", currency = Currency.EGP)
            val failureGate = CompletableDeferred<Unit>()
            openingBalanceRepository.allFlowFactory = {
                flow {
                    emit(listOf(openingBalance("ob-cash", "cash", 40_000L, Currency.EGP)))
                    failureGate.await()
                    throw IllegalStateException("stream dropped")
                }
            }

            val viewModel = createViewModel()
            runCurrent()

            accountRepository.allAccounts.emit(listOf(cash))
            transactionRepository.allTransactions.emit(emptyList())
            categoryRepository.activeCategories.emit(emptyList())
            runCurrent()

            assertEquals("400.00 EGP", viewModel.uiState.value.activeAccounts.single().currentBalanceDisplay)
            assertFalse(viewModel.uiState.value.balancesUnavailable)

            failureGate.complete(Unit)
            runCurrent()

            val failed = viewModel.uiState.value
            assertFalse(failed.isLoading)
            assertNull(failed.observationError)
            assertFalse(failed.categoryLookupUnavailable)
            assertTrue(failed.balancesUnavailable)
            // Last successful balance snapshot must be preserved!
            assertEquals("400.00 EGP", failed.activeAccounts.single().currentBalanceDisplay)
            assertEquals(MoneyUiModel(40_000L, Currency.EGP), failed.activeAccounts.single().currentBalance)
            assertEquals(
                listOf(HomeCurrencyTotalUiModel("EGP", "400.00 EGP", MoneyUiModel(40_000L, Currency.EGP))),
                failed.currencyTotals
            )

            // Dismissing balance warning clears only balancesUnavailable.
            viewModel.dismissBalancesWarning()
            assertFalse(viewModel.uiState.value.balancesUnavailable)
            assertNull(viewModel.uiState.value.observationError)

            // Retry must NOT restart healthy Home accounts/transactions/categories collectors.
            val accountCallsBeforeRetry = accountRepository.observeAllCalls
            val transactionCallsBeforeRetry = transactionRepository.observeAllCalls
            val categoryCallsBeforeRetry = categoryRepository.observeAllCalls
            val openingCallsBeforeRetry = openingBalanceRepository.observeAllCalls

            openingBalanceRepository.allFlowFactory = null
            viewModel.retry()
            runCurrent()

            // ObserveAccountBalancesUseCase re-subscribes to accounts/transactions/openingBalances (+1 each),
            // while HomeViewModel's own healthy accounts/transactions/categories collectors stay untouched.
            assertEquals(accountCallsBeforeRetry + 1, accountRepository.observeAllCalls)
            assertEquals(transactionCallsBeforeRetry + 1, transactionRepository.observeAllCalls)
            assertEquals(categoryCallsBeforeRetry, categoryRepository.observeAllCalls)
            assertEquals(openingCallsBeforeRetry + 1, openingBalanceRepository.observeAllCalls)

            accountRepository.allAccounts.emit(listOf(cash))
            transactionRepository.allTransactions.emit(emptyList())
            openingBalanceRepository.allOpeningBalances.emit(
                listOf(openingBalance("ob-cash", "cash", 65_000L, Currency.EGP))
            )
            runCurrent()

            val recovered = viewModel.uiState.value
            assertFalse(recovered.balancesUnavailable)
            assertEquals("650.00 EGP", recovered.activeAccounts.single().currentBalanceDisplay)
            assertEquals(MoneyUiModel(65_000L, Currency.EGP), recovered.activeAccounts.single().currentBalance)
            assertEquals(
                listOf(HomeCurrencyTotalUiModel("EGP", "650.00 EGP", MoneyUiModel(65_000L, Currency.EGP))),
                recovered.currencyTotals
            )
        }

    @Test
    fun balanceCancellationExceptionIsRethrownAndNotConvertedIntoError() = runTest(dispatcher) {
        openingBalanceRepository.allFlowFactory = {
            flow { throw CancellationException("balances cancelled") }
        }
        val viewModel = createViewModel()
        runCurrent()

        accountRepository.allAccounts.emit(listOf(account(id = "cash", name = "Cash")))
        transactionRepository.allTransactions.emit(emptyList())
        categoryRepository.activeCategories.emit(emptyList())
        runCurrent()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.observationError)
        assertFalse(state.balancesUnavailable)
        assertFalse(state.hasObservedBalances)
    }

    @Test
    fun domainValidationAndArithmeticExceptionsSurfaceAsBalancesUnavailableWithoutCrashing() =
        runTest(dispatcher) {
            val cash = account(id = "cash", name = "Cash", currency = Currency.EGP)

            // MultipleOpeningBalancesException (domain validation error).
            val dupVm = createViewModel()
            runCurrent()
            accountRepository.allAccounts.emit(listOf(cash))
            transactionRepository.allTransactions.emit(emptyList())
            categoryRepository.activeCategories.emit(emptyList())
            openingBalanceRepository.allOpeningBalances.emit(
                listOf(
                    openingBalance("ob-1", "cash", 100L, Currency.EGP),
                    openingBalance("ob-2", "cash", 200L, Currency.EGP)
                )
            )
            runCurrent()

            assertFalse(dupVm.uiState.value.isLoading)
            assertNull(dupVm.uiState.value.observationError)
            assertTrue(dupVm.uiState.value.balancesUnavailable)
            assertEquals(listOf("cash"), dupVm.uiState.value.activeAccounts.map { it.id })

            // ArithmeticException (Long overflow).
            val overflowOpeningRepo = FakeOpeningBalanceRepository()
            val overflowAccountRepo = FakeAccountRepository()
            val overflowTxRepo = FakeTransactionRepository()
            val overflowCatRepo = FakeCategoryRepository()
            val overflowVm = HomeViewModel(
                observeAllAccountsUseCase = ObserveAllAccountsUseCase(overflowAccountRepo),
                observeAllTransactionsUseCase = ObserveAllTransactionsUseCase(overflowTxRepo),
                observeAllCategoriesUseCase = ObserveAllCategoriesUseCase(overflowCatRepo),
                observeAccountBalancesUseCase = ObserveAccountBalancesUseCase(
                    accountRepository = overflowAccountRepo,
                    transactionRepository = overflowTxRepo,
                    openingBalanceRepository = overflowOpeningRepo,
                    calculateAccountBalancesUseCase = CalculateAccountBalancesUseCase()
                )
            )
            runCurrent()
            overflowAccountRepo.allAccounts.emit(listOf(cash))
            overflowTxRepo.allTransactions.emit(
                listOf(income("inc-overflow", "cash", 1L, Currency.EGP))
            )
            overflowCatRepo.activeCategories.emit(emptyList())
            overflowOpeningRepo.allOpeningBalances.emit(
                listOf(openingBalance("ob-max", "cash", Long.MAX_VALUE, Currency.EGP))
            )
            runCurrent()

            assertFalse(overflowVm.uiState.value.isLoading)
            assertNull(overflowVm.uiState.value.observationError)
            assertTrue(overflowVm.uiState.value.balancesUnavailable)
        }

    @Test
    fun legacyPositionalConstructorsPreserveDefaultsForTypedFinancialFields() {
        val account = AccountUiModel("cash", "Cash", AccountType.CASH, "EGP")
        assertNull(account.currentBalance)
        assertNull(account.openingBalance)

        val total = HomeCurrencyTotalUiModel("EGP", "100.00 EGP")
        assertNull(total.total)

        val item = HomeTransactionItemUiModel(
            id = "tx-1",
            type = HomeTransactionType.INCOME,
            title = HomeTransactionTitle.IncomeDefault,
            accountLabel = HomeTransactionAccountLabel.Single("Cash"),
            amountDisplay = "+100.00 EGP",
            note = null,
            occurredAt = BASE_TIME
        )
        assertNull(item.primaryMoney)
        assertEquals("", item.primaryPrefix)
        assertNull(item.secondaryMoney)
        assertFalse(item.isCategoryArchived)
    }

    @Test
    fun resolvesActiveAndArchivedCategoryNamesAndMarksArchivedFlag() = runTest(dispatcher) {
        val viewModel = createViewModel()
        runCurrent()

        val cash = account(id = "cash", name = "Cash")
        val archivedAt = Instant.parse("2026-01-20T12:00:00Z")
        val activeFood = category(id = "food", name = "Food", type = CategoryType.EXPENSE)
        val archivedTravel = category(
            id = "travel",
            name = "Legacy Travel",
            type = CategoryType.EXPENSE,
            archivedAt = archivedAt
        )
        val archivedBonus = category(
            id = "bonus",
            name = "Old Bonus",
            type = CategoryType.INCOME,
            archivedAt = archivedAt
        )
        val activeTx = expense(
            id = "exp-active",
            sourceAccountId = "cash",
            categoryId = "food",
            minorUnits = 500,
            occurredAt = BASE_TIME.plusSeconds(30)
        )
        val archivedExpenseTx = expense(
            id = "exp-archived",
            sourceAccountId = "cash",
            categoryId = "travel",
            minorUnits = 1_500,
            occurredAt = BASE_TIME.plusSeconds(20)
        )
        val archivedIncomeTx = income(
            id = "inc-archived",
            destinationAccountId = "cash",
            categoryId = "bonus",
            minorUnits = 3_000,
            occurredAt = BASE_TIME.plusSeconds(10)
        )

        accountRepository.allAccounts.emit(listOf(cash))
        categoryRepository.activeCategories.emit(listOf(activeFood, archivedTravel, archivedBonus))
        transactionRepository.allTransactions.emit(listOf(activeTx, archivedExpenseTx, archivedIncomeTx))
        runCurrent()

        val recent = viewModel.uiState.value.recentTransactions
        assertEquals(3, recent.size)

        assertEquals(HomeTransactionTitle.Resolved("Food"), recent[0].title)
        assertFalse(recent[0].isCategoryArchived)

        assertEquals(HomeTransactionTitle.Resolved("Legacy Travel"), recent[1].title)
        assertTrue(recent[1].isCategoryArchived)

        assertEquals(HomeTransactionTitle.Resolved("Old Bonus"), recent[2].title)
        assertTrue(recent[2].isCategoryArchived)
    }

    private fun createViewModel(): HomeViewModel = HomeViewModel(
        observeAllAccountsUseCase = ObserveAllAccountsUseCase(accountRepository),
        observeAllTransactionsUseCase = ObserveAllTransactionsUseCase(transactionRepository),
        observeAllCategoriesUseCase = ObserveAllCategoriesUseCase(categoryRepository),
        observeAccountBalancesUseCase = ObserveAccountBalancesUseCase(
            accountRepository = accountRepository,
            transactionRepository = transactionRepository,
            openingBalanceRepository = openingBalanceRepository,
            calculateAccountBalancesUseCase = CalculateAccountBalancesUseCase()
        )
    )

    private fun account(
        id: String,
        name: String,
        currency: Currency = Currency.EGP,
        archivedAt: Instant? = null
    ) = Account(
        id = id,
        name = name,
        type = AccountType.CASH,
        currency = currency,
        createdAt = BASE_TIME,
        updatedAt = BASE_TIME,
        archivedAt = archivedAt
    )

    private fun openingBalance(
        id: String,
        accountId: String,
        minorUnits: Long,
        currency: Currency
    ) = OpeningBalance(
        id = id,
        accountId = accountId,
        amount = Money(minorUnits, currency),
        effectiveAt = BASE_TIME,
        createdAt = BASE_TIME
    )

    private fun category(
        id: String,
        name: String,
        type: CategoryType,
        archivedAt: Instant? = null
    ) = Category(
        id = id,
        name = name,
        type = type,
        createdAt = BASE_TIME,
        updatedAt = BASE_TIME,
        archivedAt = archivedAt
    )

    private fun income(
        id: String,
        destinationAccountId: String,
        minorUnits: Long,
        currency: Currency = Currency.EGP,
        categoryId: String? = null,
        occurredAt: Instant = BASE_TIME
    ) = IncomeTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = BASE_TIME,
        destinationAccountId = destinationAccountId,
        amount = Money(minorUnits, currency),
        categoryId = categoryId,
        reportingRate = ReportingRateSnapshot(
            currency = currency,
            egpPerUnit = if (currency == Currency.EGP) BigDecimal.ONE else BigDecimal("50"),
            recordedAt = BASE_TIME
        )
    )

    private fun expense(
        id: String,
        sourceAccountId: String,
        categoryId: String = "cat",
        minorUnits: Long,
        currency: Currency = Currency.EGP,
        note: String? = null,
        voidedAt: Instant? = null,
        transferFeeForId: String? = null,
        occurredAt: Instant = BASE_TIME
    ) = ExpenseTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = BASE_TIME,
        note = note,
        voidedAt = voidedAt,
        sourceAccountId = sourceAccountId,
        amount = Money(minorUnits, currency),
        categoryId = categoryId,
        transferFeeForId = transferFeeForId,
        reportingRate = ReportingRateSnapshot(
            currency = currency,
            egpPerUnit = if (currency == Currency.EGP) BigDecimal.ONE else BigDecimal("50"),
            recordedAt = BASE_TIME
        )
    )

    private fun transfer(
        id: String,
        sourceAccountId: String,
        destinationAccountId: String,
        sent: Money,
        received: Money,
        voidedAt: Instant? = null
    ) = TransferTransaction(
        id = id,
        occurredAt = BASE_TIME,
        createdAt = BASE_TIME,
        voidedAt = voidedAt,
        sourceAccountId = sourceAccountId,
        destinationAccountId = destinationAccountId,
        sentAmount = sent,
        receivedAmount = received,
        appliedRate = if (sent.currency != received.currency) {
            TransferRateSnapshot(
                fromCurrency = sent.currency,
                toCurrency = received.currency,
                toPerFrom = BigDecimal("50"),
                appliedAt = BASE_TIME
            )
        } else {
            null
        }
    )

    private class FakeAccountRepository : AccountRepository {
        val allAccounts = MutableSharedFlow<List<Account>>(extraBufferCapacity = 4)
        var shouldFailNext = false
        var allAccountsFlowFactory: ((Int) -> Flow<List<Account>>)? = null
        var observeAllCalls = 0

        override fun observeAll(): Flow<List<Account>> {
            observeAllCalls++
            allAccountsFlowFactory?.let { return it(observeAllCalls) }
            return if (shouldFailNext) flow { throw IllegalStateException("accounts failure") } else allAccounts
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
        var shouldFailNext = false
        var observeAllCalls = 0

        override fun observeAll(): Flow<List<Transaction>> {
            observeAllCalls++
            return if (shouldFailNext) flow { throw IllegalStateException("transactions failure") } else allTransactions
        }

        override fun observeForAccount(accountId: String): Flow<List<Transaction>> = emptyFlow()
        override suspend fun getById(id: String): Transaction? = null
        override suspend fun create(transaction: Transaction) = Unit
        override suspend fun createTransferWithFee(transfer: TransferTransaction, fee: ExpenseTransaction?) = Unit
        override suspend fun void(id: String, voidedAt: Instant) = Unit
    }

    private class FakeCategoryRepository : CategoryRepository {
        val activeCategories = MutableSharedFlow<List<Category>>(extraBufferCapacity = 4)
        var shouldFailNext = false
        var observeAllCalls = 0

        override fun observeAll(): Flow<List<Category>> {
            observeAllCalls++
            return if (shouldFailNext) flow { throw IllegalStateException("categories failure") } else activeCategories
        }

        override fun observeActive(): Flow<List<Category>> = emptyFlow()

        override suspend fun create(category: Category) = Unit
        override suspend fun updateName(id: String, name: String, updatedAt: Instant) = Unit
        override suspend fun archive(id: String, archivedAt: Instant) = Unit
        override suspend fun unarchive(id: String, unarchivedAt: Instant) = Unit
    }

    private class FakeOpeningBalanceRepository : OpeningBalanceRepository {
        val allOpeningBalances = MutableSharedFlow<List<OpeningBalance>>(extraBufferCapacity = 4)
        var allFlowFactory: ((Int) -> Flow<List<OpeningBalance>>)? = null
        var observeAllCalls = 0

        override fun observeAll(): Flow<List<OpeningBalance>> {
            observeAllCalls++
            allFlowFactory?.let { return it(observeAllCalls) }
            return allOpeningBalances
        }

        override suspend fun getById(id: String): OpeningBalance? = null
        override suspend fun getByAccountId(accountId: String): OpeningBalance? = null
        override suspend fun create(openingBalance: OpeningBalance) = Unit
    }

    private companion object {
        val BASE_TIME: Instant = Instant.parse("2026-01-01T12:00:00Z")
    }
}
