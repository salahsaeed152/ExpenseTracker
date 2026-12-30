package com.ward.expensetracker.feature.transactions.domain.usecase

import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class TransactionUseCasesTest {
    @Test
    fun observeAllTransactionsDelegatesAndPreservesFlowEmissions() = runBlocking {
        val first = listOf(transaction(id = "first"))
        val second = listOf(transaction(id = "first"), transaction(id = "second"))
        val fake = FakeTransactionRepository().apply {
            allTransactionsFlow = flowOf(first, second)
        }
        val useCase = ObserveAllTransactionsUseCase(fake)

        val resultFlow = useCase()

        assertSame(fake.allTransactionsFlow, resultFlow)
        assertEquals(listOf(first, second), resultFlow.toList())
        assertEquals(1, fake.observeAllCalls)
    }

    @Test
    fun observeTransactionsForAccountForwardsIdAndPreservesFlowEmissions() = runBlocking {
        val entries = listOf(transaction())
        val fake = FakeTransactionRepository().apply {
            accountTransactionsFlow = flowOf(emptyList(), entries)
        }
        val useCase = ObserveTransactionsForAccountUseCase(fake)

        val resultFlow = useCase("cash")

        assertSame(fake.accountTransactionsFlow, resultFlow)
        assertEquals(listOf(emptyList<Transaction>(), entries), resultFlow.toList())
        assertEquals("cash", fake.observedAccountId)
        assertEquals(1, fake.observeForAccountCalls)
    }

    @Test
    fun getTransactionByIdForwardsIdAndPreservesNullableResult() = runBlocking {
        val fake = FakeTransactionRepository()
        val useCase = GetTransactionByIdUseCase(fake)

        assertNull(useCase("missing"))
        assertEquals("missing", fake.lookedUpId)

        fake.transactionResult = transaction()
        assertEquals(fake.transactionResult, useCase("transaction-1"))
        assertEquals("transaction-1", fake.lookedUpId)
    }

    @Test
    fun createTransactionForwardsTransaction() = runBlocking {
        val fake = FakeTransactionRepository()
        val expected = transaction()

        CreateTransactionUseCase(fake)(expected)

        assertEquals(expected, fake.createdTransaction)
        assertEquals(1, fake.createCalls)
    }

    @Test
    fun createTransferWithFeeForwardsTransferAndOptionalFee() = runBlocking {
        val fake = FakeTransactionRepository()
        val transfer = TransferTransaction(
            id = "transfer-1",
            occurredAt = timestamp,
            createdAt = timestamp,
            sourceAccountId = "cash",
            destinationAccountId = "bank",
            sentAmount = Money(1_000, Currency.EGP),
            receivedAmount = Money(1_000, Currency.EGP)
        )
        val fee = ExpenseTransaction(
            id = "fee-1",
            occurredAt = timestamp,
            createdAt = timestamp,
            sourceAccountId = "cash",
            categoryId = "seed-expense-fees",
            amount = Money(25, Currency.EGP),
            reportingRate = ReportingRateSnapshot(
                currency = Currency.EGP,
                egpPerUnit = BigDecimal.ONE,
                recordedAt = timestamp
            ),
            transferFeeForId = "transfer-1"
        )

        CreateTransferWithFeeUseCase(fake)(transfer, fee)

        assertEquals(1, fake.createTransferWithFeeCalls)
        assertEquals(transfer, fake.createdTransfer)
        assertEquals(fee, fake.createdFee)

        CreateTransferWithFeeUseCase(fake)(transfer, null)

        assertEquals(2, fake.createTransferWithFeeCalls)
        assertEquals(transfer, fake.createdTransfer)
        assertNull(fake.createdFee)
    }

    @Test
    fun createTransferWithFeePropagatesExceptionsUnchanged() {
        val failure = IllegalStateException("transfer fee failure")
        val fake = FakeTransactionRepository().apply {
            createTransferWithFeeFailure = failure
        }
        val transfer = TransferTransaction(
            id = "transfer-1",
            occurredAt = timestamp,
            createdAt = timestamp,
            sourceAccountId = "cash",
            destinationAccountId = "bank",
            sentAmount = Money(1_000, Currency.EGP),
            receivedAmount = Money(1_000, Currency.EGP)
        )

        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { CreateTransferWithFeeUseCase(fake)(transfer, null) }
        })
    }

    @Test
    fun voidTransactionForwardsIdAndTimestamp() = runBlocking {
        val fake = FakeTransactionRepository()
        val voidedAt = timestamp.plusSeconds(10)

        VoidTransactionUseCase(fake)("transaction-1", voidedAt)

        assertEquals("transaction-1", fake.voidedId)
        assertEquals(voidedAt, fake.voidedAt)
        assertEquals(1, fake.voidCalls)
    }

    @Test
    fun oneTimeOperationExceptionsPropagateUnchanged() {
        val failure = IllegalStateException("repository failure")
        val fake = FakeTransactionRepository().apply {
            lookupFailure = failure
            createFailure = failure
            voidFailure = failure
        }

        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { GetTransactionByIdUseCase(fake)("transaction-1") }
        })
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { CreateTransactionUseCase(fake)(transaction()) }
        })
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { VoidTransactionUseCase(fake)("transaction-1", timestamp) }
        })
    }

    @Test
    fun observationFlowErrorsPropagateUnchangedWhenCollected() {
        val failure = IllegalStateException("observation failure")
        val fake = FakeTransactionRepository().apply {
            allTransactionsFlow = flow { throw failure }
            accountTransactionsFlow = flow { throw failure }
        }

        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { ObserveAllTransactionsUseCase(fake)().toList() }
        })
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { ObserveTransactionsForAccountUseCase(fake)("cash").toList() }
        })
    }

    private fun transaction(id: String = "transaction-1") = IncomeTransaction(
        id = id,
        occurredAt = timestamp,
        createdAt = timestamp,
        destinationAccountId = "cash",
        amount = Money(125, Currency.EGP),
        reportingRate = ReportingRateSnapshot(
            currency = Currency.EGP,
            egpPerUnit = BigDecimal.ONE,
            recordedAt = timestamp
        )
    )

    private class FakeTransactionRepository : TransactionRepository {
        var allTransactionsFlow: Flow<List<Transaction>> = emptyFlow()
        var accountTransactionsFlow: Flow<List<Transaction>> = emptyFlow()
        var transactionResult: Transaction? = null

        var observeAllCalls = 0
        var observeForAccountCalls = 0
        var createCalls = 0
        var createTransferWithFeeCalls = 0
        var voidCalls = 0

        var observedAccountId: String? = null
        var lookedUpId: String? = null
        var createdTransaction: Transaction? = null
        var createdTransfer: TransferTransaction? = null
        var createdFee: ExpenseTransaction? = null
        var voidedId: String? = null
        var voidedAt: Instant? = null

        var lookupFailure: RuntimeException? = null
        var createFailure: RuntimeException? = null
        var createTransferWithFeeFailure: RuntimeException? = null
        var voidFailure: RuntimeException? = null

        override fun observeAll(): Flow<List<Transaction>> {
            observeAllCalls++
            return allTransactionsFlow
        }

        override fun observeForAccount(accountId: String): Flow<List<Transaction>> {
            observeForAccountCalls++
            observedAccountId = accountId
            return accountTransactionsFlow
        }

        override suspend fun getById(id: String): Transaction? {
            lookedUpId = id
            lookupFailure?.let { throw it }
            return transactionResult
        }

        override suspend fun create(transaction: Transaction) {
            createCalls++
            createFailure?.let { throw it }
            createdTransaction = transaction
        }

        override suspend fun createTransferWithFee(
            transfer: TransferTransaction,
            fee: ExpenseTransaction?
        ) {
            createTransferWithFeeCalls++
            createTransferWithFeeFailure?.let { throw it }
            createdTransfer = transfer
            createdFee = fee
        }

        override suspend fun void(id: String, voidedAt: Instant) {
            voidCalls++
            voidFailure?.let { throw it }
            voidedId = id
            this.voidedAt = voidedAt
        }
    }

    private companion object {
        val timestamp: Instant = Instant.parse("2026-12-16T10:00:00Z")
    }
}
