package com.ward.expensetracker.feature.transactions.presentation.viewmodel

import androidx.lifecycle.ViewModelStore
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveActiveAccountsUseCase
import com.ward.expensetracker.feature.categories.domain.model.StarterCategoryDefinitions
import com.ward.expensetracker.feature.categories.domain.repository.CategoryRepository
import com.ward.expensetracker.feature.categories.domain.usecase.ObserveActiveCategoriesUseCase
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import com.ward.expensetracker.feature.transactions.domain.repository.TransferFeeAlreadyExistsException
import com.ward.expensetracker.feature.transactions.domain.repository.TransferFeeCurrencyMismatchException
import com.ward.expensetracker.feature.transactions.domain.repository.TransferFeeParentIsNotTransferException
import com.ward.expensetracker.feature.transactions.domain.repository.TransferFeeParentMismatchException
import com.ward.expensetracker.feature.transactions.domain.repository.TransferFeeParentNotFoundException
import com.ward.expensetracker.feature.transactions.domain.repository.TransferFeeParentVoidedException
import com.ward.expensetracker.feature.transactions.domain.repository.TransferFeeSourceAccountMismatchException
import com.ward.expensetracker.feature.transactions.domain.usecase.CreateTransactionUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.CreateTransferWithFeeUseCase
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormField
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormType
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormValidationError
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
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
class AddTransactionDateTimeAndFeeViewModelTest {
    private lateinit var dispatcher: TestDispatcher
    private lateinit var accountRepository: FakeAccountRepository
    private lateinit var categoryRepository: FakeCategoryRepository
    private lateinit var transactionRepository: FakeTransactionRepository
    private lateinit var viewModelStore: ViewModelStore

    @Before
    fun setUp() {
        dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        accountRepository = FakeAccountRepository()
        categoryRepository = FakeCategoryRepository()
        transactionRepository = FakeTransactionRepository()
        viewModelStore = ViewModelStore()
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun unsetDateAndTimeUsesFreshSubmissionNowAcrossMidnight() = runTest(dispatcher) {
        val afterMidnight = Instant.parse("2026-12-17T00:05:30Z")
        val vm = viewModel(now = { afterMidnight }, zone = ZoneId.of("UTC"))
        observeDefaults(this)
        vm.selectType(TransactionFormType.INCOME)
        vm.selectDestinationAccount("cash")
        vm.updateAmount("10")

        var succeeded = false
        vm.submit { succeeded = true }
        runCurrent()

        assertTrue(succeeded)
        val saved = transactionRepository.created.single()
        assertEquals(afterMidnight, saved.occurredAt)
        assertEquals(afterMidnight, saved.createdAt)
    }

    @Test
    fun explicitDateAndTimeCombineInConfiguredNonUtcZoneAndSupportMidnightAndEndOfDay() = runTest(dispatcher) {
        val cairo = ZoneId.of("Africa/Cairo") // UTC+2 in December
        val now = Instant.parse("2026-12-16T22:00:00Z") // 2026-12-17 00:00 in Cairo
        val vm = viewModel(now = { now }, zone = cairo)
        observeDefaults(this)
        vm.selectType(TransactionFormType.INCOME)
        vm.selectDestinationAccount("cash")
        vm.updateAmount("10")

        vm.selectOccurredDate(LocalDate.of(2026, 12, 16))
        vm.selectOccurredTime(LocalTime.of(0, 0))
        vm.submit {}
        runCurrent()
        assertEquals(
            Instant.parse("2026-12-15T22:00:00Z"),
            transactionRepository.created.last().occurredAt
        )

        vm.selectType(TransactionFormType.INCOME)
        vm.selectDestinationAccount("cash")
        vm.updateAmount("10")
        vm.selectOccurredDate(LocalDate.of(2026, 12, 16))
        vm.selectOccurredTime(LocalTime.of(23, 59))
        vm.submit {}
        runCurrent()
        assertEquals(
            Instant.parse("2026-12-16T21:59:00Z"),
            transactionRepository.created.last().occurredAt
        )
    }

    @Test
    fun rejectsFutureDateAndFutureTimeOnToday() = runTest(dispatcher) {
        val utc = ZoneId.of("UTC")
        val now = Instant.parse("2026-12-16T10:30:00Z")
        val vm = viewModel(now = { now }, zone = utc)
        observeDefaults(this)
        vm.selectType(TransactionFormType.INCOME)
        vm.selectDestinationAccount("cash")
        vm.updateAmount("10")

        vm.selectOccurredDate(LocalDate.of(2026, 12, 17))
        vm.submit {}
        runCurrent()
        assertEquals(TransactionFormValidationError.FutureTimestamp, vm.uiState.value.validationError)
        assertEquals(0, transactionRepository.createCalls)

        vm.selectOccurredDate(LocalDate.of(2026, 12, 16))
        vm.selectOccurredTime(LocalTime.of(10, 31))
        vm.submit {}
        runCurrent()
        assertEquals(TransactionFormValidationError.FutureTimestamp, vm.uiState.value.validationError)
        assertEquals(0, transactionRepository.createCalls)
    }

    @Test
    fun dstGapIsRejectedAndDstOverlapIsAccepted() = runTest(dispatcher) {
        val ny = ZoneId.of("America/New_York")
        val summerNow = Instant.parse("2026-07-01T12:00:00Z")
        val vm = viewModel(now = { summerNow }, zone = ny)
        observeDefaults(this)
        vm.selectType(TransactionFormType.INCOME)
        vm.selectDestinationAccount("cash")
        vm.updateAmount("10")

        // 2026-03-08 02:30 does not exist in America/New_York (spring-forward gap).
        vm.selectOccurredDate(LocalDate.of(2026, 3, 8))
        vm.selectOccurredTime(LocalTime.of(2, 30))
        vm.submit {}
        runCurrent()
        assertEquals(TransactionFormValidationError.InvalidLocalTimeGap, vm.uiState.value.validationError)
        assertEquals(0, transactionRepository.createCalls)

        // 2025-11-02 01:30 occurs twice (fall-back overlap) and is valid.
        vm.selectOccurredDate(LocalDate.of(2025, 11, 2))
        vm.selectOccurredTime(LocalTime.of(1, 30))
        vm.submit {}
        runCurrent()
        assertNull(vm.uiState.value.validationError)
        assertEquals(1, transactionRepository.createCalls)
    }

    @Test
    fun autoSelectsFeesCategoryAllowsSwitchingAndRequiresChoiceWhenMissingOrArchived() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        accountRepository.accounts.emit(listOf(account("cash", Currency.EGP), account("bank", Currency.EGP)))
        categoryRepository.categories.emit(
            listOf(
                category(StarterCategoryDefinitions.EXPENSE_FEES_ID, CategoryType.EXPENSE),
                category(StarterCategoryDefinitions.EXPENSE_OTHER_ID, CategoryType.EXPENSE),
                category("income", CategoryType.INCOME)
            )
        )
        runCurrent()

        vm.selectType(TransactionFormType.TRANSFER)
        assertEquals(StarterCategoryDefinitions.EXPENSE_FEES_ID, vm.uiState.value.form.transferFeeCategoryId)

        // Switching to another active EXPENSE category works; INCOME is ignored.
        vm.selectTransferFeeCategory(StarterCategoryDefinitions.EXPENSE_OTHER_ID)
        assertEquals(StarterCategoryDefinitions.EXPENSE_OTHER_ID, vm.uiState.value.form.transferFeeCategoryId)
        vm.selectTransferFeeCategory("income")
        assertEquals(StarterCategoryDefinitions.EXPENSE_OTHER_ID, vm.uiState.value.form.transferFeeCategoryId)

        // If selected category disappears/archives and EXPENSE_FEES_ID is also gone, stays null (never picks unrelated category).
        categoryRepository.categories.emit(listOf(category("food", CategoryType.EXPENSE)))
        runCurrent()
        assertNull(vm.uiState.value.form.transferFeeCategoryId)

        // Positive fee without a valid fee category fails validation.
        vm.selectSourceAccount("cash")
        vm.selectDestinationAccount("bank")
        vm.updateAmount("100")
        vm.updateTransferFeeAmount("5")
        vm.submit {}
        runCurrent()
        assertEquals(
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.TRANSFER_FEE_CATEGORY),
            vm.uiState.value.validationError
        )
    }

    @Test
    fun typeSwitchClearsFeeFieldsAndSourceCurrencyChangeClearsFeeReportingRate() = runTest(dispatcher) {
        val vm = viewModel()
        observeDefaults(this)
        vm.selectType(TransactionFormType.TRANSFER)
        vm.selectSourceAccount("usd")
        vm.selectDestinationAccount("cash")
        vm.updateAmount("100")
        vm.updateReceivedAmount("5000")
        vm.updateTransferRate("50")
        vm.updateTransferFeeAmount("2")
        vm.copyTransferRateToFeeReportingRate()

        assertEquals("50", vm.uiState.value.form.transferFeeReportingRateText)

        // Changing source account currency to SAR clears fee reporting rate.
        vm.selectSourceAccount("sar")
        assertEquals("", vm.uiState.value.form.transferFeeReportingRateText)

        // Re-enter fee reporting rate, then switch away from TRANSFER -> all 3 fee fields clear.
        vm.updateTransferFeeReportingRate("13.2")
        vm.selectType(TransactionFormType.EXPENSE)
        assertEquals("", vm.uiState.value.form.transferFeeAmountText)
        assertNull(vm.uiState.value.form.transferFeeCategoryId)
        assertEquals("", vm.uiState.value.form.transferFeeReportingRateText)
    }

    @Test
    fun transferSubmitsViaAtomicUseCaseBothWithAndWithoutFeeAndGuardsDuplicates() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        transactionRepository.createGate = gate
        val vm = viewModel()
        observeDefaults(this)
        vm.selectType(TransactionFormType.TRANSFER)
        vm.selectSourceAccount("usd")
        vm.selectDestinationAccount("cash")
        vm.updateAmount("100")
        vm.updateReceivedAmount("5000")
        vm.updateTransferRate("50")
        vm.updateTransferFeeAmount("2.50")
        vm.updateTransferFeeReportingRate("51")

        vm.submit {}
        vm.submit {} // Duplicate submit while in flight must be ignored.
        runCurrent()
        assertEquals(1, transactionRepository.transferWithFeeCalls)
        assertEquals(0, transactionRepository.singleCreateCalls)
        assertTrue(vm.uiState.value.isSubmitting)

        gate.complete(Unit)
        runCurrent()
        assertFalse(vm.uiState.value.isSubmitting)
        val savedTransfer = transactionRepository.lastTransfer!!
        val savedFee = transactionRepository.lastFee!!
        assertEquals(savedTransfer.id, savedFee.transferFeeForId)
        assertEquals(Money(250L, Currency.USD), savedFee.amount)
        assertEquals(BigDecimal("51"), savedFee.reportingRate.egpPerUnit)

        // Transfer without fee still routes through atomic createTransferWithFeeUseCase.
        transactionRepository.createGate = null
        vm.selectType(TransactionFormType.TRANSFER)
        vm.selectSourceAccount("usd")
        vm.selectDestinationAccount("cash")
        vm.updateAmount("100")
        vm.updateReceivedAmount("5000")
        vm.updateTransferRate("50")
        vm.updateTransferFeeAmount("")
        vm.submit {}
        runCurrent()
        assertEquals(2, transactionRepository.transferWithFeeCalls)
        assertEquals(0, transactionRepository.singleCreateCalls)
        assertNull(transactionRepository.lastFee)
    }

    @Test
    fun copyTransferRateOnlyWorksForNonEgpSourceToEgpDestination() = runTest(dispatcher) {
        val vm = viewModel()
        observeDefaults(this)
        vm.selectType(TransactionFormType.TRANSFER)
        vm.selectSourceAccount("usd")
        vm.selectDestinationAccount("sar")
        vm.updateAmount("100")
        vm.updateReceivedAmount("375")
        vm.updateTransferRate("3.75")
        vm.updateTransferFeeAmount("1")

        vm.copyTransferRateToFeeReportingRate()
        assertEquals("", vm.uiState.value.form.transferFeeReportingRateText)

        vm.selectDestinationAccount("cash")
        vm.updateReceivedAmount("5000")
        vm.updateTransferRate("50.25")
        vm.copyTransferRateToFeeReportingRate()
        assertEquals("50.25", vm.uiState.value.form.transferFeeReportingRateText)
    }

    @Test
    fun mapsAllSevenTransferFeeExceptionsToSubmissionErrors() = runTest(dispatcher) {
        val cases = listOf(
            TransferFeeParentNotFoundException("t1") to AddTransactionSubmissionError.TransferFeeParentNotFound,
            TransferFeeParentIsNotTransferException("t1") to AddTransactionSubmissionError.TransferFeeParentIsNotTransfer,
            TransferFeeParentVoidedException("t1") to AddTransactionSubmissionError.TransferFeeParentVoided,
            TransferFeeSourceAccountMismatchException("t1") to AddTransactionSubmissionError.TransferFeeSourceAccountMismatch,
            TransferFeeCurrencyMismatchException("t1") to AddTransactionSubmissionError.TransferFeeCurrencyMismatch,
            TransferFeeAlreadyExistsException("t1") to AddTransactionSubmissionError.TransferFeeAlreadyExists,
            TransferFeeParentMismatchException("t1") to AddTransactionSubmissionError.TransferFeeParentMismatch
        )

        cases.forEach { (exception, expected) ->
            val vm = viewModel()
            observeDefaults(this)
            vm.selectType(TransactionFormType.TRANSFER)
            vm.selectSourceAccount("cash")
            vm.selectDestinationAccount("bank")
            vm.updateAmount("100")
            transactionRepository.createFailure = exception

            vm.submit {}
            runCurrent()

            assertEquals(expected, vm.uiState.value.submissionError)
        }
    }

    @Test
    fun clearingOrZeroingTransferFeeClearsStaleFeeReportingRateAndRequiresRateWhenReEntered() = runTest(dispatcher) {
        val vm = viewModel()
        observeDefaults(this)
        vm.selectType(TransactionFormType.TRANSFER)
        vm.selectSourceAccount("usd")
        vm.selectDestinationAccount("cash")
        vm.updateAmount("100")
        vm.updateReceivedAmount("5000")
        vm.updateTransferRate("50")
        vm.updateTransferFeeAmount("2.50")
        vm.updateTransferFeeReportingRate("51")
        assertEquals("51", vm.uiState.value.form.transferFeeReportingRateText)

        // Clearing fee clears stale reporting rate.
        vm.updateTransferFeeAmount("")
        assertEquals("", vm.uiState.value.form.transferFeeReportingRateText)

        // Re-entering positive USD fee now requires entering a valid reporting rate.
        vm.updateTransferFeeAmount("1.50")
        assertEquals("", vm.uiState.value.form.transferFeeReportingRateText)
        vm.submit {}
        runCurrent()
        assertEquals(
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.TRANSFER_FEE_REPORTING_RATE),
            vm.uiState.value.validationError
        )
        assertEquals(0, transactionRepository.createCalls)

        // Setting fee to "0" clears stale rate and persists transfer without fee.
        vm.updateTransferFeeReportingRate("49.8")
        vm.updateTransferFeeAmount("0")
        assertEquals("", vm.uiState.value.form.transferFeeReportingRateText)
        vm.submit {}
        runCurrent()
        assertNull(vm.uiState.value.validationError)
        assertEquals(1, transactionRepository.transferWithFeeCalls)
        assertNull(transactionRepository.lastFee)
    }

    @Test
    fun incompleteZeroDecimalFeeFailsValidationAndIsNotDiscarded() = runTest(dispatcher) {
        val vm = viewModel()
        observeDefaults(this)
        vm.selectType(TransactionFormType.TRANSFER)
        vm.selectSourceAccount("cash")
        vm.selectDestinationAccount("bank")
        vm.updateAmount("100")
        vm.updateTransferFeeAmount("0.")

        vm.submit {}
        runCurrent()

        assertEquals(
            TransactionFormValidationError.InvalidDecimal(TransactionFormField.TRANSFER_FEE),
            vm.uiState.value.validationError
        )
        assertEquals("0.", vm.uiState.value.form.transferFeeAmountText)
        assertEquals(0, transactionRepository.createCalls)
    }

    @Test
    fun positiveEgpFeeUsesReportingRateOneAndCopiedTransferRateRemainsEditable() = runTest(dispatcher) {
        val vm = viewModel()
        observeDefaults(this)
        vm.selectType(TransactionFormType.TRANSFER)
        vm.selectSourceAccount("cash")
        vm.selectDestinationAccount("bank")
        vm.updateAmount("100")
        vm.updateTransferFeeAmount("5")
        vm.submit {}
        runCurrent()

        assertNull(vm.uiState.value.validationError)
        assertEquals(BigDecimal.ONE, transactionRepository.lastFee!!.reportingRate.egpPerUnit)

        vm.selectType(TransactionFormType.TRANSFER)
        vm.selectSourceAccount("usd")
        vm.selectDestinationAccount("cash")
        vm.updateAmount("100")
        vm.updateReceivedAmount("5000")
        vm.updateTransferRate("50.25")
        vm.updateTransferFeeAmount("2")
        vm.copyTransferRateToFeeReportingRate()
        assertEquals("50.25", vm.uiState.value.form.transferFeeReportingRateText)

        // Independently editable after copy without mutating transferRateText.
        vm.updateTransferFeeReportingRate("52.10")
        assertEquals("52.10", vm.uiState.value.form.transferFeeReportingRateText)
        assertEquals("50.25", vm.uiState.value.form.transferRateText)
    }

    @Test
    fun feeCategoryCannotBeDeselectedToNullAndRejectsArchivedOrIncomeCategories() = runTest(dispatcher) {
        val archivedExpense = Category(
            id = "archived-exp",
            name = "Archived Expense",
            type = CategoryType.EXPENSE,
            createdAt = defaultNow,
            updatedAt = defaultNow,
            archivedAt = defaultNow
        )
        val vm = viewModel()
        runCurrent()
        accountRepository.accounts.emit(listOf(account("cash", Currency.EGP), account("bank", Currency.EGP)))
        categoryRepository.categories.emit(
            listOf(
                category(StarterCategoryDefinitions.EXPENSE_FEES_ID, CategoryType.EXPENSE),
                category(StarterCategoryDefinitions.EXPENSE_OTHER_ID, CategoryType.EXPENSE),
                category("income", CategoryType.INCOME),
                archivedExpense
            )
        )
        runCurrent()

        vm.selectType(TransactionFormType.TRANSFER)
        assertEquals(StarterCategoryDefinitions.EXPENSE_FEES_ID, vm.uiState.value.form.transferFeeCategoryId)

        // Attempting null deselection keeps current required category intact.
        vm.selectTransferFeeCategory(null)
        assertEquals(StarterCategoryDefinitions.EXPENSE_FEES_ID, vm.uiState.value.form.transferFeeCategoryId)

        vm.selectTransferFeeCategory(StarterCategoryDefinitions.EXPENSE_OTHER_ID)
        assertEquals(StarterCategoryDefinitions.EXPENSE_OTHER_ID, vm.uiState.value.form.transferFeeCategoryId)

        vm.selectTransferFeeCategory(null)
        assertEquals(StarterCategoryDefinitions.EXPENSE_OTHER_ID, vm.uiState.value.form.transferFeeCategoryId)

        // Archived or non-Expense category is rejected.
        vm.selectTransferFeeCategory("archived-exp")
        vm.selectTransferFeeCategory("income")
        assertEquals(StarterCategoryDefinitions.EXPENSE_OTHER_ID, vm.uiState.value.form.transferFeeCategoryId)
    }

    @Test
    fun viewModelEnforcesDeterministicValidationPrecedence() = runTest(dispatcher) {
        val ny = ZoneId.of("America/New_York")
        val now = Instant.parse("2026-07-01T12:00:00Z")
        val vm = viewModel(now = { now }, zone = ny)
        observeDefaults(this)

        // Type before account/amount/occurredAt/fee.
        vm.selectType(null)
        vm.selectOccurredDate(LocalDate.of(2026, 3, 8))
        vm.selectOccurredTime(LocalTime.of(2, 30))
        vm.submit {}
        runCurrent()
        assertEquals(
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.TYPE),
            vm.uiState.value.validationError
        )

        // Account before amount/occurredAt/fee.
        vm.selectType(TransactionFormType.TRANSFER)
        vm.selectSourceAccount("cash")
        vm.submit {}
        runCurrent()
        assertEquals(
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.DESTINATION_ACCOUNT),
            vm.uiState.value.validationError
        )

        // Amount before occurredAt (DST gap) and fee.
        vm.selectDestinationAccount("bank")
        vm.submit {}
        runCurrent()
        assertEquals(
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.AMOUNT),
            vm.uiState.value.validationError
        )

        // OccurredAt before transfer fee.
        vm.updateAmount("100")
        vm.updateTransferFeeAmount("-1")
        vm.submit {}
        runCurrent()
        assertEquals(TransactionFormValidationError.InvalidLocalTimeGap, vm.uiState.value.validationError)

        // Transfer fee before remaining cross-currency business rules.
        vm.selectDestinationAccount("usd")
        vm.selectOccurredDate(LocalDate.of(2026, 7, 1))
        vm.selectOccurredTime(LocalTime.of(7, 0))
        vm.updateTransferFeeAmount("0.")
        vm.submit {}
        runCurrent()
        assertEquals(
            TransactionFormValidationError.InvalidDecimal(TransactionFormField.TRANSFER_FEE),
            vm.uiState.value.validationError
        )
    }

    @Test
    fun partialDateOrTimeSelectionBeforeMidnightStaysConsistentAfterMidnight() = runTest(dispatcher) {
        var fakeNow = Instant.parse("2026-12-16T23:58:00Z")
        val utc = ZoneId.of("UTC")

        // Case 1: Time-only selection shortly before midnight, submitted shortly after midnight.
        val timeOnlyVm = viewModel(now = { fakeNow }, zone = utc)
        observeDefaults(this)
        timeOnlyVm.syncDefaultDateTime()
        assertEquals(LocalDate.of(2026, 12, 16), timeOnlyVm.uiState.value.defaultOccurredDate)
        assertEquals(LocalTime.of(23, 58), timeOnlyVm.uiState.value.defaultOccurredTime)

        timeOnlyVm.selectType(TransactionFormType.INCOME)
        timeOnlyVm.selectDestinationAccount("cash")
        timeOnlyVm.updateAmount("25")
        timeOnlyVm.selectOccurredTime(LocalTime.of(23, 50))
        assertEquals(LocalDate.of(2026, 12, 16), timeOnlyVm.uiState.value.form.occurredDate)
        assertEquals(LocalTime.of(23, 50), timeOnlyVm.uiState.value.form.occurredTime)

        fakeNow = Instant.parse("2026-12-17T00:02:00Z")
        timeOnlyVm.submit {}
        runCurrent()
        assertNull(timeOnlyVm.uiState.value.validationError)
        val savedTimeOnly = transactionRepository.created.last()
        assertEquals(Instant.parse("2026-12-16T23:50:00Z"), savedTimeOnly.occurredAt)
        assertEquals(Instant.parse("2026-12-17T00:02:00Z"), savedTimeOnly.createdAt)
        // Reset also refreshes UI default date/time to post-midnight clock.
        assertEquals(LocalDate.of(2026, 12, 17), timeOnlyVm.uiState.value.defaultOccurredDate)
        assertEquals(LocalTime.of(0, 2), timeOnlyVm.uiState.value.defaultOccurredTime)

        // Case 2: Date-only selection shortly before midnight preserves displayed default time across midnight.
        fakeNow = Instant.parse("2026-12-16T23:58:00Z")
        val dateOnlyVm = viewModel(now = { fakeNow }, zone = utc)
        observeDefaults(this)
        dateOnlyVm.selectType(TransactionFormType.INCOME)
        dateOnlyVm.selectDestinationAccount("cash")
        dateOnlyVm.updateAmount("40")
        dateOnlyVm.selectOccurredDate(LocalDate.of(2026, 12, 15))
        assertEquals(LocalDate.of(2026, 12, 15), dateOnlyVm.uiState.value.form.occurredDate)
        assertEquals(LocalTime.of(23, 58), dateOnlyVm.uiState.value.form.occurredTime)

        fakeNow = Instant.parse("2026-12-17T00:02:00Z")
        dateOnlyVm.submit {}
        runCurrent()
        assertNull(dateOnlyVm.uiState.value.validationError)
        val savedDateOnly = transactionRepository.created.last()
        assertEquals(Instant.parse("2026-12-15T23:58:00Z"), savedDateOnly.occurredAt)
        assertEquals(Instant.parse("2026-12-17T00:02:00Z"), savedDateOnly.createdAt)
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
            listOf(
                category(StarterCategoryDefinitions.EXPENSE_FEES_ID, CategoryType.EXPENSE),
                category("expense", CategoryType.EXPENSE),
                category("income", CategoryType.INCOME)
            )
        )
        scope.runCurrent()
    }

    private fun viewModel(
        now: () -> Instant = { defaultNow },
        zone: ZoneId = ZoneId.of("UTC")
    ) = AddTransactionViewModel(
        observeActiveAccountsUseCase = ObserveActiveAccountsUseCase(accountRepository),
        observeActiveCategoriesUseCase = ObserveActiveCategoriesUseCase(categoryRepository),
        createTransactionUseCase = CreateTransactionUseCase(transactionRepository),
        createTransferWithFeeUseCase = CreateTransferWithFeeUseCase(transactionRepository)
    ).also {
        it.nowProvider = now
        it.zoneIdProvider = { zone }
        viewModelStore.put("vm-${System.identityHashCode(it)}", it)
    }

    private fun account(id: String, currency: Currency) = Account(
        id = id,
        name = id,
        type = AccountType.CASH,
        currency = currency,
        createdAt = defaultNow,
        updatedAt = defaultNow
    )

    private fun category(id: String, type: CategoryType) = Category(
        id = id,
        name = id,
        type = type,
        createdAt = defaultNow,
        updatedAt = defaultNow
    )

    private class FakeAccountRepository : AccountRepository {
        val accounts = MutableSharedFlow<List<Account>>(extraBufferCapacity = 4)
        override fun observeAll(): Flow<List<Account>> = emptyFlow()
        override fun observeActive(): Flow<List<Account>> = accounts
        override suspend fun getById(id: String): Account? = null
        override suspend fun create(account: Account) = Unit
        override suspend fun updateName(id: String, name: String, updatedAt: Instant) = Unit
        override suspend fun archive(id: String, archivedAt: Instant) = Unit
        override suspend fun unarchive(id: String, unarchivedAt: Instant) = Unit
    }

    private class FakeCategoryRepository : CategoryRepository {
        val categories = MutableSharedFlow<List<Category>>(extraBufferCapacity = 4)
        override fun observeAll(): Flow<List<Category>> = emptyFlow()
        override fun observeActive(): Flow<List<Category>> = categories
        override suspend fun create(category: Category) = Unit
        override suspend fun updateName(id: String, name: String, updatedAt: Instant) = Unit
        override suspend fun archive(id: String, archivedAt: Instant) = Unit
        override suspend fun unarchive(id: String, unarchivedAt: Instant) = Unit
    }

    private class FakeTransactionRepository : TransactionRepository {
        var createCalls = 0
        var singleCreateCalls = 0
        var transferWithFeeCalls = 0
        var createFailure: Exception? = null
        var createGate: CompletableDeferred<Unit>? = null
        val created = mutableListOf<Transaction>()
        var lastTransfer: TransferTransaction? = null
        var lastFee: ExpenseTransaction? = null

        override fun observeAll(): Flow<List<Transaction>> = emptyFlow()
        override fun observeForAccount(accountId: String): Flow<List<Transaction>> = emptyFlow()
        override suspend fun getById(id: String): Transaction? = null
        override suspend fun create(transaction: Transaction) {
            createCalls++
            singleCreateCalls++
            createFailure?.let { throw it }
            created += transaction
            createGate?.await()
        }

        override suspend fun createTransferWithFee(transfer: TransferTransaction, fee: ExpenseTransaction?) {
            createCalls++
            transferWithFeeCalls++
            createFailure?.let { throw it }
            lastTransfer = transfer
            lastFee = fee
            created += transfer
            if (fee != null) created += fee
            createGate?.await()
        }

        override suspend fun void(id: String, voidedAt: Instant) = Unit
    }

    private companion object {
        val defaultNow: Instant = Instant.parse("2026-12-16T10:00:00Z")
    }
}
