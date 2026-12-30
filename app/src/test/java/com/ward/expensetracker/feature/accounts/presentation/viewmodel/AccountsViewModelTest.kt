package com.ward.expensetracker.feature.accounts.presentation.viewmodel

import androidx.lifecycle.ViewModelStore
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.domain.usecase.CalculateAccountBalancesUseCase
import com.ward.expensetracker.domain.usecase.ObserveAccountBalancesUseCase
import com.ward.expensetracker.feature.accounts.domain.repository.AccountAlreadyArchivedException
import com.ward.expensetracker.feature.accounts.domain.repository.AccountAlreadyExistsException
import com.ward.expensetracker.feature.accounts.domain.repository.AccountNotFoundException
import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceAccountArchivedException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceAccountNotFoundException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceAlreadyExistsException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceAlreadyExistsForAccountException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceCurrencyMismatchException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceRepository
import com.ward.expensetracker.feature.accounts.domain.usecase.ArchiveAccountUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.CreateAccountUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.CreateOpeningBalanceUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveActiveAccountsUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveAllAccountsUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveAllOpeningBalancesUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.UnarchiveAccountUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.UpdateAccountNameUseCase
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.settings.domain.model.AppPreferences
import com.ward.expensetracker.feature.settings.domain.model.AppThemeMode
import com.ward.expensetracker.feature.settings.domain.repository.PreferencesRepository
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import com.ward.expensetracker.feature.transactions.presentation.model.MoneyUiModel
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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
class AccountsViewModelTest {
    private lateinit var dispatcher: TestDispatcher
    private lateinit var accountRepository: FakeAccountRepository
    private lateinit var transactionRepository: FakeTransactionRepository
    private lateinit var openingBalanceRepository: FakeOpeningBalanceRepository
    private lateinit var preferencesRepository: FakePreferencesRepository

    @Before
    fun setUp() {
        dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        accountRepository = FakeAccountRepository()
        transactionRepository = FakeTransactionRepository()
        openingBalanceRepository = FakeOpeningBalanceRepository()
        preferencesRepository = FakePreferencesRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun startsLoadingAndMapsActiveAccountEmissionsWithoutFabricatingZeroBalances() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            assertEquals(true, viewModel.uiState.value.isLoading)
            runCurrent()

            accountRepository.activeAccounts.emit(listOf(account()))
            runCurrent()

            assertEquals(
                listOf(AccountUiModel("cash", "Cash", AccountType.CASH, "EGP")),
                viewModel.uiState.value.accounts
            )
            assertEquals(true, viewModel.uiState.value.hasObservedAccounts)
            assertEquals(false, viewModel.uiState.value.hasObservedBalances)
            assertEquals(false, viewModel.uiState.value.hasObservedOpeningBalances)
            assertEquals(true, viewModel.uiState.value.isLoading)
            assertNull(viewModel.uiState.value.accounts.single().currentBalanceDisplay)
            assertNull(viewModel.uiState.value.accounts.single().currentBalance)
            assertNull(viewModel.uiState.value.accounts.single().openingBalance)

            emitAllBalancesStreams(
                allAccounts = listOf(account(), account("usd", Currency.USD)),
                transactions = emptyList(),
                openingBalances = emptyList()
            )
            accountRepository.activeAccounts.emit(listOf(account(), account("usd", Currency.USD)))
            runCurrent()

            assertEquals(false, viewModel.uiState.value.isLoading)
            assertEquals(true, viewModel.uiState.value.hasObservedBalances)
            assertEquals(true, viewModel.uiState.value.hasObservedOpeningBalances)
            assertEquals(listOf("cash", "usd"), viewModel.uiState.value.accounts.map { it.id })
            assertEquals("USD", viewModel.uiState.value.accounts.last().currencyCode)
            assertEquals("0.00 EGP", viewModel.uiState.value.accounts.first().currentBalanceDisplay)
            assertEquals(
                MoneyUiModel(0L, Currency.EGP),
                viewModel.uiState.value.accounts.first().currentBalance
            )
            assertEquals("0.00 USD", viewModel.uiState.value.accounts.last().currentBalanceDisplay)
            assertEquals(
                MoneyUiModel(0L, Currency.USD),
                viewModel.uiState.value.accounts.last().currentBalance
            )
            assertFalse(viewModel.uiState.value.accounts.first().hasOpeningBalance)
            assertNull(viewModel.uiState.value.accounts.first().openingBalanceDisplay)
            assertNull(viewModel.uiState.value.accounts.first().openingBalance)
        }

    @Test
    fun mapsBalancesAndOpeningBalancesIndependentlyIncludingZeroOpeningBalance() =
        runTest(dispatcher) {
            val cash = account("cash", Currency.EGP, name = "Cash")
            val usd = account("usd", Currency.USD, name = "USD Card")
            val sar = account("sar", Currency.SAR, name = "SAR Wallet")
            val noOb = account("bank", Currency.EGP, name = "Bank")
            val missingBalance = account("missing", Currency.USD, name = "New USD")

            val openingBalances = listOf(
                openingBalance("ob-cash", "cash", 100_000L, Currency.EGP),
                openingBalance("ob-usd", "usd", -25_000L, Currency.USD),
                openingBalance("ob-sar", "sar", 0L, Currency.SAR)
            )
            val transactions = listOf(
                income("inc-1", "cash", 25_050L, Currency.EGP),
                expense("exp-1", "sar", 5_000L, Currency.SAR)
            )

            val viewModel = viewModel()
            runCurrent()

            accountRepository.activeAccounts.emit(listOf(cash, usd, sar, noOb, missingBalance))
            // Omit `missingBalance` from ObserveAccountBalancesUseCase's allAccounts input
            // to verify missing snapshot entries never fabricate a zero balance.
            emitAllBalancesStreams(
                allAccounts = listOf(cash, usd, sar, noOb),
                transactions = transactions,
                openingBalances = openingBalances
            )
            runCurrent()

            val byId = viewModel.uiState.value.accounts.associateBy(AccountUiModel::id)
            assertEquals("1,250.50 EGP", byId.getValue("cash").currentBalanceDisplay)
            assertEquals(MoneyUiModel(125_050L, Currency.EGP), byId.getValue("cash").currentBalance)
            assertTrue(byId.getValue("cash").hasOpeningBalance)
            assertEquals("1,000.00 EGP", byId.getValue("cash").openingBalanceDisplay)
            assertEquals(MoneyUiModel(100_000L, Currency.EGP), byId.getValue("cash").openingBalance)

            assertEquals("-250.00 USD", byId.getValue("usd").currentBalanceDisplay)
            assertEquals(MoneyUiModel(-25_000L, Currency.USD), byId.getValue("usd").currentBalance)
            assertTrue(byId.getValue("usd").hasOpeningBalance)
            assertEquals("-250.00 USD", byId.getValue("usd").openingBalanceDisplay)
            assertEquals(MoneyUiModel(-25_000L, Currency.USD), byId.getValue("usd").openingBalance)

            assertEquals("-50.00 SAR", byId.getValue("sar").currentBalanceDisplay)
            assertEquals(MoneyUiModel(-5_000L, Currency.SAR), byId.getValue("sar").currentBalance)
            assertTrue(byId.getValue("sar").hasOpeningBalance)
            assertEquals("0.00 SAR", byId.getValue("sar").openingBalanceDisplay)
            assertEquals(MoneyUiModel(0L, Currency.SAR), byId.getValue("sar").openingBalance)

            assertEquals("0.00 EGP", byId.getValue("bank").currentBalanceDisplay)
            assertEquals(MoneyUiModel(0L, Currency.EGP), byId.getValue("bank").currentBalance)
            assertFalse(byId.getValue("bank").hasOpeningBalance)
            assertNull(byId.getValue("bank").openingBalanceDisplay)
            assertNull(byId.getValue("bank").openingBalance)

            assertNull(byId.getValue("missing").currentBalanceDisplay)
            assertNull(byId.getValue("missing").currentBalance)
            assertFalse(byId.getValue("missing").hasOpeningBalance)
            assertNull(byId.getValue("missing").openingBalanceDisplay)
            assertNull(byId.getValue("missing").openingBalance)
        }

    @Test
    fun updatesBalanceAndOpeningBalanceAsStreamsEmit() = runTest(dispatcher) {
        val cash = account("cash", Currency.EGP)
        val viewModel = viewModel()
        runCurrent()

        accountRepository.activeAccounts.emit(listOf(cash))
        emitAllBalancesStreams(listOf(cash), emptyList(), emptyList())
        runCurrent()

        var item = viewModel.uiState.value.accounts.single()
        assertEquals("0.00 EGP", item.currentBalanceDisplay)
        assertEquals(MoneyUiModel(0L, Currency.EGP), item.currentBalance)
        assertFalse(item.hasOpeningBalance)
        assertNull(item.openingBalanceDisplay)
        assertNull(item.openingBalance)

        val ob = openingBalance("ob-cash", "cash", 50_000L, Currency.EGP)
        openingBalanceRepository.openingBalances.emit(listOf(ob))
        runCurrent()

        item = viewModel.uiState.value.accounts.single()
        assertEquals("500.00 EGP", item.currentBalanceDisplay)
        assertEquals(MoneyUiModel(50_000L, Currency.EGP), item.currentBalance)
        assertTrue(item.hasOpeningBalance)
        assertEquals("500.00 EGP", item.openingBalanceDisplay)
        assertEquals(MoneyUiModel(50_000L, Currency.EGP), item.openingBalance)

        transactionRepository.allTransactions.emit(
            listOf(income("inc-1", "cash", 12_500L, Currency.EGP))
        )
        runCurrent()

        item = viewModel.uiState.value.accounts.single()
        assertEquals("625.00 EGP", item.currentBalanceDisplay)
        assertEquals(MoneyUiModel(62_500L, Currency.EGP), item.currentBalance)
        assertTrue(item.hasOpeningBalance)
        assertEquals("500.00 EGP", item.openingBalanceDisplay)
        assertEquals(MoneyUiModel(50_000L, Currency.EGP), item.openingBalance)
    }

    @Test
    fun createsPositiveNegativeAndZeroOpeningBalancesUsingAccountCreatedAtAndCurrency() =
        runTest(dispatcher) {
            val egpCreated = Instant.parse("2026-01-10T08:30:00Z")
            val usdCreated = Instant.parse("2026-02-15T14:45:00Z")
            val sarCreated = Instant.parse("2026-03-20T20:00:00Z")
            val egp = account("egp", Currency.EGP, createdAt = egpCreated)
            val usd = account("usd", Currency.USD, createdAt = usdCreated)
            val sar = account("sar", Currency.SAR, createdAt = sarCreated)

            val viewModel = viewModel()
            runCurrent()
            accountRepository.activeAccounts.emit(listOf(egp, usd, sar))
            emitAllBalancesStreams(listOf(egp, usd, sar), emptyList(), emptyList())
            runCurrent()

            var positiveSucceeded = false
            val beforePositive = Instant.now()
            viewModel.createOpeningBalance("egp", "1250.50") { positiveSucceeded = true }
            advanceUntilIdle()
            val afterPositive = Instant.now()

            assertTrue(positiveSucceeded)
            assertEquals(1, openingBalanceRepository.createdEntries.size)
            val positive = openingBalanceRepository.createdEntries[0]
            UUID.fromString(positive.id)
            assertEquals("egp", positive.accountId)
            assertEquals(Money(125_050L, Currency.EGP), positive.amount)
            assertEquals(egpCreated, positive.effectiveAt)
            assertInstantInRange(positive.createdAt, beforePositive, afterPositive)

            val beforeNegative = Instant.now()
            viewModel.createOpeningBalance("usd", "-250.25")
            advanceUntilIdle()
            val afterNegative = Instant.now()

            val negative = openingBalanceRepository.createdEntries[1]
            UUID.fromString(negative.id)
            assertEquals("usd", negative.accountId)
            assertEquals(Money(-25_025L, Currency.USD), negative.amount)
            assertEquals(usdCreated, negative.effectiveAt)
            assertInstantInRange(negative.createdAt, beforeNegative, afterNegative)

            val beforeZero = Instant.now()
            viewModel.createOpeningBalance("sar", "0.00")
            advanceUntilIdle()
            val afterZero = Instant.now()

            val zero = openingBalanceRepository.createdEntries[2]
            UUID.fromString(zero.id)
            assertEquals("sar", zero.accountId)
            assertEquals(Money(0L, Currency.SAR), zero.amount)
            assertEquals(sarCreated, zero.effectiveAt)
            assertInstantInRange(zero.createdAt, beforeZero, afterZero)

            assertNull(viewModel.uiState.value.activeOperation)
            assertNull(viewModel.uiState.value.openingBalanceMutationError)

            // Verify observed emission refreshes the UI after successful creation.
            openingBalanceRepository.openingBalances.emit(openingBalanceRepository.createdEntries.toList())
            runCurrent()
            val byId = viewModel.uiState.value.accounts.associateBy(AccountUiModel::id)
            assertEquals("1,250.50 EGP", byId.getValue("egp").currentBalanceDisplay)
            assertEquals("1,250.50 EGP", byId.getValue("egp").openingBalanceDisplay)
            assertTrue(byId.getValue("egp").hasOpeningBalance)
            assertEquals("-250.25 USD", byId.getValue("usd").currentBalanceDisplay)
            assertEquals("-250.25 USD", byId.getValue("usd").openingBalanceDisplay)
            assertTrue(byId.getValue("usd").hasOpeningBalance)
            assertEquals("0.00 SAR", byId.getValue("sar").currentBalanceDisplay)
            assertEquals("0.00 SAR", byId.getValue("sar").openingBalanceDisplay)
            assertTrue(byId.getValue("sar").hasOpeningBalance)
        }

    @Test
    fun mapsOpeningBalanceFormValidationFailuresWithoutCallingRepository() = runTest(dispatcher) {
        val cash = account("cash", Currency.EGP)
        val viewModel = viewModel()
        runCurrent()
        accountRepository.activeAccounts.emit(listOf(cash))
        emitAllBalancesStreams(listOf(cash), emptyList(), emptyList())
        runCurrent()

        viewModel.createOpeningBalance("cash", "   ")
        assertEquals(
            OpeningBalanceMutationError.BlankAmount,
            viewModel.uiState.value.openingBalanceMutationError
        )
        assertNull(viewModel.uiState.value.activeOperation)

        viewModel.createOpeningBalance("cash", "abc")
        assertEquals(
            OpeningBalanceMutationError.InvalidDecimal,
            viewModel.uiState.value.openingBalanceMutationError
        )

        viewModel.createOpeningBalance("cash", "0.004")
        assertEquals(
            OpeningBalanceMutationError.AmountRoundsToZero,
            viewModel.uiState.value.openingBalanceMutationError
        )

        viewModel.createOpeningBalance("cash", "92233720368547758.08")
        assertEquals(
            OpeningBalanceMutationError.AmountOverflow,
            viewModel.uiState.value.openingBalanceMutationError
        )

        assertEquals(0, openingBalanceRepository.createCalls)
        assertNull(viewModel.uiState.value.activeOperation)
    }

    @Test
    fun preventsSecondCreationWhenOpeningBalanceAlreadyExistsAndMapsAllRepositoryExceptions() =
        runTest(dispatcher) {
            val cash = account("cash", Currency.EGP)
            val other = account("other", Currency.USD)
            val viewModel = viewModel()
            runCurrent()
            accountRepository.activeAccounts.emit(listOf(cash, other))
            emitAllBalancesStreams(
                allAccounts = listOf(cash, other),
                transactions = emptyList(),
                openingBalances = listOf(openingBalance("ob-cash", "cash", 0L, Currency.EGP))
            )
            runCurrent()

            // Existing zero opening balance must block a second creation attempt locally.
            var duplicateCallbackCalled = false
            viewModel.createOpeningBalance("cash", "100.00") { duplicateCallbackCalled = true }
            advanceUntilIdle()
            assertFalse(duplicateCallbackCalled)
            assertEquals(
                OpeningBalanceMutationError.DuplicateOpeningBalanceForAccount,
                viewModel.uiState.value.openingBalanceMutationError
            )
            assertEquals(0, openingBalanceRepository.createCalls)

            // Repository exceptions for `other` must map to exact typed UI errors.
            val cases = listOf(
                OpeningBalanceAlreadyExistsException("ob-1") to
                    OpeningBalanceMutationError.DuplicateOpeningBalance,
                OpeningBalanceAlreadyExistsForAccountException("other") to
                    OpeningBalanceMutationError.DuplicateOpeningBalanceForAccount,
                OpeningBalanceAccountNotFoundException("other") to
                    OpeningBalanceMutationError.AccountNotFound,
                OpeningBalanceAccountArchivedException("other") to
                    OpeningBalanceMutationError.AccountArchived,
                OpeningBalanceCurrencyMismatchException("other") to
                    OpeningBalanceMutationError.CurrencyMismatch,
                IllegalStateException("boom") to
                    OpeningBalanceMutationError.Unexpected
            )

            for ((exception, expectedError) in cases) {
                openingBalanceRepository.createFailure = exception
                var callbackCalled = false
                viewModel.createOpeningBalance("other", "10.00") { callbackCalled = true }
                advanceUntilIdle()

                assertFalse(callbackCalled)
                assertEquals(expectedError, viewModel.uiState.value.openingBalanceMutationError)
                assertNull(viewModel.uiState.value.activeOperation)
            }

            // Missing active account also maps to AccountNotFound without invoking repository.
            val callsBeforeMissing = openingBalanceRepository.createCalls
            viewModel.createOpeningBalance("unknown", "10.00")
            advanceUntilIdle()
            assertEquals(
                OpeningBalanceMutationError.AccountNotFound,
                viewModel.uiState.value.openingBalanceMutationError
            )
            assertEquals(callsBeforeMissing, openingBalanceRepository.createCalls)

            // New successful attempt clears stale openingBalanceMutationError.
            openingBalanceRepository.createFailure = null
            var succeeded = false
            viewModel.createOpeningBalance("other", "10.00") { succeeded = true }
            runCurrent()
            assertNull(viewModel.uiState.value.openingBalanceMutationError)
            advanceUntilIdle()
            assertTrue(succeeded)
            assertNull(viewModel.uiState.value.openingBalanceMutationError)
            assertNull(viewModel.uiState.value.activeOperation)
        }

    @Test
    fun openingBalanceMutationLockBlocksDuplicateAndOverlappingMutations() = runTest(dispatcher) {
        val cash = account("cash", Currency.EGP)
        val completion = CompletableDeferred<Unit>()
        openingBalanceRepository.createGate = completion
        val viewModel = viewModel()
        runCurrent()
        accountRepository.activeAccounts.emit(listOf(cash))
        emitAllBalancesStreams(listOf(cash), emptyList(), emptyList())
        runCurrent()

        var firstSucceeded = false
        var secondSucceeded = false
        viewModel.createOpeningBalance("cash", "100.00") { firstSucceeded = true }
        viewModel.createOpeningBalance("cash", "200.00") { secondSucceeded = true }
        viewModel.archiveAccount("cash")
        runCurrent()

        assertEquals(AccountOperation.CREATE_OPENING_BALANCE, viewModel.uiState.value.activeOperation)
        assertEquals(1, openingBalanceRepository.createCalls)
        assertEquals(0, accountRepository.archiveCalls)
        assertFalse(firstSucceeded)
        assertFalse(secondSucceeded)

        completion.complete(Unit)
        advanceUntilIdle()

        assertTrue(firstSucceeded)
        assertFalse(secondSucceeded)
        assertNull(viewModel.uiState.value.activeOperation)
    }

    @Test
    fun observationFailureStopsLoadingAndPreservesLastEmittedAccounts() = runTest(dispatcher) {
        val failure = IllegalStateException("observe failed")
        accountRepository.activeAccountsFlow = flow {
            emit(listOf(account()))
            throw failure
        }
        val viewModel = viewModel()
        runCurrent()
        emitAllBalancesStreams(listOf(account()), emptyList(), emptyList())
        runCurrent()

        assertEquals(false, viewModel.uiState.value.isLoading)
        assertEquals(true, viewModel.uiState.value.hasObservedAccounts)
        assertEquals(listOf("cash"), viewModel.uiState.value.accounts.map { it.id })
        assertEquals(AccountsObservationError.Unexpected, viewModel.uiState.value.observationError)
        assertNull(viewModel.uiState.value.balancesObservationError)
        assertNull(viewModel.uiState.value.openingBalancesObservationError)
        assertNull(viewModel.uiState.value.mutationError)
        assertNull(viewModel.uiState.value.openingBalanceMutationError)
    }

    @Test
    fun balanceObservationErrorIsIndependentAndRecoversOnRetryWithoutRestartingHealthyStreams() =
        runTest(dispatcher) {
            val cash = account("cash", Currency.EGP)
            transactionRepository.allTransactionsFlow = flow {
                throw IllegalStateException("balances failed")
            }
            val viewModel = viewModel()
            runCurrent()

            accountRepository.activeAccounts.emit(listOf(cash))
            accountRepository.allAccounts.emit(listOf(cash))
            openingBalanceRepository.openingBalances.emit(emptyList())
            runCurrent()

            val failed = viewModel.uiState.value
            assertFalse(failed.isLoading)
            assertNull(failed.observationError)
            assertEquals(AccountsObservationError.Unexpected, failed.balancesObservationError)
            assertNull(failed.openingBalancesObservationError)
            assertNull(failed.accounts.single().currentBalanceDisplay)

            val allAccountsCallsBeforeRetry = accountRepository.observeAllCalls
            val openingCallsBeforeRetry = openingBalanceRepository.observeAllCalls
            val transactionsCallsBeforeRetry = transactionRepository.observeAllCalls

            transactionRepository.allTransactionsFlow = transactionRepository.allTransactions
            viewModel.retry()
            runCurrent()

            // Only ObserveAccountBalancesUseCase restarts (re-subscribing to all 3 repositories);
            // the standalone accounts observer and standalone opening-balance observer stay untouched.
            assertEquals(allAccountsCallsBeforeRetry + 1, accountRepository.observeAllCalls)
            assertEquals(openingCallsBeforeRetry + 1, openingBalanceRepository.observeAllCalls)
            assertEquals(transactionsCallsBeforeRetry + 1, transactionRepository.observeAllCalls)

            accountRepository.allAccounts.emit(listOf(cash))
            transactionRepository.allTransactions.emit(listOf(income("inc-1", "cash", 7_500L, Currency.EGP)))
            openingBalanceRepository.openingBalances.emit(emptyList())
            runCurrent()

            val recovered = viewModel.uiState.value
            assertFalse(recovered.isLoading)
            assertNull(recovered.balancesObservationError)
            assertTrue(recovered.hasObservedBalances)
            assertEquals("75.00 EGP", recovered.accounts.single().currentBalanceDisplay)
        }

    @Test
    fun openingBalanceObservationErrorIsIndependentAndRecoversOnRetryWithoutRestartingHealthyStreams() =
        runTest(dispatcher) {
            val cash = account("cash", Currency.EGP)
            var standaloneOpeningFailed = false
            openingBalanceRepository.allFlowFactory = { callIndex ->
                // First call comes from ObserveAccountBalancesUseCase; second from standalone observer.
                if (callIndex == 2 && !standaloneOpeningFailed) {
                    standaloneOpeningFailed = true
                    flow { throw IllegalStateException("opening balances failed") }
                } else {
                    openingBalanceRepository.openingBalances
                }
            }

            val viewModel = viewModel()
            runCurrent()

            accountRepository.activeAccounts.emit(listOf(cash))
            accountRepository.allAccounts.emit(listOf(cash))
            transactionRepository.allTransactions.emit(emptyList())
            openingBalanceRepository.openingBalances.emit(emptyList())
            runCurrent()

            val failed = viewModel.uiState.value
            assertFalse(failed.isLoading)
            assertNull(failed.observationError)
            assertNull(failed.balancesObservationError)
            assertEquals(AccountsObservationError.Unexpected, failed.openingBalancesObservationError)
            assertEquals("0.00 EGP", failed.accounts.single().currentBalanceDisplay)

            val allAccountsCallsBeforeRetry = accountRepository.observeAllCalls
            val transactionsCallsBeforeRetry = transactionRepository.observeAllCalls
            val openingCallsBeforeRetry = openingBalanceRepository.observeAllCalls

            viewModel.retry()
            runCurrent()

            assertEquals(allAccountsCallsBeforeRetry, accountRepository.observeAllCalls)
            assertEquals(transactionsCallsBeforeRetry, transactionRepository.observeAllCalls)
            assertEquals(openingCallsBeforeRetry + 1, openingBalanceRepository.observeAllCalls)

            val ob = openingBalance("ob-cash", "cash", 20_000L, Currency.EGP)
            openingBalanceRepository.openingBalances.emit(listOf(ob))
            runCurrent()

            val recovered = viewModel.uiState.value
            assertFalse(recovered.isLoading)
            assertNull(recovered.openingBalancesObservationError)
            assertTrue(recovered.hasObservedOpeningBalances)
            assertTrue(recovered.accounts.single().hasOpeningBalance)
            assertEquals("200.00 EGP", recovered.accounts.single().openingBalanceDisplay)
        }

    @Test
    fun cancellationIsRethrownAndAllCollectorsAreCancelledWhenCleared() = runTest(dispatcher) {
        var activeCompletion: Throwable? = null
        var allAccountsCompletion: Throwable? = null
        var transactionsCompletion: Throwable? = null
        var openingBalancesCompletions = 0
        var openingBalancesCancelled = 0

        accountRepository.activeAccountsFlow = accountRepository.activeAccounts
            .onCompletion { activeCompletion = it }
        accountRepository.allAccountsFlow = accountRepository.allAccounts
            .onCompletion { allAccountsCompletion = it }
        transactionRepository.allTransactionsFlow = transactionRepository.allTransactions
            .onCompletion { transactionsCompletion = it }
        openingBalanceRepository.allFlowFactory = {
            openingBalanceRepository.openingBalances.onCompletion { cause ->
                openingBalancesCompletions++
                if (cause is CancellationException) openingBalancesCancelled++
            }
        }

        val viewModel = viewModel()
        val store = ViewModelStore().apply { put("accounts", viewModel) }
        runCurrent()

        store.clear()
        runCurrent()

        assertTrue(activeCompletion is CancellationException)
        assertTrue(allAccountsCompletion is CancellationException)
        assertTrue(transactionsCompletion is CancellationException)
        assertEquals(2, openingBalancesCompletions)
        assertEquals(2, openingBalancesCancelled)
        assertNull(viewModel.uiState.value.observationError)
        assertNull(viewModel.uiState.value.balancesObservationError)
        assertNull(viewModel.uiState.value.openingBalancesObservationError)
    }

    @Test
    fun upstreamAndCreateCancellationExceptionsAreNotConvertedIntoErrorState() = runTest(dispatcher) {
        val cash = account("cash", Currency.EGP)
        transactionRepository.allTransactionsFlow = flow {
            throw CancellationException("balances cancelled")
        }
        val viewModel = viewModel()
        runCurrent()

        accountRepository.activeAccounts.emit(listOf(cash))
        openingBalanceRepository.openingBalances.emit(emptyList())
        runCurrent()

        assertNull(viewModel.uiState.value.balancesObservationError)

        openingBalanceRepository.createFailure = CancellationException("create cancelled")
        viewModel.createOpeningBalance("cash", "10.00")
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.openingBalanceMutationError)
        assertNull(viewModel.uiState.value.activeOperation)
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
        assertNull(accountRepository.createdAccount)
    }

    @Test
    fun mutationSuccessCallbackBelongsOnlyToAcceptedSuccessfulRequest() = runTest(dispatcher) {
        val completion = CompletableDeferred<Unit>()
        accountRepository.createGate = completion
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

        accountRepository.mutationFailure = AccountNotFoundException("missing")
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
        accountRepository.activeAccountsFlow = flow {
            emit(listOf(account()))
            throw IllegalStateException("observation failed")
        }
        transactionRepository.allTransactionsFlow = flow {
            throw IllegalStateException("balances failed")
        }
        val viewModel = viewModel()
        runCurrent()

        accountRepository.mutationFailure = AccountNotFoundException("missing")
        viewModel.updateAccountName("missing", "Name")
        advanceUntilIdle()
        assertEquals(AccountsObservationError.Unexpected, viewModel.uiState.value.observationError)
        assertEquals(
            AccountsObservationError.Unexpected,
            viewModel.uiState.value.balancesObservationError
        )
        assertEquals(AccountsMutationError.AccountNotFound, viewModel.uiState.value.mutationError)

        viewModel.clearMutationError()
        assertEquals(AccountsObservationError.Unexpected, viewModel.uiState.value.observationError)
        assertEquals(
            AccountsObservationError.Unexpected,
            viewModel.uiState.value.balancesObservationError
        )
        assertNull(viewModel.uiState.value.mutationError)

        viewModel.updateAccountName("missing", "Name")
        advanceUntilIdle()
        assertEquals(AccountsMutationError.AccountNotFound, viewModel.uiState.value.mutationError)

        viewModel.clearObservationError()
        assertNull(viewModel.uiState.value.observationError)
        assertEquals(
            AccountsObservationError.Unexpected,
            viewModel.uiState.value.balancesObservationError
        )
        assertEquals(AccountsMutationError.AccountNotFound, viewModel.uiState.value.mutationError)

        viewModel.clearBalancesObservationError()
        assertNull(viewModel.uiState.value.balancesObservationError)
        assertEquals(AccountsMutationError.AccountNotFound, viewModel.uiState.value.mutationError)
    }

    @Test
    fun createForwardsAccountAndTracksPendingOperationUntilCompletion() = runTest(dispatcher) {
        val completion = CompletableDeferred<Unit>()
        accountRepository.createGate = completion
        val viewModel = viewModel()
        val beforeCreate = Instant.now()

        viewModel.createAccount("New account", AccountType.BANK, Currency.SAR)
        assertEquals(AccountOperation.CREATE, viewModel.uiState.value.activeOperation)
        runCurrent()
        assertEquals(AccountOperation.CREATE, viewModel.uiState.value.activeOperation)
        val created = requireNotNull(accountRepository.createdAccount)
        assertEquals("New account", created.name)
        assertEquals(AccountType.BANK, created.type)
        assertEquals(Currency.SAR, created.currency)
        UUID.fromString(created.id)
        assertEquals(created.createdAt, created.updatedAt)
        assertInstantInRange(created.createdAt, beforeCreate, Instant.now())

        viewModel.archiveAccount("cash")
        runCurrent()
        assertEquals(0, accountRepository.archiveCalls)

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
        assertEquals("cash", accountRepository.updatedId)
        assertEquals("Wallet cash", accountRepository.updatedName)
        assertInstantInRange(requireNotNull(accountRepository.updatedAt), beforeUpdate, Instant.now())
        assertNull(viewModel.uiState.value.activeOperation)

        val beforeArchive = Instant.now()
        viewModel.archiveAccount("cash")
        advanceUntilIdle()
        assertEquals("cash", accountRepository.archivedId)
        assertInstantInRange(requireNotNull(accountRepository.archivedAt), beforeArchive, Instant.now())
        assertNull(viewModel.uiState.value.activeOperation)
    }

    @Test
    fun mapsKnownMutationFailuresAndAlwaysClearsActiveOperation() = runTest(dispatcher) {
        val viewModel = viewModel()
        accountRepository.mutationFailure = AccountAlreadyExistsException("new")
        viewModel.createAccount("New account", AccountType.CASH, Currency.EGP)
        advanceUntilIdle()
        assertEquals(AccountsMutationError.DuplicateAccount, viewModel.uiState.value.mutationError)
        assertNull(viewModel.uiState.value.activeOperation)

        accountRepository.mutationFailure = AccountNotFoundException("missing")
        viewModel.updateAccountName("missing", "Name")
        advanceUntilIdle()
        assertEquals(AccountsMutationError.AccountNotFound, viewModel.uiState.value.mutationError)
        assertNull(viewModel.uiState.value.activeOperation)

        accountRepository.mutationFailure = AccountAlreadyArchivedException("cash")
        viewModel.archiveAccount("cash")
        advanceUntilIdle()
        assertEquals(
            AccountsMutationError.AccountAlreadyArchived,
            viewModel.uiState.value.mutationError
        )
        assertNull(viewModel.uiState.value.activeOperation)
    }

    @Test
    fun unarchiveAccountDelegatesToUseCaseAndClearsMutationError() = runTest(dispatcher) {
        val viewModel = viewModel()
        var successCalled = false

        viewModel.unarchiveAccount("cash") { successCalled = true }
        advanceUntilIdle()

        assertEquals("cash", accountRepository.unarchivedId)
        assertEquals(1, accountRepository.unarchiveCalls)
        assertTrue(successCalled)
        assertNull(viewModel.uiState.value.mutationError)
        assertNull(viewModel.uiState.value.activeOperation)
    }

    @Test
    fun filterSwitchesBetweenActiveAndArchivedAccounts() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        val active = account(id = "acc-active", name = "Active Account")
        val archived = account(id = "acc-archived", name = "Archived Account").copy(archivedAt = timestamp)
        accountRepository.activeAccounts.emit(listOf(active, archived))
        emitAllBalancesStreams(
            allAccounts = listOf(active, archived),
            transactions = emptyList(),
            openingBalances = emptyList()
        )
        advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.accounts.size)
        assertEquals("acc-active", viewModel.uiState.value.accounts.first().id)

        viewModel.setFilter(AccountsFilter.ARCHIVED)
        advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.accounts.size)
        assertEquals("acc-archived", viewModel.uiState.value.accounts.first().id)

        viewModel.setFilter(AccountsFilter.ACTIVE)
        advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.accounts.size)
        assertEquals("acc-active", viewModel.uiState.value.accounts.first().id)
    }

    @Test
    fun createOpeningBalanceRejectsArchivedAccountWithoutCallingRepository() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        val archived = account(id = "acc-archived", name = "Archived Account").copy(archivedAt = timestamp)
        accountRepository.activeAccounts.emit(listOf(archived))
        emitAllBalancesStreams(
            allAccounts = listOf(archived),
            transactions = emptyList(),
            openingBalances = emptyList()
        )
        advanceUntilIdle()

        var succeeded = false
        viewModel.createOpeningBalance("acc-archived", "100.00") { succeeded = true }
        advanceUntilIdle()

        assertFalse(succeeded)
        assertEquals(0, openingBalanceRepository.createCalls)
        assertEquals(
            OpeningBalanceMutationError.AccountArchived,
            viewModel.uiState.value.openingBalanceMutationError
        )
        assertNull(viewModel.uiState.value.activeOperation)
    }

    @Test
    fun mapsUnexpectedMutationFailure() = runTest(dispatcher) {
        val viewModel = viewModel()
        accountRepository.mutationFailure = IllegalArgumentException("unexpected")

        viewModel.createAccount("Cash", AccountType.CASH, Currency.EGP)
        advanceUntilIdle()

        assertEquals(AccountsMutationError.Unexpected, viewModel.uiState.value.mutationError)
        assertNull(viewModel.uiState.value.activeOperation)
    }

    @Test
    fun observationAndMutationErrorsRemainIndependentAndClearErrorPreservesOtherState() =
        runTest(dispatcher) {
            val observationFailureGate = CompletableDeferred<Unit>()
            accountRepository.activeAccountsFlow = flow {
                emit(listOf(account()))
                observationFailureGate.await()
                throw IllegalStateException("observation")
            }
            val viewModel = viewModel()
            runCurrent()
            accountRepository.mutationFailure = AccountNotFoundException("missing")
            viewModel.updateAccountName("missing", "Name")
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.observationError)
            assertEquals(AccountsMutationError.AccountNotFound, viewModel.uiState.value.mutationError)

            observationFailureGate.complete(Unit)
            runCurrent()

            assertEquals(AccountsObservationError.Unexpected, viewModel.uiState.value.observationError)
            assertEquals(AccountsMutationError.AccountNotFound, viewModel.uiState.value.mutationError)

            val mutationCompletion = CompletableDeferred<Unit>()
            accountRepository.mutationFailure = null
            accountRepository.createGate = mutationCompletion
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
            assertNull(after.balancesObservationError)
            assertNull(after.openingBalancesObservationError)
            assertNull(after.mutationError)
            assertNull(after.openingBalanceMutationError)
            mutationCompletion.complete(Unit)
            advanceUntilIdle()
        }

    private suspend fun emitAllBalancesStreams(
        allAccounts: List<Account>,
        transactions: List<Transaction>,
        openingBalances: List<OpeningBalance>
    ) {
        accountRepository.allAccounts.emit(allAccounts)
        transactionRepository.allTransactions.emit(transactions)
        openingBalanceRepository.openingBalances.emit(openingBalances)
    }

    private fun viewModel() = AccountsViewModel(
        observeAllAccounts = ObserveAllAccountsUseCase(accountRepository),
        observeAccountBalances = ObserveAccountBalancesUseCase(
            accountRepository = accountRepository,
            transactionRepository = transactionRepository,
            openingBalanceRepository = openingBalanceRepository,
            calculateAccountBalancesUseCase = CalculateAccountBalancesUseCase()
        ),
        observeAllOpeningBalances = ObserveAllOpeningBalancesUseCase(openingBalanceRepository),
        createAccountUseCase = CreateAccountUseCase(accountRepository),
        updateAccountNameUseCase = UpdateAccountNameUseCase(accountRepository),
        archiveAccountUseCase = ArchiveAccountUseCase(accountRepository),
        unarchiveAccountUseCase = UnarchiveAccountUseCase(accountRepository),
        createOpeningBalanceUseCase = CreateOpeningBalanceUseCase(openingBalanceRepository),
        preferencesRepository = preferencesRepository
    )

    private fun account(
        id: String = "cash",
        currency: Currency = Currency.EGP,
        name: String = "Cash",
        createdAt: Instant = timestamp
    ) = Account(
        id = id,
        name = name,
        type = AccountType.CASH,
        currency = currency,
        createdAt = createdAt,
        updatedAt = createdAt
    )

    private fun openingBalance(
        id: String,
        accountId: String,
        minorUnits: Long,
        currency: Currency,
        effectiveAt: Instant = timestamp,
        createdAt: Instant = timestamp
    ) = OpeningBalance(
        id = id,
        accountId = accountId,
        amount = Money(minorUnits, currency),
        effectiveAt = effectiveAt,
        createdAt = createdAt
    )

    private fun income(
        id: String,
        destinationAccountId: String,
        minorUnits: Long,
        currency: Currency
    ) = IncomeTransaction(
        id = id,
        occurredAt = timestamp,
        createdAt = timestamp,
        destinationAccountId = destinationAccountId,
        amount = Money(minorUnits, currency),
        reportingRate = ReportingRateSnapshot(
            currency = currency,
            egpPerUnit = if (currency == Currency.EGP) BigDecimal.ONE else BigDecimal("50"),
            recordedAt = timestamp
        )
    )

    private fun expense(
        id: String,
        sourceAccountId: String,
        minorUnits: Long,
        currency: Currency
    ) = ExpenseTransaction(
        id = id,
        occurredAt = timestamp,
        createdAt = timestamp,
        sourceAccountId = sourceAccountId,
        amount = Money(minorUnits, currency),
        categoryId = "cat",
        reportingRate = ReportingRateSnapshot(
            currency = currency,
            egpPerUnit = if (currency == Currency.EGP) BigDecimal.ONE else BigDecimal("50"),
            recordedAt = timestamp
        )
    )

    private fun assertInstantInRange(actual: Instant, start: Instant, end: Instant) {
        assertEquals(true, !actual.isBefore(start) && !actual.isAfter(end))
    }

    private class FakeAccountRepository : AccountRepository {
        val activeAccounts = MutableSharedFlow<List<Account>>(extraBufferCapacity = 4)
        val allAccounts = MutableSharedFlow<List<Account>>(extraBufferCapacity = 4)
        var activeAccountsFlow: Flow<List<Account>> = activeAccounts
        var allAccountsFlow: Flow<List<Account>> = allAccounts
        var allFlowFactory: ((Int) -> Flow<List<Account>>)? = null
        var observeActiveCalls = 0
        var observeAllCalls = 0
        var mutationFailure: Exception? = null
        var createGate: CompletableDeferred<Unit>? = null
        var createdAccount: Account? = null
        var updatedId: String? = null
        var updatedName: String? = null
        var updatedAt: Instant? = null
        var archivedId: String? = null
        var archivedAt: Instant? = null
        var archiveCalls = 0

        override fun observeAll(): Flow<List<Account>> {
            observeAllCalls++
            allFlowFactory?.let { return it(observeAllCalls) }
            return if (observeAllCalls == 1) activeAccountsFlow else allAccountsFlow
        }

        override fun observeActive(): Flow<List<Account>> {
            observeActiveCalls++
            return activeAccountsFlow
        }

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

        var unarchiveCalls = 0
        var unarchivedId: String? = null
        var unarchivedAt: Instant? = null

        override suspend fun unarchive(id: String, unarchivedAt: Instant) {
            unarchiveCalls++
            mutationFailure?.let { throw it }
            unarchivedId = id
            this.unarchivedAt = unarchivedAt
        }
    }

    private class FakeTransactionRepository : TransactionRepository {
        val allTransactions = MutableSharedFlow<List<Transaction>>(extraBufferCapacity = 4)
        var allTransactionsFlow: Flow<List<Transaction>> = allTransactions
        var observeAllCalls = 0

        override fun observeAll(): Flow<List<Transaction>> {
            observeAllCalls++
            return allTransactionsFlow
        }

        override fun observeForAccount(accountId: String): Flow<List<Transaction>> =
            MutableSharedFlow()

        override suspend fun getById(id: String): Transaction? = null
        override suspend fun create(transaction: Transaction) = Unit
        override suspend fun createTransferWithFee(transfer: TransferTransaction, fee: ExpenseTransaction?) = Unit
        override suspend fun void(id: String, voidedAt: Instant) = Unit
    }

    private class FakeOpeningBalanceRepository : OpeningBalanceRepository {
        val openingBalances = MutableSharedFlow<List<OpeningBalance>>(extraBufferCapacity = 4)
        var allFlowFactory: ((Int) -> Flow<List<OpeningBalance>>)? = null
        var observeAllCalls = 0
        var createCalls = 0
        var createFailure: Throwable? = null
        var createGate: CompletableDeferred<Unit>? = null
        val createdEntries = mutableListOf<OpeningBalance>()

        override fun observeAll(): Flow<List<OpeningBalance>> {
            observeAllCalls++
            return allFlowFactory?.invoke(observeAllCalls) ?: openingBalances
        }

        override suspend fun getById(id: String): OpeningBalance? = null
        override suspend fun getByAccountId(accountId: String): OpeningBalance? = null

        override suspend fun create(openingBalance: OpeningBalance) {
            createCalls++
            createFailure?.let { throw it }
            createGate?.await()
            createdEntries.add(openingBalance)
        }
    }

    @Test
    fun defaultsToEgpCurrencyBeforePreferencesEmit() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()

        assertEquals(Currency.EGP, viewModel.uiState.value.defaultCurrency)
    }

    @Test
    fun updatesDefaultCurrencyWhenPreferencesEmitAndChange() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()

        preferencesRepository.preferencesFlow.emit(AppPreferences(defaultCurrency = Currency.SAR))
        runCurrent()
        assertEquals(Currency.SAR, viewModel.uiState.value.defaultCurrency)

        preferencesRepository.preferencesFlow.emit(AppPreferences(defaultCurrency = Currency.USD))
        runCurrent()
        assertEquals(Currency.USD, viewModel.uiState.value.defaultCurrency)
    }

    @Test
    fun preferenceObservationFailureDoesNotBreakAccountObservationOrLoadingState() =
        runTest(dispatcher) {
            preferencesRepository.overrideFlow = flow { throw RuntimeException("prefs failed") }
            val viewModel = viewModel()
            runCurrent()

            accountRepository.activeAccounts.emit(listOf(account("cash", Currency.EGP)))
            emitAllBalancesStreams(
                allAccounts = listOf(account("cash", Currency.EGP)),
                transactions = emptyList(),
                openingBalances = emptyList()
            )
            runCurrent()

            assertEquals(Currency.EGP, viewModel.uiState.value.defaultCurrency)
            assertEquals(false, viewModel.uiState.value.isLoading)
            assertEquals(true, viewModel.uiState.value.hasObservedAccounts)
            assertNull(viewModel.uiState.value.observationError)
            assertEquals(listOf("cash"), viewModel.uiState.value.accounts.map { it.id })
        }

    @Test
    fun changingDefaultCurrencyDoesNotAlterExistingAccountsOrExplicitAccountCreation() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            runCurrent()

            val existingAccount = account("cash", Currency.EGP)
            accountRepository.activeAccounts.emit(listOf(existingAccount))
            emitAllBalancesStreams(
                allAccounts = listOf(existingAccount),
                transactions = emptyList(),
                openingBalances = emptyList()
            )
            preferencesRepository.preferencesFlow.emit(AppPreferences(defaultCurrency = Currency.USD))
            runCurrent()

            assertEquals(Currency.USD, viewModel.uiState.value.defaultCurrency)
            assertEquals("EGP", viewModel.uiState.value.accounts.single().currencyCode)
            assertEquals("0.00 EGP", viewModel.uiState.value.accounts.single().currentBalanceDisplay)

            viewModel.createAccount("Riyadh Wallet", AccountType.CASH, Currency.SAR)
            advanceUntilIdle()

            assertEquals(Currency.SAR, accountRepository.createdAccount?.currency)
        }

    private class FakePreferencesRepository : PreferencesRepository {
        val preferencesFlow = MutableSharedFlow<AppPreferences>(extraBufferCapacity = 4)
        var overrideFlow: Flow<AppPreferences>? = null

        override val preferences: Flow<AppPreferences>
            get() = overrideFlow ?: preferencesFlow

        override suspend fun updateThemeMode(mode: AppThemeMode) = Unit

        override suspend fun updateDefaultCurrency(currency: Currency) = Unit
    }

    private companion object {
        val timestamp: Instant = Instant.parse("2026-12-15T10:00:00Z")
    }
}
