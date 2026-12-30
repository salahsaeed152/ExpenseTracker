package com.ward.expensetracker.domain.usecase

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountBalancesSnapshot
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.CurrencyMismatchException
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.InconsistentTransferFeeException
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.MultipleOpeningBalancesException
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.domain.model.UnknownAccountReferenceException
import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceRepository
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ObserveAccountBalancesUseCaseTest {
    private val calculator = CalculateAccountBalancesUseCase()

    @Test
    fun waitsUntilAllThreeUpstreamSourcesEmitBeforeProducingFirstSnapshot() = runTest {
        val accountsFlow = MutableSharedFlow<List<Account>>()
        val transactionsFlow = MutableSharedFlow<List<Transaction>>()
        val openingBalancesFlow = MutableSharedFlow<List<OpeningBalance>>()
        val accountRepo = FakeAccountRepository(allFlow = accountsFlow)
        val transactionRepo = FakeTransactionRepository(allFlow = transactionsFlow)
        val openingBalanceRepo = FakeOpeningBalanceRepository(allFlow = openingBalancesFlow)
        val useCase = ObserveAccountBalancesUseCase(
            accountRepository = accountRepo,
            transactionRepository = transactionRepo,
            openingBalanceRepository = openingBalanceRepo,
            calculateAccountBalancesUseCase = calculator
        )

        val emitted = mutableListOf<AccountBalancesSnapshot>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            useCase().collect { emitted.add(it) }
        }

        assertEquals(1, accountRepo.observeAllCalls)
        assertEquals(0, accountRepo.observeActiveCalls)
        assertEquals(1, transactionRepo.observeAllCalls)
        assertEquals(0, transactionRepo.observeForAccountCalls)
        assertEquals(1, openingBalanceRepo.observeAllCalls)
        assertEquals(0, openingBalanceRepo.getByIdCalls)
        assertEquals(0, openingBalanceRepo.getByAccountIdCalls)
        assertTrue(emitted.isEmpty())

        accountsFlow.emit(listOf(account("cash", Currency.EGP)))
        assertTrue(emitted.isEmpty())

        transactionsFlow.emit(listOf(income("inc-1", "cash", 5_000L, Currency.EGP)))
        assertTrue(emitted.isEmpty())

        openingBalancesFlow.emit(listOf(openingBalance("ob-cash", "cash", 20_000L, Currency.EGP)))
        assertEquals(1, emitted.size)
        assertEquals(Money(25_000L, Currency.EGP), emitted.single().balancesByAccountId["cash"])

        job.cancel()
    }

    @Test
    fun calculatesInitialBalancesCombiningOpeningBalancesAndTransactionsIncludingArchivedAccounts() = runTest {
        val active = account("active", Currency.EGP)
        val archived = account("archived", Currency.EGP, archivedAt = T3)
        val useCase = ObserveAccountBalancesUseCase(
            accountRepository = FakeAccountRepository(allFlow = flowOf(listOf(active, archived))),
            transactionRepository = FakeTransactionRepository(
                allFlow = flowOf(
                    listOf(
                        income("i1", "active", 10_000L, Currency.EGP),
                        income("i2", "archived", 4_000L, Currency.EGP)
                    )
                )
            ),
            openingBalanceRepository = FakeOpeningBalanceRepository(
                allFlow = flowOf(
                    listOf(
                        openingBalance("ob-active", "active", 15_000L, Currency.EGP),
                        openingBalance("ob-archived", "archived", -1_500L, Currency.EGP)
                    )
                )
            ),
            calculateAccountBalancesUseCase = calculator
        )

        val snapshots = useCase().toList()

        assertEquals(1, snapshots.size)
        assertEquals(Money(25_000L, Currency.EGP), snapshots.single().balancesByAccountId["active"])
        assertEquals(Money(2_500L, Currency.EGP), snapshots.single().balancesByAccountId["archived"])
        assertEquals(Money(27_500L, Currency.EGP), snapshots.single().totalsByCurrency[Currency.EGP])
    }

    @Test
    fun handlesPositiveNegativeAndZeroOpeningBalances() = runTest {
        val egp = account("egp", Currency.EGP)
        val usd = account("usd", Currency.USD)
        val sar = account("sar", Currency.SAR)

        val useCase = ObserveAccountBalancesUseCase(
            accountRepository = FakeAccountRepository(allFlow = flowOf(listOf(egp, usd, sar))),
            transactionRepository = FakeTransactionRepository(allFlow = flowOf(emptyList())),
            openingBalanceRepository = FakeOpeningBalanceRepository(
                allFlow = flowOf(
                    listOf(
                        openingBalance("ob-egp", "egp", 12_345L, Currency.EGP),
                        openingBalance("ob-usd", "usd", -4_500L, Currency.USD),
                        openingBalance("ob-sar", "sar", 0L, Currency.SAR)
                    )
                )
            ),
            calculateAccountBalancesUseCase = calculator
        )

        val snapshot = useCase().toList().single()

        assertEquals(Money(12_345L, Currency.EGP), snapshot.balancesByAccountId["egp"])
        assertEquals(Money(-4_500L, Currency.USD), snapshot.balancesByAccountId["usd"])
        assertEquals(Money(0L, Currency.SAR), snapshot.balancesByAccountId["sar"])
        assertEquals(
            mapOf(
                Currency.EGP to Money(12_345L, Currency.EGP),
                Currency.USD to Money(-4_500L, Currency.USD),
                Currency.SAR to Money(0L, Currency.SAR)
            ),
            snapshot.totalsByCurrency
        )
    }

    @Test
    fun recalculatesWhenAccountsTransactionsOrOpeningBalancesEmit() = runTest {
        val accountsFlow = MutableSharedFlow<List<Account>>()
        val transactionsFlow = MutableSharedFlow<List<Transaction>>()
        val openingBalancesFlow = MutableSharedFlow<List<OpeningBalance>>()
        val useCase = ObserveAccountBalancesUseCase(
            accountRepository = FakeAccountRepository(allFlow = accountsFlow),
            transactionRepository = FakeTransactionRepository(allFlow = transactionsFlow),
            openingBalanceRepository = FakeOpeningBalanceRepository(allFlow = openingBalancesFlow),
            calculateAccountBalancesUseCase = calculator
        )

        val emitted = mutableListOf<AccountBalancesSnapshot>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            useCase().collect { emitted.add(it) }
        }

        val cash = account("cash", Currency.EGP)
        val usd = account("usd", Currency.USD)
        val incCash = income("i1", "cash", 10_000L, Currency.EGP)
        val expCash = expense("e1", "cash", 2_500L, Currency.EGP)
        val obCash = openingBalance("ob-cash", "cash", 5_000L, Currency.EGP)
        val obUsd = openingBalance("ob-usd", "usd", -2_000L, Currency.USD)

        accountsFlow.emit(listOf(cash))
        transactionsFlow.emit(listOf(incCash))
        openingBalancesFlow.emit(emptyList())
        // New account emission triggers recalculation.
        accountsFlow.emit(listOf(cash, usd))
        // New transaction emission triggers recalculation.
        transactionsFlow.emit(listOf(incCash, expCash))
        // New opening balance emission triggers recalculation.
        openingBalancesFlow.emit(listOf(obCash))
        // Additional opening balance emission triggers recalculation.
        openingBalancesFlow.emit(listOf(obCash, obUsd))

        assertEquals(5, emitted.size)
        assertEquals(
            mapOf("cash" to Money(10_000L, Currency.EGP)),
            emitted[0].balancesByAccountId
        )
        assertEquals(
            mapOf("cash" to Money(10_000L, Currency.EGP), "usd" to Money(0L, Currency.USD)),
            emitted[1].balancesByAccountId
        )
        assertEquals(
            mapOf("cash" to Money(7_500L, Currency.EGP), "usd" to Money(0L, Currency.USD)),
            emitted[2].balancesByAccountId
        )
        assertEquals(
            mapOf("cash" to Money(12_500L, Currency.EGP), "usd" to Money(0L, Currency.USD)),
            emitted[3].balancesByAccountId
        )
        assertEquals(
            mapOf("cash" to Money(12_500L, Currency.EGP), "usd" to Money(-2_000L, Currency.USD)),
            emitted[4].balancesByAccountId
        )

        job.cancel()
    }

    @Test
    fun distinctUntilChangedSuppressesIdenticalConsecutiveSnapshots() = runTest {
        val accountsFlow = MutableSharedFlow<List<Account>>()
        val transactionsFlow = MutableSharedFlow<List<Transaction>>()
        val openingBalancesFlow = MutableSharedFlow<List<OpeningBalance>>()
        val useCase = ObserveAccountBalancesUseCase(
            accountRepository = FakeAccountRepository(allFlow = accountsFlow),
            transactionRepository = FakeTransactionRepository(allFlow = transactionsFlow),
            openingBalanceRepository = FakeOpeningBalanceRepository(allFlow = openingBalancesFlow),
            calculateAccountBalancesUseCase = calculator
        )

        val emitted = mutableListOf<AccountBalancesSnapshot>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            useCase().collect { emitted.add(it) }
        }

        val cash = account("cash", Currency.EGP, name = "Wallet")
        val renamedCash = cash.copy(name = "Main Wallet", updatedAt = T2)
        val inc = income("i1", "cash", 5_000L, Currency.EGP)
        val voidedExp = expense("e-void", "cash", 1_000L, Currency.EGP, voidedAt = T2)
        val zeroOb = openingBalance("ob-cash", "cash", 0L, Currency.EGP)

        accountsFlow.emit(listOf(cash))
        transactionsFlow.emit(listOf(inc))
        openingBalancesFlow.emit(emptyList())
        // Renaming an account does not change balances -> suppressed.
        accountsFlow.emit(listOf(renamedCash))
        // Adding a voided transaction does not change balances -> suppressed.
        transactionsFlow.emit(listOf(inc, voidedExp))
        // Adding a zero opening balance does not change balances -> suppressed.
        openingBalancesFlow.emit(listOf(zeroOb))
        // Adding an active expense changes balances -> emitted.
        transactionsFlow.emit(listOf(inc, voidedExp, expense("e1", "cash", 500L, Currency.EGP)))

        assertEquals(2, emitted.size)
        assertEquals(Money(5_000L, Currency.EGP), emitted[0].balancesByAccountId["cash"])
        assertEquals(Money(4_500L, Currency.EGP), emitted[1].balancesByAccountId["cash"])

        job.cancel()
    }

    @Test
    fun appliesAsOfExclusiveCutoffToOpeningBalancesAndTransactions() = runTest {
        val cash = account("cash", Currency.EGP)
        val obCash = openingBalance("ob-cash", "cash", 20_000L, Currency.EGP, effectiveAt = T1)
        val txBefore = income("i1", "cash", 5_000L, Currency.EGP, occurredAt = T1)
        val txAtCutoff = expense("e1", "cash", 3_000L, Currency.EGP, occurredAt = T2)

        val useCase = ObserveAccountBalancesUseCase(
            accountRepository = FakeAccountRepository(allFlow = flowOf(listOf(cash))),
            transactionRepository = FakeTransactionRepository(allFlow = flowOf(listOf(txBefore, txAtCutoff))),
            openingBalanceRepository = FakeOpeningBalanceRepository(allFlow = flowOf(listOf(obCash))),
            calculateAccountBalancesUseCase = calculator
        )

        val beforeOpening = useCase(asOfExclusive = T1).toList()
        val atCutoff = useCase(asOfExclusive = T2).toList()
        val full = useCase(asOfExclusive = null).toList()

        assertEquals(Money(0L, Currency.EGP), beforeOpening.single().balancesByAccountId["cash"])
        assertEquals(Money(25_000L, Currency.EGP), atCutoff.single().balancesByAccountId["cash"])
        assertEquals(Money(22_000L, Currency.EGP), full.single().balancesByAccountId["cash"])
    }

    @Test
    fun emptyEmissionsFromAllThreeRepositoriesProduceEmptySnapshot() = runTest {
        val useCase = ObserveAccountBalancesUseCase(
            accountRepository = FakeAccountRepository(allFlow = flowOf(emptyList())),
            transactionRepository = FakeTransactionRepository(allFlow = flowOf(emptyList())),
            openingBalanceRepository = FakeOpeningBalanceRepository(allFlow = flowOf(emptyList())),
            calculateAccountBalancesUseCase = calculator
        )

        val snapshots = useCase().toList()

        assertEquals(
            listOf(AccountBalancesSnapshot(emptyMap(), emptyMap())),
            snapshots
        )
    }

    @Test
    fun upstreamErrorsFromAllThreeRepositoriesPropagate() {
        val accountFailure = IllegalStateException("accounts failed")
        val transactionFailure = IllegalStateException("transactions failed")
        val openingBalanceFailure = IllegalStateException("opening balances failed")

        val failingAccountsUseCase = ObserveAccountBalancesUseCase(
            accountRepository = FakeAccountRepository(allFlow = flow { throw accountFailure }),
            transactionRepository = FakeTransactionRepository(allFlow = flowOf(emptyList())),
            openingBalanceRepository = FakeOpeningBalanceRepository(allFlow = flowOf(emptyList())),
            calculateAccountBalancesUseCase = calculator
        )
        val failingTransactionsUseCase = ObserveAccountBalancesUseCase(
            accountRepository = FakeAccountRepository(allFlow = flowOf(emptyList())),
            transactionRepository = FakeTransactionRepository(allFlow = flow { throw transactionFailure }),
            openingBalanceRepository = FakeOpeningBalanceRepository(allFlow = flowOf(emptyList())),
            calculateAccountBalancesUseCase = calculator
        )
        val failingOpeningBalancesUseCase = ObserveAccountBalancesUseCase(
            accountRepository = FakeAccountRepository(allFlow = flowOf(emptyList())),
            transactionRepository = FakeTransactionRepository(allFlow = flowOf(emptyList())),
            openingBalanceRepository = FakeOpeningBalanceRepository(allFlow = flow { throw openingBalanceFailure }),
            calculateAccountBalancesUseCase = calculator
        )

        val thrownAccount = assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.runBlocking { failingAccountsUseCase().toList() }
        }
        assertEquals(accountFailure.message, thrownAccount.message)

        val thrownTransaction = assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.runBlocking { failingTransactionsUseCase().toList() }
        }
        assertEquals(transactionFailure.message, thrownTransaction.message)

        val thrownOpeningBalance = assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.runBlocking { failingOpeningBalancesUseCase().toList() }
        }
        assertEquals(openingBalanceFailure.message, thrownOpeningBalance.message)
    }

    @Test
    fun domainValidationAndOverflowExceptionsPropagate() {
        val cash = account("cash", Currency.EGP)

        val multipleOpeningBalancesUseCase = ObserveAccountBalancesUseCase(
            accountRepository = FakeAccountRepository(allFlow = flowOf(listOf(cash))),
            transactionRepository = FakeTransactionRepository(allFlow = flowOf(emptyList())),
            openingBalanceRepository = FakeOpeningBalanceRepository(
                allFlow = flowOf(
                    listOf(
                        openingBalance("ob-1", "cash", 100L, Currency.EGP),
                        openingBalance("ob-2", "cash", 200L, Currency.EGP)
                    )
                )
            ),
            calculateAccountBalancesUseCase = calculator
        )
        assertThrows(MultipleOpeningBalancesException::class.java) {
            kotlinx.coroutines.runBlocking { multipleOpeningBalancesUseCase().toList() }
        }

        val unknownAccountTransactionUseCase = ObserveAccountBalancesUseCase(
            accountRepository = FakeAccountRepository(allFlow = flowOf(listOf(cash))),
            transactionRepository = FakeTransactionRepository(
                allFlow = flowOf(listOf(income("i1", "missing", 100L, Currency.EGP)))
            ),
            openingBalanceRepository = FakeOpeningBalanceRepository(allFlow = flowOf(emptyList())),
            calculateAccountBalancesUseCase = calculator
        )
        assertThrows(UnknownAccountReferenceException::class.java) {
            kotlinx.coroutines.runBlocking { unknownAccountTransactionUseCase().toList() }
        }

        val unknownAccountOpeningBalanceUseCase = ObserveAccountBalancesUseCase(
            accountRepository = FakeAccountRepository(allFlow = flowOf(listOf(cash))),
            transactionRepository = FakeTransactionRepository(allFlow = flowOf(emptyList())),
            openingBalanceRepository = FakeOpeningBalanceRepository(
                allFlow = flowOf(listOf(openingBalance("ob-orphan", "missing", 100L, Currency.EGP)))
            ),
            calculateAccountBalancesUseCase = calculator
        )
        assertThrows(UnknownAccountReferenceException::class.java) {
            kotlinx.coroutines.runBlocking { unknownAccountOpeningBalanceUseCase().toList() }
        }

        val currencyMismatchUseCase = ObserveAccountBalancesUseCase(
            accountRepository = FakeAccountRepository(allFlow = flowOf(listOf(cash))),
            transactionRepository = FakeTransactionRepository(allFlow = flowOf(emptyList())),
            openingBalanceRepository = FakeOpeningBalanceRepository(
                allFlow = flowOf(listOf(openingBalance("ob-usd", "cash", 100L, Currency.USD)))
            ),
            calculateAccountBalancesUseCase = calculator
        )
        assertThrows(CurrencyMismatchException::class.java) {
            kotlinx.coroutines.runBlocking { currencyMismatchUseCase().toList() }
        }

        val badFeeUseCase = ObserveAccountBalancesUseCase(
            accountRepository = FakeAccountRepository(allFlow = flowOf(listOf(cash))),
            transactionRepository = FakeTransactionRepository(
                allFlow = flowOf(listOf(expense("fee", "cash", 100L, Currency.EGP, transferFeeForId = "missing")))
            ),
            openingBalanceRepository = FakeOpeningBalanceRepository(allFlow = flowOf(emptyList())),
            calculateAccountBalancesUseCase = calculator
        )
        assertThrows(InconsistentTransferFeeException::class.java) {
            kotlinx.coroutines.runBlocking { badFeeUseCase().toList() }
        }

        val overflowUseCase = ObserveAccountBalancesUseCase(
            accountRepository = FakeAccountRepository(allFlow = flowOf(listOf(cash))),
            transactionRepository = FakeTransactionRepository(
                allFlow = flowOf(listOf(income("plus-one", "cash", 1L, Currency.EGP)))
            ),
            openingBalanceRepository = FakeOpeningBalanceRepository(
                allFlow = flowOf(listOf(openingBalance("ob-max", "cash", Long.MAX_VALUE, Currency.EGP)))
            ),
            calculateAccountBalancesUseCase = calculator
        )
        assertThrows(ArithmeticException::class.java) {
            kotlinx.coroutines.runBlocking { overflowUseCase().toList() }
        }
    }

    @Test
    fun collectionCancellationCompletesCleanlyAndCancelsAllThreeUpstreams() = runTest {
        val accountsFlow = MutableSharedFlow<List<Account>>()
        val transactionsFlow = MutableSharedFlow<List<Transaction>>()
        val openingBalancesFlow = MutableSharedFlow<List<OpeningBalance>>()
        var accountsCompletionCause: Throwable? = null
        var transactionsCompletionCause: Throwable? = null
        var openingBalancesCompletionCause: Throwable? = null

        val useCase = ObserveAccountBalancesUseCase(
            accountRepository = FakeAccountRepository(
                allFlow = accountsFlow.onCompletion { accountsCompletionCause = it }
            ),
            transactionRepository = FakeTransactionRepository(
                allFlow = transactionsFlow.onCompletion { transactionsCompletionCause = it }
            ),
            openingBalanceRepository = FakeOpeningBalanceRepository(
                allFlow = openingBalancesFlow.onCompletion { openingBalancesCompletionCause = it }
            ),
            calculateAccountBalancesUseCase = calculator
        )

        val emitted = mutableListOf<AccountBalancesSnapshot>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            useCase().collect { emitted.add(it) }
        }

        accountsFlow.emit(listOf(account("cash", Currency.EGP)))
        transactionsFlow.emit(listOf(income("i1", "cash", 1_000L, Currency.EGP)))
        openingBalancesFlow.emit(listOf(openingBalance("ob-cash", "cash", 500L, Currency.EGP)))
        assertEquals(1, emitted.size)

        job.cancel()
        assertTrue(job.isCancelled)
        assertTrue(accountsCompletionCause is CancellationException)
        assertTrue(transactionsCompletionCause is CancellationException)
        assertTrue(openingBalancesCompletionCause is CancellationException)
    }

    private fun account(
        id: String,
        currency: Currency,
        name: String = id,
        archivedAt: Instant? = null
    ) = Account(
        id = id,
        name = name,
        type = AccountType.BANK,
        currency = currency,
        createdAt = T0,
        updatedAt = T0,
        archivedAt = archivedAt
    )

    private fun openingBalance(
        id: String,
        accountId: String,
        minorUnits: Long,
        currency: Currency,
        effectiveAt: Instant = T1,
        createdAt: Instant = T1
    ) = OpeningBalance(
        id = id,
        accountId = accountId,
        amount = Money(minorUnits, currency),
        effectiveAt = effectiveAt,
        createdAt = createdAt
    )

    private fun income(
        id: String,
        accountId: String,
        minorUnits: Long,
        currency: Currency,
        occurredAt: Instant = T1
    ) = IncomeTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = T0,
        destinationAccountId = accountId,
        amount = Money(minorUnits, currency),
        reportingRate = ReportingRateSnapshot(
            currency = currency,
            egpPerUnit = if (currency == Currency.EGP) BigDecimal.ONE else BigDecimal("50"),
            recordedAt = T0
        )
    )

    private fun expense(
        id: String,
        accountId: String,
        minorUnits: Long,
        currency: Currency,
        occurredAt: Instant = T1,
        voidedAt: Instant? = null,
        transferFeeForId: String? = null
    ) = ExpenseTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = T0,
        voidedAt = voidedAt,
        sourceAccountId = accountId,
        amount = Money(minorUnits, currency),
        categoryId = "cat",
        transferFeeForId = transferFeeForId,
        reportingRate = ReportingRateSnapshot(
            currency = currency,
            egpPerUnit = if (currency == Currency.EGP) BigDecimal.ONE else BigDecimal("50"),
            recordedAt = T0
        )
    )

    private class FakeAccountRepository(
        var allFlow: Flow<List<Account>> = emptyFlow()
    ) : AccountRepository {
        var observeAllCalls = 0
        var observeActiveCalls = 0

        override fun observeAll(): Flow<List<Account>> {
            observeAllCalls++
            return allFlow
        }

        override fun observeActive(): Flow<List<Account>> {
            observeActiveCalls++
            return emptyFlow()
        }

        override suspend fun getById(id: String): Account? = null

        override suspend fun create(account: Account) = Unit

        override suspend fun updateName(id: String, name: String, updatedAt: Instant) = Unit

        override suspend fun archive(id: String, archivedAt: Instant) = Unit

        override suspend fun unarchive(id: String, unarchivedAt: Instant) = Unit
    }

    private class FakeTransactionRepository(
        var allFlow: Flow<List<Transaction>> = emptyFlow()
    ) : TransactionRepository {
        var observeAllCalls = 0
        var observeForAccountCalls = 0

        override fun observeAll(): Flow<List<Transaction>> {
            observeAllCalls++
            return allFlow
        }

        override fun observeForAccount(accountId: String): Flow<List<Transaction>> {
            observeForAccountCalls++
            return emptyFlow()
        }

        override suspend fun getById(id: String): Transaction? = null

        override suspend fun create(transaction: Transaction) = Unit

        override suspend fun createTransferWithFee(
            transfer: TransferTransaction,
            fee: ExpenseTransaction?
        ) = Unit

        override suspend fun void(id: String, voidedAt: Instant) = Unit
    }

    private class FakeOpeningBalanceRepository(
        var allFlow: Flow<List<OpeningBalance>> = emptyFlow()
    ) : OpeningBalanceRepository {
        var observeAllCalls = 0
        var getByIdCalls = 0
        var getByAccountIdCalls = 0

        override fun observeAll(): Flow<List<OpeningBalance>> {
            observeAllCalls++
            return allFlow
        }

        override suspend fun getById(id: String): OpeningBalance? {
            getByIdCalls++
            return null
        }

        override suspend fun getByAccountId(accountId: String): OpeningBalance? {
            getByAccountIdCalls++
            return null
        }

        override suspend fun create(openingBalance: OpeningBalance) = Unit
    }

    private companion object {
        val T0: Instant = Instant.parse("2026-12-01T00:00:00Z")
        val T1: Instant = Instant.parse("2026-12-05T10:00:00Z")
        val T2: Instant = Instant.parse("2026-12-10T10:00:00Z")
        val T3: Instant = Instant.parse("2026-12-15T10:00:00Z")
    }
}
