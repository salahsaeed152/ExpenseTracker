package com.ward.expensetracker.feature.transactions.data.local

import androidx.room3.Room
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.TransferRateSnapshot
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.feature.accounts.data.local.toEntity as accountToEntity
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class TransactionDaoTest {
    private lateinit var database: ExpenseTrackerDatabase
    private lateinit var dao: TransactionDao

    @Before
    fun setUp() = runBlocking {
        database = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        )
            .setDriver(AndroidSQLiteDriver())
            .build()
        dao = database.transactionDao()
        listOf(
            account("cash", Currency.EGP),
            account("bank", Currency.EGP),
            account("usd", Currency.USD)
        ).forEach { database.accountDao().insert(it.accountToEntity()) }
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun persistsAndObservesEveryTransactionSubtypeAndTransferFee() = runBlocking {
        val income = IncomeTransaction(
            id = "income",
            occurredAt = instant,
            createdAt = instant,
            destinationAccountId = "cash",
            amount = Money(12_345L, Currency.EGP),
            reportingRate = reportingRate(Currency.EGP, "1")
        )
        val transfer = TransferTransaction(
            id = "transfer",
            occurredAt = instant.plusSeconds(1),
            createdAt = instant,
            sourceAccountId = "cash",
            destinationAccountId = "usd",
            sentAmount = Money(1_000L, Currency.EGP),
            receivedAmount = Money(30L, Currency.USD),
            appliedRate = TransferRateSnapshot(
                fromCurrency = Currency.EGP,
                toCurrency = Currency.USD,
                toPerFrom = BigDecimal("0.03"),
                appliedAt = instant
            )
        )
        val expense = ExpenseTransaction(
            id = "fee",
            occurredAt = instant.plusSeconds(2),
            createdAt = instant,
            sourceAccountId = "cash",
            amount = Money(25L, Currency.EGP),
            categoryId = "bank-fees",
            reportingRate = reportingRate(Currency.EGP, "1"),
            transferFeeForId = "transfer"
        )
        val regularExpense = ExpenseTransaction(
            id = "expense",
            occurredAt = instant.plusSeconds(3),
            createdAt = instant,
            sourceAccountId = "cash",
            amount = Money(500L, Currency.EGP),
            categoryId = "food",
            reportingRate = reportingRate(Currency.EGP, "1")
        )

        listOf(income, transfer, expense, regularExpense).forEach { dao.insert(it.toEntity()) }

        assertEquals(income, dao.findById("income")?.toDomain())
        assertEquals(transfer, dao.findById("transfer")?.toDomain())
        assertEquals(expense, dao.findById("fee")?.toDomain())
        assertEquals(regularExpense, dao.findById("expense")?.toDomain())
        assertEquals(
            listOf("expense", "fee", "transfer", "income"),
            dao.observeAll().first().map { it.id }
        )
        assertEquals(
            listOf("expense", "fee", "transfer", "income"),
            dao.observeForAccount("cash").first().map { it.id }
        )
    }

    @Test
    fun voidUpdatesOnlyVoidTimestampAndCannotVoidTwiceOrBeforeCreation() = runBlocking {
        val original = transfer().toEntity()
        dao.insert(original)

        assertEquals(0, dao.voidTransaction("transfer", instant.minusMillis(1).toEpochMilli()))
        assertEquals(1, dao.voidTransaction("transfer", instant.plusMillis(1).toEpochMilli()))
        assertEquals(0, dao.voidTransaction("transfer", instant.plusMillis(2).toEpochMilli()))
        assertEquals(original.copy(voidedAtUtc = instant.plusMillis(1).toEpochMilli()), dao.findById("transfer"))
    }

    @Test
    fun transferFeeReferenceMustBeUnique() {
        runBlocking {
            dao.insert(transfer().toEntity())
            dao.insert(fee("fee-1").toEntity())

            assertThrows(RuntimeException::class.java) {
                runBlocking { dao.insert(fee("fee-2").toEntity()) }
            }
        }
    }

    @Test
    fun accountCannotBeDeletedWhileReferencedByTransaction() = runBlocking {
        dao.insert(transfer().toEntity())

        assertThrows(RuntimeException::class.java) {
            runBlocking {
                database.useWriterConnection { connection ->
                    connection.usePrepared("DELETE FROM accounts WHERE id = 'cash'") { it.step() }
                }
            }
        }
        assertEquals("cash", database.accountDao().findById("cash")?.id)
    }

    @Test
    fun archivingReferencedAccountPreservesTransactionHistory() = runBlocking {
        dao.insert(transfer().toEntity())

        assertEquals(1, database.accountDao().archive("cash", instant.plusSeconds(1).toEpochMilli()))
        assertEquals("transfer", dao.findById("transfer")?.id)
        assertEquals("cash", database.accountDao().findById("cash")?.id)
    }

    @Test
    fun mapperRejectsUnknownTypeCurrencyAndMalformedSubtypeFields() {
        val valid = income().toEntity()

        assertThrows(IllegalStateException::class.java) {
            valid.copy(transactionType = "FUTURE_TYPE").toDomain()
        }
        assertThrows(IllegalStateException::class.java) {
            valid.copy(amountCurrencyCode = "XXX").toDomain()
        }
        assertThrows(IllegalStateException::class.java) {
            valid.copy(amountMinorUnits = null).toDomain()
        }
        assertThrows(IllegalStateException::class.java) {
            valid.copy(sourceAccountId = "cash").toDomain()
        }
        assertThrows(IllegalStateException::class.java) {
            valid.copy(reportingEgpPerUnit = "1E+1").toDomain()
        }
        assertThrows(IllegalStateException::class.java) {
            transfer().toEntity().copy(transferRateAppliedAtUtc = null).toDomain()
        }
    }

    private fun account(id: String, currency: Currency) = Account(
        id = id,
        name = id,
        type = AccountType.CASH,
        currency = currency,
        createdAt = instant,
        updatedAt = instant
    )

    private fun income() = IncomeTransaction(
        id = "income",
        occurredAt = instant,
        createdAt = instant,
        destinationAccountId = "cash",
        amount = Money(100L, Currency.EGP),
        reportingRate = reportingRate(Currency.EGP, "1")
    )

    private fun transfer() = TransferTransaction(
        id = "transfer",
        occurredAt = instant,
        createdAt = instant,
        sourceAccountId = "cash",
        destinationAccountId = "usd",
        sentAmount = Money(1_000L, Currency.EGP),
        receivedAmount = Money(30L, Currency.USD),
        appliedRate = TransferRateSnapshot(
            Currency.EGP,
            Currency.USD,
            BigDecimal("0.03"),
            instant
        )
    )

    private fun fee(id: String) = ExpenseTransaction(
        id = id,
        occurredAt = instant,
        createdAt = instant,
        sourceAccountId = "cash",
        amount = Money(5L, Currency.EGP),
        categoryId = "bank-fees",
        reportingRate = reportingRate(Currency.EGP, "1"),
        transferFeeForId = "transfer"
    )

    private fun reportingRate(currency: Currency, rate: String) = ReportingRateSnapshot(
        currency = currency,
        egpPerUnit = BigDecimal(rate),
        recordedAt = instant
    )

    private companion object {
        val instant = Instant.parse("2026-12-16T10:00:00Z")
    }
}
