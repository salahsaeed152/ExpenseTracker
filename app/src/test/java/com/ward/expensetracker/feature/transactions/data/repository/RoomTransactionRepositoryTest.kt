package com.ward.expensetracker.feature.transactions.data.repository

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.dataspace.TestDataSpaceFactory
import com.ward.expensetracker.domain.model.*
import com.ward.expensetracker.feature.accounts.data.local.toEntity as accountToEntity
import com.ward.expensetracker.feature.categories.data.local.toEntity as categoryToEntity
import com.ward.expensetracker.feature.transactions.data.local.toDomain
import com.ward.expensetracker.feature.transactions.data.local.toEntity
import com.ward.expensetracker.feature.transactions.domain.repository.*
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class RoomTransactionRepositoryTest {
    private lateinit var database: ExpenseTrackerDatabase
    private lateinit var repository: RoomTransactionRepository

    @Before
    fun setUp() = runBlocking {
        database = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        ).setDriver(AndroidSQLiteDriver()).build()
        repository = RoomTransactionRepository(TestDataSpaceFactory.forDatabase(database))
        listOf(
            account("cash", Currency.EGP),
            account("bank", Currency.EGP),
            account("usd", Currency.USD),
            account("archived", Currency.EGP, archived = true)
        ).forEach { database.accountDao().insert(it.accountToEntity()) }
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
    fun createsIncomeWithOptionalCategoryAndExpenseAndTransfer() = runBlocking {
        val incomeWithoutCategory = income(id = "income-no-category")
        val incomeWithCategory = income(id = "income-category", categoryId = "income")
        val expense = expense()
        val transfer = transfer()

        repository.create(incomeWithoutCategory)
        repository.create(incomeWithCategory)
        repository.create(expense)
        repository.create(transfer)

        assertEquals(incomeWithoutCategory, repository.getById(incomeWithoutCategory.id))
        assertEquals(incomeWithCategory, repository.getById(incomeWithCategory.id))
        assertEquals(expense, repository.getById(expense.id))
        assertEquals(transfer, repository.getById(transfer.id))
    }

    @Test
    fun duplicateTransactionIdIsRejectedWithoutReplacingOriginal() = runBlocking {
        val original = income()
        repository.create(original)

        assertThrows(TransactionAlreadyExistsException::class.java) {
            runBlocking { repository.create(income(amount = Money(200, Currency.EGP))) }
        }
        assertEquals(original, repository.getById(original.id))
    }

    @Test
    fun missingAndArchivedAccountsRejectCreationWithoutInsert() {
        assertCreateRejected<ReferencedAccountNotFoundException>(income(destination = "missing"))
        assertCreateRejected<ReferencedAccountArchivedException>(income(destination = "archived"))
        assertCreateRejected<ReferencedAccountNotFoundException>(expense(source = "missing"))
        assertCreateRejected<ReferencedAccountArchivedException>(expense(source = "archived"))
        assertCreateRejected<ReferencedAccountNotFoundException>(transfer(source = "missing"))
        assertCreateRejected<ReferencedAccountArchivedException>(transfer(source = "archived"))
        assertCreateRejected<ReferencedAccountNotFoundException>(transfer(destination = "missing"))
        assertCreateRejected<ReferencedAccountArchivedException>(transfer(destination = "archived"))
    }

    @Test
    fun accountCurrencyMustMatchEveryTransactionAmount() {
        assertCreateRejected<TransactionAccountCurrencyMismatchException>(
            income(amount = Money(100, Currency.USD))
        )
        assertCreateRejected<TransactionAccountCurrencyMismatchException>(
            expense(amount = Money(100, Currency.USD))
        )
        assertCreateRejected<TransactionAccountCurrencyMismatchException>(
            transfer(sent = Money(30, Currency.USD), received = Money(30, Currency.USD))
        )
        assertCreateRejected<TransactionAccountCurrencyMismatchException>(
            transfer(received = Money(1_000, Currency.EGP))
        )
    }

    @Test
    fun categoriesAreOptionalOnlyForIncomeAndMustBeActiveAndCorrectType() {
        assertCreateRejected<ReferencedCategoryNotFoundException>(income(categoryId = "missing"))
        assertCreateRejected<ReferencedCategoryArchivedException>(
            expense(categoryId = "archived-expense")
        )
        assertCreateRejected<TransactionCategoryTypeMismatchException>(
            income(categoryId = "expense")
        )
        assertCreateRejected<TransactionCategoryTypeMismatchException>(
            expense(categoryId = "income")
        )
    }

    @Test
    fun transferFeeRequiresExistingTransferParent() = runBlocking {
        assertCreateRejected<TransferFeeParentNotFoundException>(fee(parentId = "missing"))
        repository.create(income(id = "income-parent"))
        assertCreateRejected<TransferFeeParentIsNotTransferException>(fee(parentId = "income-parent"))
    }

    @Test
    fun transferFeeRequiresActiveParentMatchingSourceAndCurrency() = runBlocking {
        repository.create(transfer())
        assertCreateRejected<TransferFeeSourceAccountMismatchException>(fee(source = "bank"))
        assertCreateRejected<TransferFeeCurrencyMismatchException>(
            fee(amount = Money(10, Currency.USD))
        )

        repository.void("transfer", instant.plusSeconds(1))
        assertCreateRejected<TransferFeeParentVoidedException>(fee(id = "late-fee"))
    }

    @Test
    fun transferFeeMustBeUnique() = runBlocking {
        repository.create(transfer())
        repository.create(fee())
        assertCreateRejected<TransferFeeAlreadyExistsException>(fee(id = "second-fee"))
    }

    @Test
    fun feeCategoryMustExistBeActiveAndBeExpenseType() = runBlocking {
        repository.create(transfer())
        assertCreateRejected<ReferencedCategoryNotFoundException>(fee(categoryId = "missing"))
        assertCreateRejected<ReferencedCategoryArchivedException>(
            fee(categoryId = "archived-expense")
        )
        assertCreateRejected<TransactionCategoryTypeMismatchException>(fee(categoryId = "income"))
    }

    @Test
    fun failedValidationLeavesNoTransactionInserted() {
        val invalid = expense(source = "missing")
        assertCreateRejected<ReferencedAccountNotFoundException>(invalid)
        assertNull(runBlocking { repository.getById(invalid.id) })
    }

    @Test
    fun observesTransactionsInDaoOrderAndLooksUpMissingTransaction() = runBlocking {
        val later = income(id = "later", occurredAt = instant.plusSeconds(1))
        val earlier = income(id = "earlier")
        repository.create(earlier)
        repository.create(later)

        assertEquals(listOf("later", "earlier"), repository.observeAll().first().map { it.id })
        assertEquals(listOf("later", "earlier"), repository.observeForAccount("cash").first().map { it.id })
        assertEquals(earlier, repository.getById("earlier"))
        assertNull(repository.getById("missing"))
    }

    @Test
    fun voidSucceedsAndChangesOnlyVoidedAt() = runBlocking {
        val original = transfer()
        repository.create(original)
        val voidedAt = instant.plusSeconds(5)

        repository.void(original.id, voidedAt)

        val stored = database.transactionDao().findById(original.id)!!
        assertEquals(original.toEntity().copy(voidedAtUtc = voidedAt.toEpochMilli()), stored)
        assertEquals(original.copy(voidedAt = voidedAt), stored.toDomain())
    }

    @Test
    fun voidDistinguishesMissingAlreadyVoidedAndInvalidTimestamp(): Unit = runBlocking {
        assertThrows(TransactionNotFoundException::class.java) {
            runBlocking { repository.void("missing", instant) }
        }
        repository.create(income())
        assertThrows(InvalidVoidTimestampException::class.java) {
            runBlocking { repository.void("income", instant.minusMillis(1)) }
        }
        assertEquals(null, repository.getById("income")?.voidedAt)

        repository.void("income", instant.plusSeconds(1))
        assertThrows(TransactionAlreadyVoidedException::class.java) {
            runBlocking { repository.void("income", instant.plusSeconds(2)) }
        }
        Unit
    }

    @Test
    fun transactionOperationsDoNotChangeAccountsOrCategories() = runBlocking {
        val accountBefore = database.accountDao().findById("cash")
        val categoryBefore = database.categoryDao().findById("expense")
        repository.create(expense())
        repository.void("expense", instant.plusSeconds(1))

        assertEquals(accountBefore, database.accountDao().findById("cash"))
        assertEquals(categoryBefore, database.categoryDao().findById("expense"))
    }

    private inline fun <reified T : Throwable> assertCreateRejected(transaction: Transaction) {
        assertThrows(T::class.java) { runBlocking { repository.create(transaction) } }
        assertNull(runBlocking { repository.getById(transaction.id) })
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

    private fun income(
        id: String = "income",
        destination: String = "cash",
        amount: Money = Money(100, Currency.EGP),
        categoryId: String? = null,
        occurredAt: Instant = instant
    ) = IncomeTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = instant,
        destinationAccountId = destination,
        amount = amount,
        categoryId = categoryId,
        reportingRate = reportingRate(amount.currency)
    )

    private fun expense(
        id: String = "expense",
        source: String = "cash",
        amount: Money = Money(50, Currency.EGP),
        categoryId: String = "expense"
    ) = ExpenseTransaction(
        id = id,
        occurredAt = instant,
        createdAt = instant,
        sourceAccountId = source,
        amount = amount,
        categoryId = categoryId,
        reportingRate = reportingRate(amount.currency)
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
        parentId: String = "transfer",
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
        reportingRate = reportingRate(amount.currency),
        transferFeeForId = parentId
    )

    private fun reportingRate(currency: Currency) = ReportingRateSnapshot(
        currency = currency,
        egpPerUnit = if (currency == Currency.EGP) BigDecimal.ONE else BigDecimal("50"),
        recordedAt = instant
    )

    private companion object {
        val instant: Instant = Instant.parse("2026-12-16T10:00:00Z")
    }
}
