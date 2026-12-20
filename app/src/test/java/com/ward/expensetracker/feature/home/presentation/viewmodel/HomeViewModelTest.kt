package com.ward.expensetracker.feature.home.presentation.viewmodel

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
import com.ward.expensetracker.feature.categories.domain.usecase.ObserveActiveCategoriesUseCase
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import com.ward.expensetracker.feature.transactions.domain.usecase.ObserveAllTransactionsUseCase
import java.math.BigDecimal
import java.time.Instant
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

    @Before
    fun setUp() {
        dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        accountRepository = FakeAccountRepository()
        transactionRepository = FakeTransactionRepository()
        categoryRepository = FakeCategoryRepository()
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

        val feeItem = recent[1]
        assertEquals(HomeTransactionTitle.TransferFee, feeItem.title)
        assertEquals("-2.50 USD", feeItem.amountDisplay)

        val missingCatItem = recent[2]
        assertEquals(HomeTransactionTitle.UnavailableCategory, missingCatItem.title)
        assertEquals("Coffee", missingCatItem.note)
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

    private fun createViewModel(): HomeViewModel = HomeViewModel(
        observeAllAccountsUseCase = ObserveAllAccountsUseCase(accountRepository),
        observeAllTransactionsUseCase = ObserveAllTransactionsUseCase(transactionRepository),
        observeActiveCategoriesUseCase = ObserveActiveCategoriesUseCase(categoryRepository)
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

    private fun category(id: String, name: String, type: CategoryType) = Category(
        id = id,
        name = name,
        type = type,
        createdAt = BASE_TIME,
        updatedAt = BASE_TIME
    )

    private fun income(
        id: String,
        destinationAccountId: String,
        minorUnits: Long,
        currency: Currency = Currency.EGP,
        categoryId: String? = null
    ) = IncomeTransaction(
        id = id,
        occurredAt = BASE_TIME,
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
        categoryId: String,
        minorUnits: Long,
        currency: Currency = Currency.EGP,
        note: String? = null,
        voidedAt: Instant? = null,
        transferFeeForId: String? = null
    ) = ExpenseTransaction(
        id = id,
        occurredAt = BASE_TIME,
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

        override fun observeAll(): Flow<List<Account>> =
            if (shouldFailNext) flow { throw IllegalStateException("accounts failure") } else allAccounts

        override fun observeActive(): Flow<List<Account>> = emptyFlow()
        override suspend fun getById(id: String): Account? = null
        override suspend fun create(account: Account) = Unit
        override suspend fun updateName(id: String, name: String, updatedAt: Instant) = Unit
        override suspend fun archive(id: String, archivedAt: Instant) = Unit
    }

    private class FakeTransactionRepository : TransactionRepository {
        val allTransactions = MutableSharedFlow<List<Transaction>>(extraBufferCapacity = 4)
        var shouldFailNext = false

        override fun observeAll(): Flow<List<Transaction>> =
            if (shouldFailNext) flow { throw IllegalStateException("transactions failure") } else allTransactions

        override fun observeForAccount(accountId: String): Flow<List<Transaction>> = emptyFlow()
        override suspend fun getById(id: String): Transaction? = null
        override suspend fun create(transaction: Transaction) = Unit
        override suspend fun void(id: String, voidedAt: Instant) = Unit
    }

    private class FakeCategoryRepository : CategoryRepository {
        val activeCategories = MutableSharedFlow<List<Category>>(extraBufferCapacity = 4)
        var shouldFailNext = false

        override fun observeActive(): Flow<List<Category>> =
            if (shouldFailNext) flow { throw IllegalStateException("categories failure") } else activeCategories

        override suspend fun create(category: Category) = Unit
        override suspend fun updateName(id: String, name: String, updatedAt: Instant) = Unit
        override suspend fun archive(id: String, archivedAt: Instant) = Unit
    }

    private companion object {
        val BASE_TIME: Instant = Instant.parse("2026-01-01T12:00:00Z")
    }
}
