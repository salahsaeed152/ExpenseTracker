package com.ward.expensetracker.feature.accounts.domain.usecase

import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceAccountArchivedException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceAlreadyExistsForAccountException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceRepository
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
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OpeningBalanceUseCasesTest {
    @Test
    fun createOpeningBalanceForwardsExactModel() = runBlocking {
        val fake = FakeOpeningBalanceRepository()
        val entry = openingBalance(id = "ob-1", accountId = "acc-1", minorUnits = -25_000L)

        CreateOpeningBalanceUseCase(fake)(entry)

        assertEquals(entry, fake.createdOpeningBalance)
        assertEquals(1, fake.createCalls)
    }

    @Test
    fun createOpeningBalancePropagatesRepositoryExceptionsUnchanged() {
        val duplicateFailure = OpeningBalanceAlreadyExistsForAccountException("acc-1")
        val archivedFailure = OpeningBalanceAccountArchivedException("acc-2")
        val unexpectedFailure = IllegalStateException("unexpected failure")
        val fake = FakeOpeningBalanceRepository()
        val useCase = CreateOpeningBalanceUseCase(fake)

        fake.createFailure = duplicateFailure
        val thrownDuplicate = assertThrows(OpeningBalanceAlreadyExistsForAccountException::class.java) {
            runBlocking { useCase(openingBalance(id = "ob-1", accountId = "acc-1")) }
        }
        assertSame(duplicateFailure, thrownDuplicate)
        assertEquals(duplicateFailure.message, thrownDuplicate.message)

        fake.createFailure = archivedFailure
        val thrownArchived = assertThrows(OpeningBalanceAccountArchivedException::class.java) {
            runBlocking { useCase(openingBalance(id = "ob-2", accountId = "acc-2")) }
        }
        assertSame(archivedFailure, thrownArchived)
        assertEquals(archivedFailure.message, thrownArchived.message)

        fake.createFailure = unexpectedFailure
        val thrownUnexpected = assertThrows(IllegalStateException::class.java) {
            runBlocking { useCase(openingBalance(id = "ob-3", accountId = "acc-3")) }
        }
        assertSame(unexpectedFailure, thrownUnexpected)
        assertEquals(unexpectedFailure.message, thrownUnexpected.message)
    }

    @Test
    fun createOpeningBalanceDoesNotSwallowCancellation() {
        val cancellation = CancellationException("cancelled create")
        val fake = FakeOpeningBalanceRepository().apply {
            createFailure = cancellation
        }

        val thrown = assertThrows(CancellationException::class.java) {
            runBlocking { CreateOpeningBalanceUseCase(fake)(openingBalance()) }
        }
        assertSame(cancellation, thrown)
    }

    @Test
    fun observeAllOpeningBalancesDelegatesAndPreservesMultipleEmissions() = runBlocking {
        val first = listOf(openingBalance(id = "ob-1", accountId = "acc-1", minorUnits = 10_000L))
        val second = first + openingBalance(id = "ob-2", accountId = "acc-2", minorUnits = 0L)
        val fake = FakeOpeningBalanceRepository().apply {
            allFlow = flowOf(emptyList(), first, second)
        }

        val resultFlow = ObserveAllOpeningBalancesUseCase(fake)()

        assertSame(fake.allFlow, resultFlow)
        assertEquals(listOf(emptyList(), first, second), resultFlow.toList())
        assertEquals(1, fake.observeAllCalls)
    }

    @Test
    fun observeAllOpeningBalancesPropagatesUpstreamExceptionAndCancellation() = runTest {
        val failure = IllegalStateException("observe failure")
        val failingFake = FakeOpeningBalanceRepository().apply {
            allFlow = flow { throw failure }
        }

        val thrown = assertThrows(IllegalStateException::class.java) {
            runBlocking { ObserveAllOpeningBalancesUseCase(failingFake)().toList() }
        }
        assertSame(failure, thrown)
        assertEquals(failure.message, thrown.message)

        val shared = MutableSharedFlow<List<OpeningBalance>>()
        var completionCause: Throwable? = null
        val cancellableFake = FakeOpeningBalanceRepository().apply {
            allFlow = shared.onCompletion { completionCause = it }
        }
        val emitted = mutableListOf<List<OpeningBalance>>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            ObserveAllOpeningBalancesUseCase(cancellableFake)().collect { emitted.add(it) }
        }

        shared.emit(listOf(openingBalance()))
        assertEquals(1, emitted.size)

        job.cancel()
        assertTrue(job.isCancelled)
        assertTrue(completionCause is CancellationException)
    }

    private fun openingBalance(
        id: String = "ob-1",
        accountId: String = "acc-1",
        minorUnits: Long = 10_000L,
        currency: Currency = Currency.EGP
    ) = OpeningBalance(
        id = id,
        accountId = accountId,
        amount = Money(minorUnits, currency),
        effectiveAt = timestamp,
        createdAt = timestamp
    )

    private class FakeOpeningBalanceRepository : OpeningBalanceRepository {
        var allFlow: Flow<List<OpeningBalance>> = emptyFlow()
        var observeAllCalls = 0
        var createCalls = 0
        var createdOpeningBalance: OpeningBalance? = null
        var createFailure: Throwable? = null

        override fun observeAll(): Flow<List<OpeningBalance>> {
            observeAllCalls++
            return allFlow
        }

        override suspend fun getById(id: String): OpeningBalance? = null

        override suspend fun getByAccountId(accountId: String): OpeningBalance? = null

        override suspend fun create(openingBalance: OpeningBalance) {
            createCalls++
            createFailure?.let { throw it }
            createdOpeningBalance = openingBalance
        }
    }

    private companion object {
        val timestamp: Instant = Instant.parse("2026-12-15T10:00:00Z")
    }
}
