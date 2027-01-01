package com.ward.expensetracker.feature.transactions.data.repository

import androidx.room3.Room
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.dataspace.TestDataSpaceFactory
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.TransferRateSnapshot
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.domain.usecase.CalculateAccountBalancesUseCase
import com.ward.expensetracker.domain.usecase.CalculateFinancialSummaryUseCase
import com.ward.expensetracker.feature.accounts.data.local.toEntity as accountToEntity
import com.ward.expensetracker.feature.categories.data.local.toEntity as categoryToEntity
import com.ward.expensetracker.feature.transactions.domain.repository.ReferencedAccountArchivedException
import com.ward.expensetracker.feature.transactions.domain.repository.ReferencedAccountNotFoundException
import com.ward.expensetracker.feature.transactions.domain.repository.ReferencedCategoryArchivedException
import com.ward.expensetracker.feature.transactions.domain.repository.ReferencedCategoryNotFoundException
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionAlreadyExistsException
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionCategoryTypeMismatchException
import com.ward.expensetracker.feature.transactions.domain.repository.TransferFeeCurrencyMismatchException
import com.ward.expensetracker.feature.transactions.domain.repository.TransferFeeParentMismatchException
import com.ward.expensetracker.feature.transactions.domain.repository.TransferFeeSourceAccountMismatchException
import java.math.BigDecimal
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class RoomTransactionRepositoryAtomicTransferFeeTest {
    private lateinit var database: ExpenseTrackerDatabase
    private lateinit var repository: RoomTransactionRepository
    private val accounts = listOf(
        account("cash", Currency.EGP),
        account("bank", Currency.EGP),
        account("usd", Currency.USD),
        account("archived", Currency.EGP, archived = true)
    )

    @Before
    fun setUp() = runBlocking {
        database = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        ).setDriver(AndroidSQLiteDriver()).build()
        repository = RoomTransactionRepository(TestDataSpaceFactory.forDatabase(database))
        accounts.forEach { database.accountDao().insert(it.accountToEntity()) }
        listOf(
            category("income", CategoryType.INCOME),
            category("expense", CategoryType.EXPENSE),
            category("archived-expense", CategoryType.EXPENSE, archived = true)
        ).forEach { database.categoryDao().insert(it.categoryToEntity()) }
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun createTransferWithFeePersistsTransferWithoutFee() = runBlocking {
        val transfer = transfer()

        repository.createTransferWithFee(transfer, null)

        assertEquals(listOf(transfer), repository.observeAll().first())
        assertEquals(transfer, repository.getById(transfer.id))
    }

    @Test
    fun createTransferWithFeePersistsTransferAndFeeAtomically() = runBlocking {
        val transfer = transfer()
        val fee = fee()

        repository.createTransferWithFee(transfer, fee)

        assertEquals(transfer, repository.getById(transfer.id))
        assertEquals(fee, repository.getById(fee.id))
        assertEquals(2, repository.observeAll().first().size)
    }

    @Test
    fun duplicateTransferOrDuplicateFeeRollsBackEverything() = runBlocking {
        val existing = transfer(id = "existing-tx")
        repository.create(existing)

        assertThrows(TransactionAlreadyExistsException::class.java) {
            runBlocking { repository.createTransferWithFee(transfer(id = "existing-tx"), fee(parentId = "existing-tx")) }
        }
        assertEquals(1, repository.observeAll().first().size)

        assertThrows(TransactionAlreadyExistsException::class.java) {
            runBlocking { repository.createTransferWithFee(transfer(id = "new-tx"), fee(id = "existing-tx", parentId = "new-tx")) }
        }
        assertNull(repository.getById("new-tx"))
        assertEquals(1, repository.observeAll().first().size)
    }

    @Test
    fun invalidFeeReferencesOrMismatchesRollBackTransfer() = runBlocking {
        assertRejectedAndEmpty<TransferFeeParentMismatchException>(
            transfer(id = "t1"),
            fee(id = "f1", parentId = "other-transfer")
        )
        assertRejectedAndEmpty<TransferFeeParentMismatchException>(
            transfer(id = "t1"),
            fee(id = "f1", parentId = null)
        )
        assertRejectedAndEmpty<TransferFeeSourceAccountMismatchException>(
            transfer(id = "t1", source = "cash"),
            fee(id = "f1", parentId = "t1", source = "bank")
        )
        assertRejectedAndEmpty<TransferFeeCurrencyMismatchException>(
            transfer(id = "t1", source = "cash", sent = Money(1_000, Currency.EGP), received = Money(20, Currency.USD)),
            fee(id = "f1", parentId = "t1", source = "cash", amount = Money(50, Currency.USD))
        )
        assertRejectedAndEmpty<ReferencedCategoryNotFoundException>(
            transfer(id = "t1"),
            fee(id = "f1", parentId = "t1", categoryId = "missing")
        )
        assertRejectedAndEmpty<ReferencedCategoryArchivedException>(
            transfer(id = "t1"),
            fee(id = "f1", parentId = "t1", categoryId = "archived-expense")
        )
        assertRejectedAndEmpty<TransactionCategoryTypeMismatchException>(
            transfer(id = "t1"),
            fee(id = "f1", parentId = "t1", categoryId = "income")
        )
        assertRejectedAndEmpty<ReferencedAccountNotFoundException>(
            transfer(id = "t1", source = "missing"),
            fee(id = "f1", parentId = "t1", source = "missing")
        )
        assertRejectedAndEmpty<ReferencedAccountArchivedException>(
            transfer(id = "t1", source = "archived"),
            fee(id = "f1", parentId = "t1", source = "archived")
        )
    }

    @Test
    fun injectedSqliteFailureOnFeeInsertRollsBackTransfer() = runBlocking {
        val armed = AtomicBoolean(false)
        val insertCount = AtomicInteger(0)
        val driver = InterceptingDriver(AndroidSQLiteDriver()) { sql, connection ->
            if (armed.get() && sql.contains("INSERT", ignoreCase = true) && sql.contains("transactions", ignoreCase = true)) {
                val count = insertCount.incrementAndGet()
                if (count == 2) {
                    assertTrue("Expected active write transaction during fee insert", connection.inTransaction())
                    throw IllegalStateException("Injected SQLite failure during fee insert")
                }
            }
        }
        val db = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        ).setDriver(driver).build()
        try {
            accounts.forEach { db.accountDao().insert(it.accountToEntity()) }
            db.categoryDao().insert(category("expense", CategoryType.EXPENSE).categoryToEntity())
            val repo = RoomTransactionRepository(TestDataSpaceFactory.forDatabase(db))

            armed.set(true)
            val error = assertThrows(IllegalStateException::class.java) {
                runBlocking { repo.createTransferWithFee(transfer(), fee()) }
            }
            assertEquals("Injected SQLite failure during fee insert", error.message)
            assertEquals(2, insertCount.get())
            assertTrue("Expected transfer insert rolled back", repo.observeAll().first().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun cancellationAfterTransferInsertPropagatesAndRollsBackTransfer() = runBlocking {
        val armed = AtomicBoolean(false)
        val insertCount = AtomicInteger(0)
        var job: kotlinx.coroutines.Job? = null
        val driver = InterceptingDriver(AndroidSQLiteDriver()) { sql, connection ->
            if (armed.get() && sql.contains("INSERT", ignoreCase = true) && sql.contains("transactions", ignoreCase = true)) {
                val count = insertCount.incrementAndGet()
                if (count == 2) {
                    assertTrue("Expected active write transaction during cancellation", connection.inTransaction())
                    job?.cancel()
                    throw CancellationException("Cancelled after transfer insert before fee insert")
                }
            }
        }
        val db = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        ).setDriver(driver).build()
        try {
            accounts.forEach { db.accountDao().insert(it.accountToEntity()) }
            db.categoryDao().insert(category("expense", CategoryType.EXPENSE).categoryToEntity())
            val repo = RoomTransactionRepository(TestDataSpaceFactory.forDatabase(db))

            armed.set(true)
            var propagated = false
            job = launch {
                try {
                    repo.createTransferWithFee(transfer(), fee())
                } catch (e: CancellationException) {
                    propagated = true
                    throw e
                }
            }
            job.join()

            assertTrue("Expected CancellationException to propagate", propagated)
            assertTrue(job.isCancelled)
            assertEquals(2, insertCount.get())
            assertTrue("Expected transfer rolled back after cancellation", repo.observeAll().first().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun balancesAndSummaryReflectTransferAndFeeAndVoidingParentExcludesFeeWithoutMutatingFeeRow() = runBlocking {
        val transfer = transfer(
            id = "t-calc",
            source = "cash",
            destination = "bank",
            sent = Money(10_000L, Currency.EGP),
            received = Money(10_000L, Currency.EGP)
        )
        val fee = fee(
            id = "f-calc",
            parentId = "t-calc",
            source = "cash",
            amount = Money(250L, Currency.EGP)
        )

        repository.createTransferWithFee(transfer, fee)

        val balancesUseCase = CalculateAccountBalancesUseCase()
        val summaryUseCase = CalculateFinancialSummaryUseCase()
        val activeTxs = repository.observeAll().first()

        val activeBalances = balancesUseCase(accounts, activeTxs)
        assertEquals(-10_250L, activeBalances.balancesByAccountId.getValue("cash").minorUnits)
        assertEquals(10_000L, activeBalances.balancesByAccountId.getValue("bank").minorUnits)

        val activeSummary = summaryUseCase(
            transactions = activeTxs,
            periodStartInclusive = instant.minusSeconds(60),
            periodEndExclusive = instant.plusSeconds(60)
        )
        assertEquals(0L, activeSummary.totalIncomeEgp.minorUnits)
        assertEquals(250L, activeSummary.totalExpenseEgp.minorUnits)
        assertEquals(1, activeSummary.transactionCount)

        // Voiding parent transfer excludes linked fee from balances and summaries,
        // while keeping the fee DB row completely unchanged (voidedAt stays null).
        val voidedAt = instant.plusSeconds(120)
        repository.void(transfer.id, voidedAt)

        val storedFee = repository.getById(fee.id) as ExpenseTransaction
        assertNull(storedFee.voidedAt)
        assertEquals(fee, storedFee)

        val afterVoidTxs = repository.observeAll().first()
        val voidedBalances = balancesUseCase(accounts, afterVoidTxs)
        assertEquals(0L, voidedBalances.balancesByAccountId.getValue("cash").minorUnits)
        assertEquals(0L, voidedBalances.balancesByAccountId.getValue("bank").minorUnits)

        val voidedSummary = summaryUseCase(
            transactions = afterVoidTxs,
            periodStartInclusive = instant.minusSeconds(60),
            periodEndExclusive = instant.plusSeconds(60)
        )
        assertEquals(0L, voidedSummary.totalExpenseEgp.minorUnits)
        assertEquals(0, voidedSummary.transactionCount)
    }

    private inline fun <reified T : Throwable> assertRejectedAndEmpty(
        transfer: TransferTransaction,
        fee: ExpenseTransaction?
    ) {
        assertThrows(T::class.java) {
            runBlocking { repository.createTransferWithFee(transfer, fee) }
        }
        runBlocking {
            assertTrue("Expected empty transactions after rollback", repository.observeAll().first().isEmpty())
        }
    }

    private fun account(id: String, currency: Currency, archived: Boolean = false) = Account(
        id = id,
        name = id,
        type = AccountType.CASH,
        currency = currency,
        createdAt = instant,
        updatedAt = if (archived) instant.plusSeconds(1) else instant,
        archivedAt = if (archived) instant.plusSeconds(1) else null
    )

    private fun category(id: String, type: CategoryType, archived: Boolean = false) = Category(
        id = id,
        name = id,
        type = type,
        createdAt = instant,
        updatedAt = if (archived) instant.plusSeconds(1) else instant,
        archivedAt = if (archived) instant.plusSeconds(1) else null
    )

    private fun transfer(
        id: String = "transfer",
        source: String = "cash",
        destination: String = "usd",
        sent: Money = Money(1_000, Currency.EGP),
        received: Money = Money(30, Currency.USD)
    ) = TransferTransaction(
        id = id,
        occurredAt = instant,
        createdAt = instant,
        sourceAccountId = source,
        destinationAccountId = destination,
        sentAmount = sent,
        receivedAmount = received,
        appliedRate = if (sent.currency == received.currency) null else TransferRateSnapshot(
            fromCurrency = sent.currency,
            toCurrency = received.currency,
            toPerFrom = BigDecimal("0.03"),
            appliedAt = instant
        )
    )

    private fun fee(
        id: String = "fee",
        parentId: String? = "transfer",
        source: String = "cash",
        amount: Money = Money(10, Currency.EGP),
        categoryId: String = "expense"
    ) = ExpenseTransaction(
        id = id,
        occurredAt = instant,
        createdAt = instant,
        sourceAccountId = source,
        amount = amount,
        categoryId = categoryId,
        reportingRate = ReportingRateSnapshot(
            currency = amount.currency,
            egpPerUnit = if (amount.currency == Currency.EGP) BigDecimal.ONE else BigDecimal("50"),
            recordedAt = instant
        ),
        transferFeeForId = parentId
    )

    private class InterceptingDriver(
        private val delegate: SQLiteDriver,
        private val onBeforeStep: (String, SQLiteConnection) -> Unit
    ) : SQLiteDriver {
        override fun open(fileName: String): SQLiteConnection {
            val raw = delegate.open(fileName)
            return object : SQLiteConnection by raw {
                override fun prepare(sql: String): SQLiteStatement {
                    val stmt = raw.prepare(sql)
                    return object : SQLiteStatement by stmt {
                        override fun step(): Boolean {
                            onBeforeStep(sql, raw)
                            return stmt.step()
                        }
                    }
                }
            }
        }
    }

    private companion object {
        val instant: Instant = Instant.parse("2026-12-16T10:00:00Z")
    }
}
