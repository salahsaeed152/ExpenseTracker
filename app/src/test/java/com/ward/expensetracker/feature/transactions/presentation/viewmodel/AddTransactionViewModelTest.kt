package com.ward.expensetracker.feature.transactions.presentation.viewmodel

import androidx.lifecycle.ViewModelStore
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
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveActiveAccountsUseCase
import com.ward.expensetracker.feature.categories.domain.repository.CategoryRepository
import com.ward.expensetracker.feature.categories.domain.usecase.ObserveActiveCategoriesUseCase
import com.ward.expensetracker.feature.transactions.domain.repository.*
import com.ward.expensetracker.feature.transactions.domain.usecase.CreateTransactionUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.CreateTransferWithFeeUseCase
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormType
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AddTransactionViewModelTest {
    private lateinit var dispatcher: TestDispatcher
    private lateinit var accountRepository: FakeAccountRepository
    private lateinit var categoryRepository: FakeCategoryRepository
    private lateinit var transactionRepository: FakeTransactionRepository
    private lateinit var viewModelStore: ViewModelStore

    @Before
    fun setUp() {
        dispatcher = StandardTestDispatcher()
        kotlinx.coroutines.Dispatchers.setMain(dispatcher)
        accountRepository = FakeAccountRepository()
        categoryRepository = FakeCategoryRepository()
        transactionRepository = FakeTransactionRepository()
        viewModelStore = ViewModelStore()
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        kotlinx.coroutines.Dispatchers.resetMain()
    }

    @Test
    fun startsLoadingAndObservesActiveAccountsAndCategoriesIndependently() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertEquals(TransactionFormType.EXPENSE, viewModel.uiState.value.form.type)
        assertTrue(viewModel.uiState.value.isLoadingAccounts)
        assertTrue(viewModel.uiState.value.isLoadingCategories)
        runCurrent()

        accountRepository.accounts.emit(listOf(account("cash", Currency.EGP), account("usd", Currency.USD)))
        categoryRepository.categories.emit(listOf(category("income", CategoryType.INCOME), category("expense")))
        runCurrent()

        assertFalse(viewModel.uiState.value.isLoadingAccounts)
        assertFalse(viewModel.uiState.value.isLoadingCategories)
        assertEquals(listOf("cash", "usd"), viewModel.uiState.value.accounts.map { it.id })
        assertEquals(listOf("EGP", "USD"), viewModel.uiState.value.accounts.map { it.currencyCode })
        assertEquals(listOf("income", "expense"), viewModel.uiState.value.categories.map { it.id })
        assertEquals(1, accountRepository.observeActiveCalls)
        assertEquals(1, categoryRepository.observeActiveCalls)
    }

    @Test
    fun independentObservationFailuresPreserveListsAndFormAndRetryIndependently() = runTest(dispatcher) {
        val accountFailure = IllegalStateException("accounts failed")
        val categoryFailure = IllegalStateException("categories failed")
        accountRepository.accountsFlow = flow {
            emit(listOf(account("cash", Currency.EGP)))
            throw accountFailure
        }
        categoryRepository.categoriesFlow = flow {
            emit(listOf(category("expense")))
            throw categoryFailure
        }
        val viewModel = viewModel()
        runCurrent()
        viewModel.selectType(TransactionFormType.EXPENSE)
        viewModel.selectSourceAccount("cash")
        viewModel.updateAmount("12.50")

        assertEquals(AddTransactionObservationError.Unexpected, viewModel.uiState.value.accountsObservationError)
        assertEquals(AddTransactionObservationError.Unexpected, viewModel.uiState.value.categoriesObservationError)
        assertEquals(listOf("cash"), viewModel.uiState.value.accounts.map { it.id })
        assertEquals(listOf("expense"), viewModel.uiState.value.categories.map { it.id })
        assertEquals("12.50", viewModel.uiState.value.form.amountText)

        val retryAccounts = MutableSharedFlow<List<Account>>(extraBufferCapacity = 1)
        accountRepository.accountsFlow = retryAccounts
        viewModel.retryAccountsObservation()
        runCurrent()
        retryAccounts.emit(listOf(account("cash", Currency.EGP), account("bank", Currency.EGP)))
        runCurrent()
        assertNull(viewModel.uiState.value.accountsObservationError)
        assertEquals(listOf("cash", "bank"), viewModel.uiState.value.accounts.map { it.id })
        assertEquals(listOf("expense"), viewModel.uiState.value.categories.map { it.id })
        assertEquals("12.50", viewModel.uiState.value.form.amountText)
    }

    @Test
    fun categoryObservationCanFailAndRetryWithoutStoppingAccounts() = runTest(dispatcher) {
        categoryRepository.categoriesFlow = flow { throw IllegalStateException("categories") }
        val viewModel = viewModel()
        runCurrent()
        accountRepository.accounts.emit(listOf(account("cash", Currency.EGP)))
        runCurrent()
        assertEquals(listOf("cash"), viewModel.uiState.value.accounts.map { it.id })
        assertEquals(AddTransactionObservationError.Unexpected, viewModel.uiState.value.categoriesObservationError)

        val retryCategories = MutableSharedFlow<List<Category>>(extraBufferCapacity = 1)
        categoryRepository.categoriesFlow = retryCategories
        viewModel.retryCategoriesObservation()
        runCurrent()
        retryCategories.emit(listOf(category("expense")))
        runCurrent()
        assertNull(viewModel.uiState.value.categoriesObservationError)
        assertEquals(listOf("expense"), viewModel.uiState.value.categories.map { it.id })
        assertEquals(listOf("cash"), viewModel.uiState.value.accounts.map { it.id })
    }

    @Test
    fun resolvesDomainSelectionsAndSubmitsIncomeExpenseAndBothTransferKinds() = runTest(dispatcher) {
        val viewModel = viewModel()
        observeDefaults(this)
        val before = Instant.now()

        viewModel.selectType(TransactionFormType.INCOME)
        viewModel.selectDestinationAccount("cash")
        viewModel.selectCategory("income")
        viewModel.updateAmount("10.25")
        var incomeSucceeded = false
        viewModel.submit { incomeSucceeded = true }
        advanceUntilIdle()
        val income = transactionRepository.created.single() as IncomeTransaction
        assertEquals("cash", income.destinationAccountId)
        assertEquals("income", income.categoryId)
        assertEquals(Money(1_025, Currency.EGP), income.amount)
        assertEquals(BigDecimal.ONE, income.reportingRate.egpPerUnit)
        assertEquals(income.createdAt, income.occurredAt)
        assertTrue(!income.createdAt.isBefore(before))
        assertTrue(incomeSucceeded)
        assertEquals(AddTransactionFormState(), viewModel.uiState.value.form)

        viewModel.selectType(TransactionFormType.EXPENSE)
        viewModel.selectSourceAccount("usd")
        viewModel.selectCategory("expense")
        viewModel.updateAmount("2.50")
        viewModel.updateReportingRate("50.25")
        viewModel.updateNote("  Coffee  ")
        viewModel.submit()
        advanceUntilIdle()
        val expense = transactionRepository.created.last() as ExpenseTransaction
        assertEquals("usd", expense.sourceAccountId)
        assertEquals("expense", expense.categoryId)
        assertEquals(Money(250, Currency.USD), expense.amount)
        assertEquals(BigDecimal("50.25"), expense.reportingRate.egpPerUnit)
        assertEquals("Coffee", expense.note)

        viewModel.selectType(TransactionFormType.TRANSFER)
        viewModel.selectSourceAccount("cash")
        viewModel.selectDestinationAccount("bank")
        viewModel.updateAmount("5")
        viewModel.submit()
        advanceUntilIdle()
        val sameCurrency = transactionRepository.created.last() as TransferTransaction
        assertEquals(Money(500, Currency.EGP), sameCurrency.sentAmount)
        assertEquals(sameCurrency.sentAmount, sameCurrency.receivedAmount)
        assertNull(sameCurrency.appliedRate)

        viewModel.selectType(TransactionFormType.TRANSFER)
        viewModel.selectSourceAccount("cash")
        viewModel.selectDestinationAccount("usd")
        viewModel.updateAmount("5")
        viewModel.updateReceivedAmount("3.14")
        viewModel.updateTransferRate("0.628")
        viewModel.submit()
        advanceUntilIdle()
        val crossCurrency = transactionRepository.created.last() as TransferTransaction
        assertEquals(Money(500, Currency.EGP), crossCurrency.sentAmount)
        assertEquals(Money(314, Currency.USD), crossCurrency.receivedAmount)
        assertEquals(Currency.EGP, crossCurrency.appliedRate?.fromCurrency)
        assertEquals(Currency.USD, crossCurrency.appliedRate?.toCurrency)
        assertEquals(BigDecimal("0.628"), crossCurrency.appliedRate?.toPerFrom)
    }

    @Test
    fun typeChangesPreserveAmountAndCompatibleCategoryAndRelevantFields() = runTest(dispatcher) {
        val viewModel = viewModel()
        observeDefaults(this)
        viewModel.selectCategory("income")
        viewModel.selectType(TransactionFormType.INCOME)
        viewModel.selectDestinationAccount("cash")
        assertEquals("income", viewModel.uiState.value.form.categoryId)

        viewModel.updateAmount("9")
        viewModel.updateNote("keep note")
        viewModel.selectType(TransactionFormType.EXPENSE)
        assertNull(viewModel.uiState.value.form.categoryId)
        assertEquals("9", viewModel.uiState.value.form.amountText)
        assertEquals("keep note", viewModel.uiState.value.form.noteText)
        assertNull(viewModel.uiState.value.form.destinationAccountId)

        viewModel.selectCategory("expense")
        viewModel.selectType(TransactionFormType.TRANSFER)
        assertNull(viewModel.uiState.value.form.categoryId)
        assertEquals("9", viewModel.uiState.value.form.amountText)
        assertEquals("keep note", viewModel.uiState.value.form.noteText)
        assertEquals(emptyList<com.ward.expensetracker.feature.transactions.presentation.model.CategoryUiModel>(), viewModel.uiState.value.availableCategories)

        viewModel.selectType(TransactionFormType.INCOME)
        assertEquals("9", viewModel.uiState.value.form.amountText)
    }

    @Test
    fun accountCurrencyChangesPreserveAmountAndClearOnlyDependentRateFields() = runTest(dispatcher) {
        val viewModel = viewModel()
        observeDefaults(this)
        viewModel.selectType(TransactionFormType.EXPENSE)
        viewModel.selectSourceAccount("cash")
        viewModel.selectCategory("expense")
        viewModel.updateNote("Coffee")
        viewModel.updateAmount("4")
        viewModel.updateReportingRate("1")
        viewModel.selectSourceAccount("bank") // same currency preserves all values
        assertEquals("4", viewModel.uiState.value.form.amountText)
        assertEquals("1", viewModel.uiState.value.form.reportingRateText)
        assertEquals("expense", viewModel.uiState.value.form.categoryId)
        assertEquals("Coffee", viewModel.uiState.value.form.noteText)
        viewModel.selectSourceAccount("usd") // different currency preserves amount and unrelated fields
        assertEquals("4", viewModel.uiState.value.form.amountText)
        assertEquals("", viewModel.uiState.value.form.reportingRateText)
        assertEquals("expense", viewModel.uiState.value.form.categoryId)
        assertEquals("Coffee", viewModel.uiState.value.form.noteText)
        assertEquals(
            "USD",
            viewModel.uiState.value.accounts.first { it.id == viewModel.uiState.value.form.sourceAccountId }.currencyCode
        )

        viewModel.selectType(TransactionFormType.TRANSFER)
        viewModel.selectSourceAccount("cash")
        viewModel.selectDestinationAccount("usd")
        viewModel.updateAmount("10")
        viewModel.updateReceivedAmount("6")
        viewModel.updateTransferRate("0.6")
        viewModel.selectSourceAccount("bank") // same source currency keeps values/rate
        assertEquals("10", viewModel.uiState.value.form.amountText)
        assertEquals("6", viewModel.uiState.value.form.receivedAmountText)
        assertEquals("0.6", viewModel.uiState.value.form.transferRateText)
        viewModel.selectSourceAccount("usd") // different currency, same-currency pair
        assertEquals("10", viewModel.uiState.value.form.amountText)
        assertEquals("", viewModel.uiState.value.form.receivedAmountText)
        assertEquals("", viewModel.uiState.value.form.transferRateText)
    }

    @Test
    fun destinationCurrencyChangesPreserveAmountAndClearRateFieldsOnly() = runTest(dispatcher) {
        val viewModel = viewModel()
        observeDefaults(this)
        viewModel.selectType(TransactionFormType.INCOME)
        viewModel.selectDestinationAccount("cash")
        viewModel.selectCategory("income")
        viewModel.updateNote("Salary")
        viewModel.updateAmount("8")
        viewModel.updateReportingRate("1")
        viewModel.selectDestinationAccount("bank")
        assertEquals("8", viewModel.uiState.value.form.amountText)
        assertEquals("1", viewModel.uiState.value.form.reportingRateText)
        viewModel.selectDestinationAccount("usd")
        assertEquals("8", viewModel.uiState.value.form.amountText)
        assertEquals("", viewModel.uiState.value.form.reportingRateText)
        assertEquals("income", viewModel.uiState.value.form.categoryId)
        assertEquals("Salary", viewModel.uiState.value.form.noteText)
        assertEquals(
            "USD",
            viewModel.uiState.value.accounts.first { it.id == viewModel.uiState.value.form.destinationAccountId }.currencyCode
        )

        viewModel.selectType(TransactionFormType.TRANSFER)
        viewModel.selectSourceAccount("cash")
        viewModel.selectDestinationAccount("usd")
        viewModel.updateAmount("10")
        viewModel.updateReceivedAmount("6")
        viewModel.updateTransferRate("0.6")
        viewModel.selectDestinationAccount("sar")
        assertEquals("10", viewModel.uiState.value.form.amountText)
        assertEquals("", viewModel.uiState.value.form.receivedAmountText)
        assertEquals("", viewModel.uiState.value.form.transferRateText)
    }

    @Test
    fun firstSourceSelectionEnablesAmountEntryAndPreservesUnrelatedFields() = runTest(dispatcher) {
        val egpExpenseViewModel = viewModel()
        observeDefaults(this)
        assertFalse(egpExpenseViewModel.uiState.value.isAmountEntryEnabled)
        assertEquals(AmountEntryRequirement.SELECT_ACCOUNT, egpExpenseViewModel.uiState.value.amountEntryRequirement)
        egpExpenseViewModel.updateAmount("125.50")
        egpExpenseViewModel.updateReportingRate("50")
        egpExpenseViewModel.selectCategory("expense")
        egpExpenseViewModel.updateNote("Groceries")
        assertEquals("", egpExpenseViewModel.uiState.value.form.amountText)
        assertEquals("", egpExpenseViewModel.uiState.value.form.reportingRateText)

        egpExpenseViewModel.selectSourceAccount("cash")
        assertTrue(egpExpenseViewModel.uiState.value.isAmountEntryEnabled)
        assertEquals(AmountEntryRequirement.READY, egpExpenseViewModel.uiState.value.amountEntryRequirement)
        egpExpenseViewModel.updateAmount("125.50")

        assertEquals(TransactionFormType.EXPENSE, egpExpenseViewModel.uiState.value.form.type)
        assertEquals("125.50", egpExpenseViewModel.uiState.value.form.amountText)
        assertEquals("expense", egpExpenseViewModel.uiState.value.form.categoryId)
        assertEquals("Groceries", egpExpenseViewModel.uiState.value.form.noteText)
        assertEquals(
            "EGP",
            egpExpenseViewModel.uiState.value.accounts
                .first { it.id == egpExpenseViewModel.uiState.value.form.sourceAccountId }
                .currencyCode
        )

        val transferViewModel = viewModel()
        observeDefaults(this)
        transferViewModel.selectType(TransactionFormType.TRANSFER)
        assertEquals(
            AmountEntryRequirement.SELECT_BOTH_TRANSFER_ACCOUNTS,
            transferViewModel.uiState.value.amountEntryRequirement
        )
        transferViewModel.updateAmount("8")
        transferViewModel.updateReceivedAmount("4")
        transferViewModel.updateTransferRate("0.5")
        assertEquals("", transferViewModel.uiState.value.form.amountText)
        assertEquals("", transferViewModel.uiState.value.form.receivedAmountText)
        assertEquals("", transferViewModel.uiState.value.form.transferRateText)

        transferViewModel.selectDestinationAccount("usd")
        assertFalse(transferViewModel.uiState.value.isAmountEntryEnabled)
        assertEquals(
            AmountEntryRequirement.SELECT_SOURCE_ACCOUNT,
            transferViewModel.uiState.value.amountEntryRequirement
        )
        transferViewModel.updateAmount("8")
        assertEquals("", transferViewModel.uiState.value.form.amountText)

        transferViewModel.selectSourceAccount("cash")
        assertTrue(transferViewModel.uiState.value.isAmountEntryEnabled)
        transferViewModel.updateAmount("8")
        transferViewModel.updateReceivedAmount("4")
        transferViewModel.updateTransferRate("0.5")
        assertEquals("8", transferViewModel.uiState.value.form.amountText)
        assertEquals("4", transferViewModel.uiState.value.form.receivedAmountText)
        assertEquals("0.5", transferViewModel.uiState.value.form.transferRateText)
    }

    @Test
    fun firstDestinationSelectionGatesIncomeAndTransferUntilRequiredAccountsAreSelected() = runTest(dispatcher) {
        val incomeViewModel = viewModel()
        observeDefaults(this)
        incomeViewModel.selectType(TransactionFormType.INCOME)
        assertFalse(incomeViewModel.uiState.value.isAmountEntryEnabled)
        assertEquals(AmountEntryRequirement.SELECT_ACCOUNT, incomeViewModel.uiState.value.amountEntryRequirement)
        incomeViewModel.updateAmount("4")
        incomeViewModel.updateReportingRate("50")
        incomeViewModel.updateNote("keep note")
        assertEquals("", incomeViewModel.uiState.value.form.amountText)
        assertEquals("", incomeViewModel.uiState.value.form.reportingRateText)
        assertEquals("keep note", incomeViewModel.uiState.value.form.noteText)

        incomeViewModel.selectDestinationAccount("usd")
        assertTrue(incomeViewModel.uiState.value.isAmountEntryEnabled)
        incomeViewModel.updateAmount("4")
        assertEquals("4", incomeViewModel.uiState.value.form.amountText)
        assertEquals("keep note", incomeViewModel.uiState.value.form.noteText)

        val transferViewModel = viewModel()
        observeDefaults(this)
        transferViewModel.selectType(TransactionFormType.TRANSFER)
        transferViewModel.selectSourceAccount("cash")
        assertFalse(transferViewModel.uiState.value.isAmountEntryEnabled)
        assertEquals(
            AmountEntryRequirement.SELECT_DESTINATION_ACCOUNT,
            transferViewModel.uiState.value.amountEntryRequirement
        )
        transferViewModel.updateAmount("8")
        assertEquals("", transferViewModel.uiState.value.form.amountText)

        transferViewModel.selectDestinationAccount("usd")
        assertTrue(transferViewModel.uiState.value.isAmountEntryEnabled)
        transferViewModel.updateAmount("8")
        assertEquals("8", transferViewModel.uiState.value.form.amountText)
    }

    @Test
    fun emptyAndArchivedAccountsKeepAmountEntryDisabled() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        accountRepository.accounts.emit(emptyList())
        categoryRepository.categories.emit(listOf(category("expense")))
        runCurrent()

        assertFalse(viewModel.uiState.value.isAmountEntryEnabled)
        assertEquals(AmountEntryRequirement.NO_ACTIVE_ACCOUNTS, viewModel.uiState.value.amountEntryRequirement)
        viewModel.updateAmount("50")
        assertEquals("", viewModel.uiState.value.form.amountText)

        val archived = Account(
            id = "archived-egp",
            name = "Old Cash",
            type = AccountType.CASH,
            currency = Currency.EGP,
            createdAt = timestamp,
            updatedAt = timestamp,
            archivedAt = timestamp.plusSeconds(60)
        )
        accountRepository.accounts.emit(listOf(archived))
        runCurrent()

        assertTrue(viewModel.uiState.value.accounts.isEmpty())
        assertEquals(AmountEntryRequirement.NO_ACTIVE_ACCOUNTS, viewModel.uiState.value.amountEntryRequirement)
        viewModel.selectSourceAccount("archived-egp")
        assertNull(viewModel.uiState.value.form.sourceAccountId)
        assertFalse(viewModel.uiState.value.isAmountEntryEnabled)
        viewModel.updateAmount("50")
        assertEquals("", viewModel.uiState.value.form.amountText)
    }

    @Test
    fun transferWithSameSourceAndDestinationBlocksAmountEntry() = runTest(dispatcher) {
        val viewModel = viewModel()
        observeDefaults(this)
        viewModel.selectType(TransactionFormType.TRANSFER)
        viewModel.selectSourceAccount("cash")
        viewModel.selectDestinationAccount("cash")

        assertFalse(viewModel.uiState.value.isAmountEntryEnabled)
        assertEquals(
            AmountEntryRequirement.SELECT_DIFFERENT_TRANSFER_ACCOUNTS,
            viewModel.uiState.value.amountEntryRequirement
        )
        viewModel.updateAmount("20")
        assertEquals("", viewModel.uiState.value.form.amountText)
    }

    @Test
    fun changingTransferSourceBetweenForeignCurrenciesPreservesAmountAndReceivedAmount() = runTest(dispatcher) {
        val viewModel = viewModel()
        observeDefaults(this)
        viewModel.selectType(TransactionFormType.TRANSFER)
        viewModel.selectSourceAccount("usd")
        viewModel.selectDestinationAccount("cash")
        viewModel.updateAmount("10")
        viewModel.updateReceivedAmount("37")
        viewModel.updateTransferRate("3.7")

        viewModel.selectSourceAccount("sar")

        assertEquals("10", viewModel.uiState.value.form.amountText)
        assertEquals("", viewModel.uiState.value.form.transferRateText)
        assertEquals("37", viewModel.uiState.value.form.receivedAmountText)
    }

    @Test
    fun defaultsToExpenseAndDoesNotAutoSelectWhenMultipleAccountsExist() = runTest(dispatcher) {
        val viewModel = viewModel()
        observeDefaults(this)

        assertEquals(TransactionFormType.EXPENSE, viewModel.uiState.value.form.type)
        assertNull(viewModel.uiState.value.form.sourceAccountId)
        assertNull(viewModel.uiState.value.form.destinationAccountId)
        assertFalse(viewModel.uiState.value.isAmountEntryEnabled)
    }

    @Test
    fun enteringAmountThenSwitchingAccountCurrenciesPreservesAmountAndSubmitsWithNewCurrency() = runTest(dispatcher) {
        val viewModel = viewModel()
        observeDefaults(this)

        viewModel.selectSourceAccount("cash")
        assertTrue(viewModel.uiState.value.isAmountEntryEnabled)
        viewModel.updateAmount("25.75")
        viewModel.selectCategory("expense")
        viewModel.updateNote("Dinner")
        assertEquals("25.75", viewModel.uiState.value.form.amountText)

        viewModel.selectSourceAccount("usd")
        assertEquals("25.75", viewModel.uiState.value.form.amountText)
        assertEquals("expense", viewModel.uiState.value.form.categoryId)
        assertEquals("Dinner", viewModel.uiState.value.form.noteText)

        viewModel.updateReportingRate("49.50")
        viewModel.submit()
        advanceUntilIdle()

        val saved = transactionRepository.created.single() as ExpenseTransaction
        assertEquals("usd", saved.sourceAccountId)
        assertEquals(Money(2_575, Currency.USD), saved.amount)
        assertEquals(BigDecimal("49.50"), saved.reportingRate.egpPerUnit)
        assertEquals("expense", saved.categoryId)
        assertEquals("Dinner", saved.note)
        assertEquals(TransactionFormType.EXPENSE, viewModel.uiState.value.form.type)
    }

    @Test
    fun accountObservationFailureDoesNotStopCategoryObservation() = runTest(dispatcher) {
        accountRepository.accountsFlow = flow { throw IllegalStateException("accounts failed") }
        val viewModel = viewModel()
        runCurrent()
        assertEquals(AddTransactionObservationError.Unexpected, viewModel.uiState.value.accountsObservationError)

        categoryRepository.categories.emit(listOf(category("expense")))
        runCurrent()

        assertEquals(AddTransactionObservationError.Unexpected, viewModel.uiState.value.accountsObservationError)
        assertNull(viewModel.uiState.value.categoriesObservationError)
        assertEquals(listOf("expense"), viewModel.uiState.value.categories.map { it.id })
        assertFalse(viewModel.uiState.value.isLoadingCategories)
    }

    @Test
    fun accountAndCategoryDisappearanceClearsOnlySpecifiedFields() = runTest(dispatcher) {
        val viewModel = viewModel()
        observeDefaults(this)
        viewModel.selectType(TransactionFormType.TRANSFER)
        viewModel.selectSourceAccount("cash")
        viewModel.selectDestinationAccount("usd")
        viewModel.updateAmount("10")
        viewModel.updateReceivedAmount("7")
        viewModel.updateTransferRate("0.7")

        accountRepository.accounts.emit(listOf(account("usd", Currency.USD)))
        runCurrent()
        assertNull(viewModel.uiState.value.form.sourceAccountId)
        assertEquals("", viewModel.uiState.value.form.amountText)
        assertEquals("", viewModel.uiState.value.form.transferRateText)
        assertEquals("7", viewModel.uiState.value.form.receivedAmountText)

        viewModel.selectSourceAccount("cash")
        assertNull(viewModel.uiState.value.form.sourceAccountId) // unavailable account cannot be re-selected
        accountRepository.accounts.emit(listOf(account("cash", Currency.EGP), account("usd", Currency.USD)))
        runCurrent()
        viewModel.selectSourceAccount("cash")
        viewModel.updateAmount("10")
        viewModel.updateTransferRate("0.7")
        accountRepository.accounts.emit(listOf(account("cash", Currency.EGP)))
        runCurrent()
        assertNull(viewModel.uiState.value.form.destinationAccountId)
        assertEquals("10", viewModel.uiState.value.form.amountText)
        assertEquals("", viewModel.uiState.value.form.receivedAmountText)
        assertEquals("", viewModel.uiState.value.form.transferRateText)

        viewModel.selectType(TransactionFormType.EXPENSE)
        viewModel.selectSourceAccount("cash")
        viewModel.selectCategory("expense")
        viewModel.updateAmount("4")
        categoryRepository.categories.emit(listOf(category("income", CategoryType.INCOME)))
        runCurrent()
        assertNull(viewModel.uiState.value.form.categoryId)
        assertEquals("4", viewModel.uiState.value.form.amountText)
    }

    @Test
    fun incomeDestinationAndExpenseSourceDisappearanceClearsTheirCurrencyFields() = runTest(dispatcher) {
        val viewModel = viewModel()
        observeDefaults(this)
        viewModel.selectType(TransactionFormType.INCOME)
        viewModel.selectDestinationAccount("cash")
        viewModel.updateAmount("8")
        viewModel.updateReportingRate("1")
        accountRepository.accounts.emit(listOf(account("usd", Currency.USD)))
        runCurrent()
        assertNull(viewModel.uiState.value.form.destinationAccountId)
        assertEquals("", viewModel.uiState.value.form.amountText)
        assertEquals("", viewModel.uiState.value.form.reportingRateText)

        viewModel.selectType(TransactionFormType.EXPENSE)
        viewModel.selectSourceAccount("usd")
        viewModel.updateAmount("3")
        viewModel.updateReportingRate("50")
        accountRepository.accounts.emit(listOf(account("cash", Currency.EGP)))
        runCurrent()
        assertNull(viewModel.uiState.value.form.sourceAccountId)
        assertEquals("", viewModel.uiState.value.form.amountText)
        assertEquals("", viewModel.uiState.value.form.reportingRateText)
    }

    @Test
    fun mapperValidationErrorDoesNotCallRepositoryOrDiscardForm() = runTest(dispatcher) {
        val viewModel = viewModel()
        observeDefaults(this)
        viewModel.selectType(TransactionFormType.INCOME)
        viewModel.selectDestinationAccount("cash")
        viewModel.updateAmount("not-a-number")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(0, transactionRepository.createCalls)
        assertEquals("not-a-number", viewModel.uiState.value.form.amountText)
        assertEquals(
            com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormValidationError.InvalidDecimal(
                com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormField.AMOUNT
            ),
            viewModel.uiState.value.validationError
        )
        assertFalse(viewModel.uiState.value.isSubmitting)
    }

    @Test
    fun mapsEveryRelevantRepositoryExceptionAndPreservesFormOnFailure() = runTest(dispatcher) {
        val viewModel = viewModel()
        observeDefaults(this)
        viewModel.selectType(TransactionFormType.EXPENSE)
        viewModel.selectSourceAccount("cash")
        viewModel.selectCategory("expense")
        viewModel.updateAmount("12")
        val originalForm = viewModel.uiState.value.form
        val cases = listOf(
            TransactionAlreadyExistsException("id") to AddTransactionSubmissionError.DuplicateTransaction,
            ReferencedAccountNotFoundException("id") to AddTransactionSubmissionError.AccountNotFound,
            ReferencedAccountArchivedException("id") to AddTransactionSubmissionError.AccountArchived,
            TransactionAccountCurrencyMismatchException("id") to AddTransactionSubmissionError.AccountCurrencyMismatch,
            ReferencedCategoryNotFoundException("id") to AddTransactionSubmissionError.CategoryNotFound,
            ReferencedCategoryArchivedException("id") to AddTransactionSubmissionError.CategoryArchived,
            TransactionCategoryTypeMismatchException("id") to AddTransactionSubmissionError.CategoryTypeMismatch,
            IllegalStateException("unexpected") to AddTransactionSubmissionError.Unexpected
        )
        cases.forEach { (failure, expected) ->
            transactionRepository.createFailure = failure
            viewModel.submit()
            advanceUntilIdle()
            assertEquals(expected, viewModel.uiState.value.submissionError)
            assertEquals(originalForm, viewModel.uiState.value.form)
            assertFalse(viewModel.uiState.value.isSubmitting)
        }
    }

    @Test
    fun successfulPersistenceResetsFormAndCallsCallbackOnlyAfterward() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        transactionRepository.createGate = gate
        val viewModel = viewModel()
        observeDefaults(this)
        viewModel.selectType(TransactionFormType.INCOME)
        viewModel.selectDestinationAccount("cash")
        viewModel.updateAmount("3")
        var callbackCalled = false

        viewModel.submit { callbackCalled = true }
        assertTrue(viewModel.uiState.value.isSubmitting)
        runCurrent()
        assertEquals(1, transactionRepository.createCalls)
        assertFalse(callbackCalled)
        gate.complete(Unit)
        advanceUntilIdle()

        assertTrue(callbackCalled)
        assertEquals(AddTransactionFormState(), viewModel.uiState.value.form)
        assertFalse(viewModel.uiState.value.isSubmitting)
        assertNull(viewModel.uiState.value.submissionError)
    }

    @Test
    fun repeatedSubmitIsIgnoredAndCancellationBeforeBodyStartsResetsSubmitting() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        transactionRepository.createGate = gate
        val viewModel = viewModel()
        observeDefaults(this)
        viewModel.selectType(TransactionFormType.INCOME)
        viewModel.selectDestinationAccount("cash")
        viewModel.updateAmount("3")

        viewModel.submit()
        viewModel.submit()
        runCurrent()
        assertEquals(1, transactionRepository.createCalls)
        gate.complete(Unit)
        advanceUntilIdle()

        val secondViewModel = viewModel()
        secondViewModel.submit()
        assertTrue(secondViewModel.uiState.value.isSubmitting)
        viewModelStore.clear()
        runCurrent()
        assertFalse(secondViewModel.uiState.value.isSubmitting)
    }

    @Test
    fun cancellationDuringPersistenceResetsSubmittingWithoutSubmissionError() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        transactionRepository.createGate = gate
        val viewModel = viewModel()
        observeDefaults(this)
        viewModel.selectType(TransactionFormType.INCOME)
        viewModel.selectDestinationAccount("cash")
        viewModel.updateAmount("5")
        var callbackCalled = false

        viewModel.submit { callbackCalled = true }
        runCurrent()
        assertTrue(viewModel.uiState.value.isSubmitting)
        viewModelStore.clear()
        runCurrent()

        assertFalse(viewModel.uiState.value.isSubmitting)
        assertNull(viewModel.uiState.value.submissionError)
        assertFalse(callbackCalled)
    }

    private fun observeDefaults(scope: TestScope) {
        scope.runCurrent()
        accountRepository.accounts.tryEmit(
            listOf(
                account("cash", Currency.EGP),
                account("bank", Currency.EGP),
                account("usd", Currency.USD),
                account("sar", Currency.SAR)
            )
        )
        categoryRepository.categories.tryEmit(
            listOf(category("income", CategoryType.INCOME), category("expense", CategoryType.EXPENSE))
        )
        scope.runCurrent()
    }

    private fun viewModel() = AddTransactionViewModel(
        observeActiveAccountsUseCase = ObserveActiveAccountsUseCase(accountRepository),
        observeActiveCategoriesUseCase = ObserveActiveCategoriesUseCase(categoryRepository),
        createTransactionUseCase = CreateTransactionUseCase(transactionRepository),
        createTransferWithFeeUseCase = CreateTransferWithFeeUseCase(transactionRepository)
    ).also { viewModelStore.put("add-${viewModelStore.hashCode()}-${System.identityHashCode(it)}", it) }

    private fun account(id: String, currency: Currency) = Account(
        id = id,
        name = id,
        type = AccountType.CASH,
        currency = currency,
        createdAt = timestamp,
        updatedAt = timestamp
    )

    private fun category(id: String, type: CategoryType = CategoryType.EXPENSE) = Category(
        id = id,
        name = id,
        type = type,
        createdAt = timestamp,
        updatedAt = timestamp
    )

    private class FakeAccountRepository : AccountRepository {
        val accounts = MutableSharedFlow<List<Account>>(extraBufferCapacity = 4)
        var accountsFlow: Flow<List<Account>> = accounts
        var observeActiveCalls = 0
        override fun observeAll(): Flow<List<Account>> = accountsFlow
        override fun observeActive(): Flow<List<Account>> {
            observeActiveCalls++
            return accountsFlow
        }
        override suspend fun getById(id: String): Account? = null
        override suspend fun create(account: Account) = Unit
        override suspend fun updateName(id: String, name: String, updatedAt: Instant) = Unit
        override suspend fun archive(id: String, archivedAt: Instant) = Unit
        override suspend fun unarchive(id: String, unarchivedAt: Instant) = Unit
    }

    private class FakeCategoryRepository : CategoryRepository {
        val categories = MutableSharedFlow<List<Category>>(extraBufferCapacity = 4)
        var categoriesFlow: Flow<List<Category>> = categories
        var observeActiveCalls = 0
        override fun observeAll(): Flow<List<Category>> = emptyFlow()
        override fun observeActive(): Flow<List<Category>> {
            observeActiveCalls++
            return categoriesFlow
        }
        override suspend fun create(category: Category) = Unit
        override suspend fun updateName(id: String, name: String, updatedAt: Instant) = Unit
        override suspend fun archive(id: String, archivedAt: Instant) = Unit
        override suspend fun unarchive(id: String, unarchivedAt: Instant) = Unit
    }

    private class FakeTransactionRepository : TransactionRepository {
        var createCalls = 0
        var createFailure: Exception? = null
        var createGate: CompletableDeferred<Unit>? = null
        val created = mutableListOf<Transaction>()
        override fun observeAll(): Flow<List<Transaction>> = emptyFlow()
        override fun observeForAccount(accountId: String): Flow<List<Transaction>> = emptyFlow()
        override suspend fun getById(id: String): Transaction? = null
        override suspend fun create(transaction: Transaction) {
            createCalls++
            createFailure?.let { throw it }
            created += transaction
            createGate?.await()
        }
        override suspend fun createTransferWithFee(
            transfer: TransferTransaction,
            fee: ExpenseTransaction?
        ) {
            createCalls++
            createFailure?.let { throw it }
            created += transfer
            if (fee != null) created += fee
            createGate?.await()
        }
        override suspend fun void(id: String, voidedAt: Instant) = Unit
    }

    private companion object {
        val timestamp = Instant.parse("2026-12-16T10:00:00Z")
    }
}
