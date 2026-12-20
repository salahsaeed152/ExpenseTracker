package com.ward.expensetracker.feature.accounts.presentation.viewmodel

import androidx.lifecycle.ViewModelStore

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.accounts.domain.repository.AccountAlreadyArchivedException
import com.ward.expensetracker.feature.accounts.domain.repository.AccountAlreadyExistsException
import com.ward.expensetracker.feature.accounts.domain.repository.AccountNotFoundException
import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import com.ward.expensetracker.feature.accounts.domain.usecase.ArchiveAccountUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.CreateAccountUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveActiveAccountsUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.UpdateAccountNameUseCase
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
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
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountsViewModelTest {
    private lateinit var dispatcher: TestDispatcher
    private lateinit var repository: FakeAccountRepository

    @Before
    fun setUp() {
        dispatcher = StandardTestDispatcher()
        kotlinx.coroutines.Dispatchers.setMain(dispatcher)
        repository = FakeAccountRepository()
    }

    @After
    fun tearDown() {
        kotlinx.coroutines.Dispatchers.resetMain()
    }

    @Test
    fun startsLoadingAndMapsActiveAccountEmissions() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertEquals(true, viewModel.uiState.value.isLoading)
        runCurrent()

        repository.accounts.emit(listOf(account()))
        runCurrent()

        assertEquals(
            listOf(AccountUiModel("cash", "Cash", AccountType.CASH, "EGP")),
            viewModel.uiState.value.accounts
        )
        assertEquals(false, viewModel.uiState.value.isLoading)
        assertEquals(true, viewModel.uiState.value.hasObservedAccounts)

        repository.accounts.emit(listOf(account(), account("usd", Currency.USD)))
        runCurrent()
        assertEquals(listOf("cash", "usd"), viewModel.uiState.value.accounts.map { it.id })
        assertEquals("USD", viewModel.uiState.value.accounts.last().currencyCode)
    }

    @Test
    fun observationFailureStopsLoadingAndPreservesLastEmittedAccounts() = runTest(dispatcher) {
        val failure = IllegalStateException("observe failed")
        repository.accountsFlow = flow {
            emit(listOf(account()))
            throw failure
        }
        val viewModel = viewModel()

        runCurrent()

        assertEquals(false, viewModel.uiState.value.isLoading)
        assertEquals(true, viewModel.uiState.value.hasObservedAccounts)
        assertEquals(listOf("cash"), viewModel.uiState.value.accounts.map { it.id })
        assertEquals(AccountsObservationError.Unexpected, viewModel.uiState.value.observationError)
        assertNull(viewModel.uiState.value.mutationError)
    }

    @Test
    fun clearsActiveOperationWhenScopeIsCancelledBeforeMutationBodyStarts() = runTest(dispatcher) {
        val viewModel = viewModel()
        val viewModelStore = ViewModelStore().apply {
            put("accounts", viewModel)
        }

        viewModel.createAccount("New account", AccountType.CASH, Currency.EGP)
        assertEquals(AccountOperation.CREATE, viewModel.uiState.value.activeOperation)

        viewModelStore.clear()
        runCurrent()

        assertNull(viewModel.uiState.value.activeOperation)
        assertNull(repository.createdAccount)
    }

    @Test
    fun mutationSuccessCallbackBelongsOnlyToAcceptedSuccessfulRequest() = runTest(dispatcher) {
        val completion = CompletableDeferred<Unit>()
        repository.createGate = completion
        val viewModel = viewModel()
        var createSucceeded = false
        var overlappingUpdateSucceeded = false

        viewModel.createAccount("New account", AccountType.CASH, Currency.EGP) {
            createSucceeded = true
        }
        viewModel.updateAccountName("cash", "Ignored") {
            overlappingUpdateSucceeded = true
        }
        runCurrent()

        assertEquals(false, createSucceeded)
        assertEquals(false, overlappingUpdateSucceeded)
        assertEquals(AccountOperation.CREATE, viewModel.uiState.value.activeOperation)

        completion.complete(Unit)
        advanceUntilIdle()

        assertEquals(true, createSucceeded)
        assertEquals(false, overlappingUpdateSucceeded)
        assertNull(viewModel.uiState.value.activeOperation)

        repository.mutationFailure = AccountNotFoundException("missing")
        var failedUpdateSucceeded = false
        viewModel.updateAccountName("missing", "Name") {
            failedUpdateSucceeded = true
        }
        advanceUntilIdle()

        assertEquals(false, failedUpdateSucceeded)
        assertEquals(AccountsMutationError.AccountNotFound, viewModel.uiState.value.mutationError)
    }

    @Test
    fun clearingEachErrorPreservesTheOtherError() = runTest(dispatcher) {
        repository.accountsFlow = flow {
            emit(listOf(account()))
            throw IllegalStateException("observation failed")
        }
        val viewModel = viewModel()
        runCurrent()

        repository.mutationFailure = AccountNotFoundException("missing")
        viewModel.updateAccountName("missing", "Name")
        advanceUntilIdle()
        assertEquals(AccountsObservationError.Unexpected, viewModel.uiState.value.observationError)
        assertEquals(AccountsMutationError.AccountNotFound, viewModel.uiState.value.mutationError)

        viewModel.clearMutationError()
        assertEquals(AccountsObservationError.Unexpected, viewModel.uiState.value.observationError)
        assertNull(viewModel.uiState.value.mutationError)

        viewModel.updateAccountName("missing", "Name")
        advanceUntilIdle()
        assertEquals(AccountsMutationError.AccountNotFound, viewModel.uiState.value.mutationError)

        viewModel.clearObservationError()
        assertNull(viewModel.uiState.value.observationError)
        assertEquals(AccountsMutationError.AccountNotFound, viewModel.uiState.value.mutationError)
    }

    @Test
    fun createForwardsAccountAndTracksPendingOperationUntilCompletion() = runTest(dispatcher) {
        val completion = CompletableDeferred<Unit>()
        repository.createGate = completion
        val viewModel = viewModel()
        val beforeCreate = Instant.now()

        viewModel.createAccount("New account", AccountType.BANK, Currency.SAR)
        assertEquals(AccountOperation.CREATE, viewModel.uiState.value.activeOperation)
        runCurrent()
        assertEquals(AccountOperation.CREATE, viewModel.uiState.value.activeOperation)
        val created = requireNotNull(repository.createdAccount)
        assertEquals("New account", created.name)
        assertEquals(AccountType.BANK, created.type)
        assertEquals(Currency.SAR, created.currency)
        UUID.fromString(created.id)
        assertEquals(created.createdAt, created.updatedAt)
        assertInstantInRange(created.createdAt, beforeCreate, Instant.now())

        viewModel.archiveAccount("cash")
        runCurrent()
        assertEquals(0, repository.archiveCalls)

        completion.complete(Unit)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.activeOperation)
        assertNull(viewModel.uiState.value.mutationError)
    }

    @Test
    fun updateAndArchiveForwardArguments() = runTest(dispatcher) {
        val viewModel = viewModel()
        val beforeUpdate = Instant.now()
        viewModel.updateAccountName("cash", "Wallet cash")
        advanceUntilIdle()
        assertEquals("cash", repository.updatedId)
        assertEquals("Wallet cash", repository.updatedName)
        assertInstantInRange(requireNotNull(repository.updatedAt), beforeUpdate, Instant.now())
        assertNull(viewModel.uiState.value.activeOperation)

        val beforeArchive = Instant.now()
        viewModel.archiveAccount("cash")
        advanceUntilIdle()
        assertEquals("cash", repository.archivedId)
        assertInstantInRange(requireNotNull(repository.archivedAt), beforeArchive, Instant.now())
        assertNull(viewModel.uiState.value.activeOperation)
    }

    @Test
    fun mapsKnownMutationFailuresAndAlwaysClearsActiveOperation() = runTest(dispatcher) {
        val viewModel = viewModel()
        repository.mutationFailure = AccountAlreadyExistsException("new")
        viewModel.createAccount("New account", AccountType.CASH, Currency.EGP)
        advanceUntilIdle()
        assertEquals(AccountsMutationError.DuplicateAccount, viewModel.uiState.value.mutationError)
        assertNull(viewModel.uiState.value.activeOperation)

        repository.mutationFailure = AccountNotFoundException("missing")
        viewModel.updateAccountName("missing", "Name")
        advanceUntilIdle()
        assertEquals(AccountsMutationError.AccountNotFound, viewModel.uiState.value.mutationError)
        assertNull(viewModel.uiState.value.activeOperation)

        repository.mutationFailure = AccountAlreadyArchivedException("cash")
        viewModel.archiveAccount("cash")
        advanceUntilIdle()
        assertEquals(AccountsMutationError.AccountAlreadyArchived, viewModel.uiState.value.mutationError)
        assertNull(viewModel.uiState.value.activeOperation)
    }

    @Test
    fun mapsUnexpectedMutationFailure() = runTest(dispatcher) {
        val viewModel = viewModel()
        repository.mutationFailure = IllegalArgumentException("unexpected")

        viewModel.createAccount("Cash", AccountType.CASH, Currency.EGP)
        advanceUntilIdle()

        assertEquals(AccountsMutationError.Unexpected, viewModel.uiState.value.mutationError)
        assertNull(viewModel.uiState.value.activeOperation)
    }

    @Test
    fun observationAndMutationErrorsRemainIndependentAndClearErrorPreservesOtherState() = runTest(dispatcher) {
        val observationFailureGate = CompletableDeferred<Unit>()
        repository.accountsFlow = flow {
            emit(listOf(account()))
            observationFailureGate.await()
            throw IllegalStateException("observation")
        }
        val viewModel = viewModel()
        runCurrent()
        repository.mutationFailure = AccountNotFoundException("missing")
        viewModel.updateAccountName("missing", "Name")
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.observationError)
        assertEquals(AccountsMutationError.AccountNotFound, viewModel.uiState.value.mutationError)

        observationFailureGate.complete(Unit)
        runCurrent()

        assertEquals(AccountsObservationError.Unexpected, viewModel.uiState.value.observationError)
        assertEquals(AccountsMutationError.AccountNotFound, viewModel.uiState.value.mutationError)

        val mutationCompletion = CompletableDeferred<Unit>()
        repository.mutationFailure = null
        repository.createGate = mutationCompletion
        viewModel.createAccount("New account", AccountType.CASH, Currency.EGP)
        runCurrent()
        val before = viewModel.uiState.value
        assertEquals(AccountOperation.CREATE, before.activeOperation)
        viewModel.clearError()
        val after = viewModel.uiState.value
        assertEquals(before.accounts, after.accounts)
        assertEquals(before.isLoading, after.isLoading)
        assertEquals(before.activeOperation, after.activeOperation)
        assertNull(after.observationError)
        assertNull(after.mutationError)
        mutationCompletion.complete(Unit)
        advanceUntilIdle()
    }

    private fun viewModel() = AccountsViewModel(
        observeActiveAccounts = ObserveActiveAccountsUseCase(repository),
        createAccountUseCase = CreateAccountUseCase(repository),
        updateAccountNameUseCase = UpdateAccountNameUseCase(repository),
        archiveAccountUseCase = ArchiveAccountUseCase(repository)
    )

    private fun account(id: String = "cash", currency: Currency = Currency.EGP) = Account(
        id = id,
        name = "Cash",
        type = AccountType.CASH,
        currency = currency,
        createdAt = timestamp,
        updatedAt = timestamp
    )

    private fun assertInstantInRange(actual: Instant, start: Instant, end: Instant) {
        assertEquals(true, !actual.isBefore(start) && !actual.isAfter(end))
    }

    private class FakeAccountRepository : AccountRepository {
        val accounts = MutableSharedFlow<List<Account>>(extraBufferCapacity = 4)
        var accountsFlow: Flow<List<Account>> = accounts
        var mutationFailure: Exception? = null
        var createGate: CompletableDeferred<Unit>? = null
        var createdAccount: Account? = null
        var updatedId: String? = null
        var updatedName: String? = null
        var updatedAt: Instant? = null
        var archivedId: String? = null
        var archivedAt: Instant? = null
        var archiveCalls = 0

        override fun observeAll(): Flow<List<Account>> = accountsFlow
        override fun observeActive(): Flow<List<Account>> = accountsFlow
        override suspend fun getById(id: String): Account? = null
        override suspend fun create(account: Account) {
            mutationFailure?.let { throw it }
            createdAccount = account
            createGate?.await()
        }
        override suspend fun updateName(id: String, name: String, updatedAt: Instant) {
            mutationFailure?.let { throw it }
            updatedId = id
            updatedName = name
            this.updatedAt = updatedAt
        }
        override suspend fun archive(id: String, archivedAt: Instant) {
            archiveCalls++
            mutationFailure?.let { throw it }
            archivedId = id
            this.archivedAt = archivedAt
        }
    }

    private companion object {
        val timestamp = Instant.parse("2026-12-15T10:00:00Z")
    }
}
