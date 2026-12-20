package com.ward.expensetracker.feature.transactions.presentation.viewmodel

import androidx.lifecycle.ViewModelStore
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionNotFoundException
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import com.ward.expensetracker.feature.transactions.domain.usecase.ObserveAllTransactionsUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.ObserveTransactionsForAccountUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.VoidTransactionUseCase
import com.ward.expensetracker.feature.transactions.presentation.model.MoneyUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionUiModel
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TransactionsViewModelTest {
    private lateinit var dispatcher: TestDispatcher
    private lateinit var repository: FakeTransactionRepository
    private lateinit var viewModelStore: ViewModelStore

    @Before
    fun setUp() {
        dispatcher = StandardTestDispatcher()
        kotlinx.coroutines.Dispatchers.setMain(dispatcher)
        repository = FakeTransactionRepository()
        viewModelStore = ViewModelStore()
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        kotlinx.coroutines.Dispatchers.resetMain()
    }

    @Test
    fun startsLoadingAndMapsAllTransactionEmissions() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertTrue(viewModel.uiState.value.isLoading)
        assertEquals(false, viewModel.uiState.value.hasObservedTransactions)
        runCurrent()

        val first = transaction()
        repository.allTransactions.emit(listOf(first))
        runCurrent()

        assertEquals(false, viewModel.uiState.value.isLoading)
        assertEquals(true, viewModel.uiState.value.hasObservedTransactions)
        val mapped = viewModel.uiState.value.transactions.single() as TransactionUiModel.Income
        assertEquals(first.id, mapped.id)
        assertEquals(MoneyUiModel(125, Currency.EGP), mapped.amount)

        repository.allTransactions.emit(listOf(first, transaction(id = "second")))
        runCurrent()
        assertEquals(listOf("transaction-1", "second"), viewModel.uiState.value.transactions.map { it.id })
    }

    @Test
    fun accountFilterSwitchCancelsPreviousStreamAndPreservesItemsDuringLoading() = runTest(dispatcher) {
        repository.allFlow = flow {
            try {
                emit(listOf(transaction()))
                awaitCancellation()
            } finally {
                repository.allCancellationCount++
            }
        }
        val accountFlow = MutableSharedFlow<List<Transaction>>(extraBufferCapacity = 1)
        repository.accountFlows["cash"] = accountFlow
        val viewModel = viewModel()
        runCurrent()

        viewModel.setAccountFilter("cash")
        runCurrent()

        assertEquals(1, repository.allCancellationCount)
        assertEquals("cash", viewModel.uiState.value.selectedAccountId)
        assertTrue(viewModel.uiState.value.isLoading)
        assertEquals(listOf("transaction-1"), viewModel.uiState.value.transactions.map { it.id })
        accountFlow.emit(listOf(transaction(id = "filtered")))
        runCurrent()
        assertEquals(listOf("filtered"), viewModel.uiState.value.transactions.map { it.id })
    }

    @Test
    fun emptyFilterEmissionIsLoadedAndCanSwitchBackToAll() = runTest(dispatcher) {
        val selected = MutableSharedFlow<List<Transaction>>(extraBufferCapacity = 1)
        repository.accountFlows["cash"] = selected
        val viewModel = viewModel()
        runCurrent()
        viewModel.setAccountFilter("cash")
        runCurrent()
        selected.emit(emptyList())
        runCurrent()

        assertEquals(emptyList<TransactionUiModel>(), viewModel.uiState.value.transactions)
        assertEquals(false, viewModel.uiState.value.isLoading)
        assertEquals(true, viewModel.uiState.value.hasObservedTransactions)

        viewModel.setAccountFilter(null)
        runCurrent()
        repository.allTransactions.emit(listOf(transaction(id = "all-again")))
        runCurrent()
        assertEquals(listOf("all-again"), viewModel.uiState.value.transactions.map { it.id })
    }

    @Test
    fun observationFailurePreservesLastItemsAndFilterChangeStartsAnotherStream() = runTest(dispatcher) {
        repository.allFlow = flow {
            emit(listOf(transaction()))
            throw IllegalStateException("observation failed")
        }
        val selected = MutableSharedFlow<List<Transaction>>(extraBufferCapacity = 1)
        repository.accountFlows["cash"] = selected
        val viewModel = viewModel()
        runCurrent()

        assertEquals(TransactionsObservationError.Unexpected, viewModel.uiState.value.observationError)
        assertEquals(listOf("transaction-1"), viewModel.uiState.value.transactions.map { it.id })
        viewModel.setAccountFilter("cash")
        runCurrent()
        selected.emit(emptyList())
        runCurrent()
        assertNull(viewModel.uiState.value.observationError)
        assertEquals(emptyList<TransactionUiModel>(), viewModel.uiState.value.transactions)
    }

    @Test
    fun voidForwardsIdRunsCallbackOnlyAfterSuccessAndMapsFailure() = runTest(dispatcher) {
        val completion = CompletableDeferred<Unit>()
        repository.voidGate = completion
        val viewModel = viewModel()
        var succeeded = false

        viewModel.voidTransaction("transaction-1") { succeeded = true }
        assertEquals(TransactionOperation.VOID, viewModel.uiState.value.activeOperation)
        runCurrent()
        assertEquals("transaction-1", repository.voidedId)
        assertEquals(false, succeeded)
        completion.complete(Unit)
        advanceUntilIdle()
        assertEquals(true, succeeded)
        assertNull(viewModel.uiState.value.activeOperation)

        repository.voidFailure = TransactionNotFoundException("missing")
        var failedCallback = false
        viewModel.voidTransaction("missing") { failedCallback = true }
        advanceUntilIdle()
        assertEquals(false, failedCallback)
        assertEquals(TransactionsMutationError.TransactionNotFound, viewModel.uiState.value.mutationError)
        assertNull(viewModel.uiState.value.activeOperation)
    }

    private fun viewModel() = TransactionsViewModel(
        observeAllTransactionsUseCase = ObserveAllTransactionsUseCase(repository),
        observeTransactionsForAccountUseCase = ObserveTransactionsForAccountUseCase(repository),
        voidTransactionUseCase = VoidTransactionUseCase(repository)
    ).also { viewModelStore.put("transactions", it) }

    private fun transaction(id: String = "transaction-1") = IncomeTransaction(
        id = id,
        occurredAt = timestamp,
        createdAt = timestamp,
        destinationAccountId = "cash",
        amount = Money(125, Currency.EGP),
        reportingRate = ReportingRateSnapshot(Currency.EGP, BigDecimal.ONE, timestamp)
    )

    private class FakeTransactionRepository : TransactionRepository {
        val allTransactions = MutableSharedFlow<List<Transaction>>(extraBufferCapacity = 4)
        val accountFlows = mutableMapOf<String, Flow<List<Transaction>>>()
        var allFlow: Flow<List<Transaction>> = allTransactions
        var allCancellationCount = 0
        var voidGate: CompletableDeferred<Unit>? = null
        var voidFailure: Exception? = null
        var voidedId: String? = null

        override fun observeAll(): Flow<List<Transaction>> = allFlow
        override fun observeForAccount(accountId: String): Flow<List<Transaction>> =
            accountFlows[accountId] ?: emptyFlow()
        override suspend fun getById(id: String): Transaction? = null
        override suspend fun create(transaction: Transaction) = Unit
        override suspend fun void(id: String, voidedAt: Instant) {
            voidFailure?.let { throw it }
            voidedId = id
            voidGate?.await()
        }
    }

    private companion object {
        val timestamp = Instant.parse("2026-12-16T10:00:00Z")
    }
}
