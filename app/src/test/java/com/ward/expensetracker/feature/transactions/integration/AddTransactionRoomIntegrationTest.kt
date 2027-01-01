package com.ward.expensetracker.feature.transactions.integration

import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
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
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.domain.usecase.CalculateAccountBalancesUseCase
import com.ward.expensetracker.domain.usecase.CalculateFinancialSummaryUseCase
import com.ward.expensetracker.feature.accounts.data.repository.RoomAccountRepository
import com.ward.expensetracker.feature.accounts.data.repository.RoomOpeningBalanceRepository
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveActiveAccountsUseCase
import com.ward.expensetracker.feature.categories.data.repository.RoomCategoryRepository
import com.ward.expensetracker.feature.categories.domain.model.StarterCategoryDefinitions
import com.ward.expensetracker.feature.categories.domain.usecase.ObserveActiveCategoriesUseCase
import com.ward.expensetracker.feature.transactions.data.repository.RoomTransactionRepository
import com.ward.expensetracker.feature.transactions.domain.usecase.CreateTransactionUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.CreateTransferWithFeeUseCase
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormValidationError
import com.ward.expensetracker.feature.transactions.presentation.ui.AddTransactionScreen
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionSubmissionError
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionViewModel
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AddTransactionRoomIntegrationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: ExpenseTrackerDatabase
    private lateinit var accountRepository: RoomAccountRepository
    private lateinit var openingBalanceRepository: RoomOpeningBalanceRepository
    private lateinit var categoryRepository: RoomCategoryRepository
    private lateinit var transactionRepository: RoomTransactionRepository

    private var currentNow: Instant = Instant.parse("2026-12-16T10:00:00Z")
    private var currentZone: ZoneId = ZoneId.of("UTC")

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        ).setDriver(AndroidSQLiteDriver()).build()
        val dataSpaceManager = TestDataSpaceFactory.forDatabase(database)
        accountRepository = RoomAccountRepository(dataSpaceManager)
        openingBalanceRepository = RoomOpeningBalanceRepository(dataSpaceManager)
        categoryRepository = RoomCategoryRepository(dataSpaceManager)
        transactionRepository = RoomTransactionRepository(dataSpaceManager)

        val seedTime = Instant.parse("2026-12-01T00:00:00Z")
        runBlocking {
            accountRepository.create(account("acc-egp", "Cash EGP", AccountType.CASH, Currency.EGP, seedTime))
            accountRepository.create(account("acc-egp-bank", "Bank EGP", AccountType.BANK, Currency.EGP, seedTime))
            accountRepository.create(account("acc-usd", "USD Vault", AccountType.BANK, Currency.USD, seedTime))
            accountRepository.create(account("acc-sar", "SAR Card", AccountType.BANK, Currency.SAR, seedTime))

            openingBalanceRepository.create(
                OpeningBalance(
                    id = "ob-egp",
                    accountId = "acc-egp",
                    amount = Money(100_000L, Currency.EGP),
                    effectiveAt = seedTime,
                    createdAt = seedTime
                )
            )
            openingBalanceRepository.create(
                OpeningBalance(
                    id = "ob-usd",
                    accountId = "acc-usd",
                    amount = Money(50_000L, Currency.USD),
                    effectiveAt = seedTime,
                    createdAt = seedTime
                )
            )

            categoryRepository.create(
                Category(
                    id = StarterCategoryDefinitions.EXPENSE_FOOD_ID,
                    name = "Food & Dining",
                    type = CategoryType.EXPENSE,
                    createdAt = seedTime,
                    updatedAt = seedTime
                )
            )
            categoryRepository.create(
                Category(
                    id = StarterCategoryDefinitions.EXPENSE_FEES_ID,
                    name = "Fees & Charges",
                    type = CategoryType.EXPENSE,
                    createdAt = seedTime,
                    updatedAt = seedTime
                )
            )
            categoryRepository.create(
                Category(
                    id = StarterCategoryDefinitions.EXPENSE_OTHER_ID,
                    name = "Other",
                    type = CategoryType.EXPENSE,
                    createdAt = seedTime,
                    updatedAt = seedTime
                )
            )
            categoryRepository.create(
                Category(
                    id = StarterCategoryDefinitions.INCOME_SALARY_ID,
                    name = "Salary",
                    type = CategoryType.INCOME,
                    createdAt = seedTime,
                    updatedAt = seedTime
                )
            )
        }
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    @Config(qualifiers = "en")
    fun expenseJourneyPersistsToRoomAndUpdatesAccountBalancesAndTimestamps() {
        val viewModel = createViewModel()
        var succeeded = false

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionScreen(
                    viewModel = viewModel,
                    onBack = {},
                    onSuccess = { succeeded = true }
                )
            }
        }
        awaitLoaded(viewModel)

        composeRule.onNodeWithTag("transaction_account_picker").performScrollTo().performClick()
        selectAccountFromSheet("acc-egp")

        enterKeypadNumber("125.50")
        composeRule.onNodeWithTag("transaction_category_${StarterCategoryDefinitions.EXPENSE_FOOD_ID}")
            .performScrollTo()
            .performClick()

        // Explicitly select a past occurrence date/time (distinct from createdAt).
        viewModel.selectOccurredDate(LocalDate.of(2026, 12, 10))
        viewModel.selectOccurredTime(LocalTime.of(14, 30))

        composeRule.onNodeWithTag("transaction_note")
            .performScrollTo()
            .performTextInput("  Weekly groceries  ")
        composeRule.onNodeWithTag("save_transaction").performClick()
        awaitCondition { succeeded && !viewModel.uiState.value.isSubmitting }

        val stored = runBlocking { transactionRepository.observeAll().first() }
        assertEquals(1, stored.size)
        val expense = stored.single() as ExpenseTransaction
        assertEquals("acc-egp", expense.sourceAccountId)
        assertEquals(StarterCategoryDefinitions.EXPENSE_FOOD_ID, expense.categoryId)
        assertEquals(Money(12_550L, Currency.EGP), expense.amount)
        assertEquals("Weekly groceries", expense.note)
        assertEquals(Instant.parse("2026-12-10T14:30:00Z"), expense.occurredAt)
        assertEquals(currentNow, expense.createdAt)
        assertEquals(BigDecimal.ONE, expense.reportingRate.egpPerUnit)
        assertEquals(currentNow, expense.reportingRate.recordedAt)

        val balances = runBlocking {
            CalculateAccountBalancesUseCase()(
                accounts = accountRepository.observeAll().first(),
                transactions = stored,
                openingBalances = openingBalanceRepository.observeAll().first()
            )
        }
        assertEquals(87_450L, balances.balancesByAccountId.getValue("acc-egp").minorUnits)
    }

    @Test
    @Config(qualifiers = "en")
    fun foreignCurrencyIncomePersistsPrecisionRateOptionalCategoryAndBalance() {
        val viewModel = createViewModel()
        var succeeded = false

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionScreen(
                    viewModel = viewModel,
                    onBack = {},
                    onSuccess = { succeeded = true }
                )
            }
        }
        awaitLoaded(viewModel)

        composeRule.onNodeWithTag("transaction_type_income").performScrollTo().performClick()
        composeRule.onNodeWithTag("transaction_account_picker").performScrollTo().performClick()
        selectAccountFromSheet("acc-usd")

        enterKeypadNumber("250.75")
        composeRule.onNodeWithTag("transaction_reporting_rate").performScrollTo().performClick()
        enterKeypadNumber("49.12345678")

        composeRule.onNodeWithTag("save_transaction").performClick()
        awaitCondition { succeeded && !viewModel.uiState.value.isSubmitting }

        val stored = runBlocking { transactionRepository.observeAll().first() }
        val income = stored.single() as IncomeTransaction
        assertEquals("acc-usd", income.destinationAccountId)
        assertNull(income.categoryId)
        assertEquals(Money(25_075L, Currency.USD), income.amount)
        assertEquals(Currency.USD, income.reportingRate.currency)
        assertEquals(BigDecimal("49.12345678"), income.reportingRate.egpPerUnit)
        assertEquals(currentNow, income.reportingRate.recordedAt)

        val balances = runBlocking {
            CalculateAccountBalancesUseCase()(
                accounts = accountRepository.observeAll().first(),
                transactions = stored,
                openingBalances = openingBalanceRepository.observeAll().first()
            )
        }
        assertEquals(75_075L, balances.balancesByAccountId.getValue("acc-usd").minorUnits)
    }

    @Test
    @Config(qualifiers = "en")
    fun sameCurrencyTransferWithoutFeeAndWithEgpFeePersistAndComputeBalances() {
        val viewModel = createViewModel()
        var successCount = 0

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionScreen(
                    viewModel = viewModel,
                    onBack = {},
                    onSuccess = { successCount++ }
                )
            }
        }
        awaitLoaded(viewModel)

        // 1. Transfer without fee: 200.00 EGP from acc-egp -> acc-egp-bank.
        composeRule.onNodeWithTag("transaction_type_transfer").performScrollTo().performClick()
        composeRule.onNodeWithTag("transaction_source_account_picker").performScrollTo().performClick()
        selectAccountFromSheet("acc-egp")
        composeRule.onNodeWithTag("transaction_destination_account_picker").performScrollTo().performClick()
        selectAccountFromSheet("acc-egp-bank")

        enterKeypadNumber("200")
        composeRule.onNodeWithTag("save_transaction").performClick()
        awaitCondition { successCount == 1 && !viewModel.uiState.value.isSubmitting }

        // 2. Transfer with positive EGP fee: 100.00 EGP + 5.25 EGP fee.
        composeRule.onNodeWithTag("transaction_type_transfer").performScrollTo().performClick()
        composeRule.onNodeWithTag("transaction_source_account_picker").performScrollTo().performClick()
        selectAccountFromSheet("acc-egp")
        composeRule.onNodeWithTag("transaction_destination_account_picker").performScrollTo().performClick()
        selectAccountFromSheet("acc-egp-bank")

        enterKeypadNumber("100")
        composeRule.onNodeWithTag("transaction_transfer_fee_amount").performScrollTo().performClick()
        enterKeypadNumber("5.25")
        composeRule.onNodeWithTag("save_transaction").performClick()
        awaitCondition { successCount == 2 && !viewModel.uiState.value.isSubmitting }

        val stored = runBlocking { transactionRepository.observeAll().first() }
        assertEquals(3, stored.size)
        val transfers = stored.filterIsInstance<TransferTransaction>()
        val fee = stored.filterIsInstance<ExpenseTransaction>().single()
        val parentWithFee = transfers.first { it.sentAmount.minorUnits == 10_000L }

        assertEquals(parentWithFee.id, fee.transferFeeForId)
        assertEquals("acc-egp", fee.sourceAccountId)
        assertEquals(Money(525L, Currency.EGP), fee.amount)
        assertEquals(StarterCategoryDefinitions.EXPENSE_FEES_ID, fee.categoryId)
        assertEquals(BigDecimal.ONE, fee.reportingRate.egpPerUnit)

        val balances = runBlocking {
            CalculateAccountBalancesUseCase()(
                accounts = accountRepository.observeAll().first(),
                transactions = stored,
                openingBalances = openingBalanceRepository.observeAll().first()
            )
        }
        // acc-egp: 100_000 (ob) - 20_000 - 10_000 - 525 = 69_475
        assertEquals(69_475L, balances.balancesByAccountId.getValue("acc-egp").minorUnits)
        // acc-egp-bank: 20_000 + 10_000 = 30_000
        assertEquals(30_000L, balances.balancesByAccountId.getValue("acc-egp-bank").minorUnits)
    }

    @Test
    @Config(qualifiers = "en")
    fun crossCurrencyTransferWithCopyRatePersistsAtomicallyToRoom() {
        val viewModel = createViewModel()
        var succeeded = false

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionScreen(
                    viewModel = viewModel,
                    onBack = {},
                    onSuccess = { succeeded = true }
                )
            }
        }
        awaitLoaded(viewModel)

        composeRule.onNodeWithTag("transaction_type_transfer").performScrollTo().performClick()
        composeRule.onNodeWithTag("transaction_source_account_picker").performScrollTo().performClick()
        selectAccountFromSheet("acc-usd")
        composeRule.onNodeWithTag("transaction_destination_account_picker").performScrollTo().performClick()
        selectAccountFromSheet("acc-egp")

        enterKeypadNumber("100")
        composeRule.onNodeWithTag("transaction_received_amount").performScrollTo().performClick()
        enterKeypadNumber("5025")
        composeRule.onNodeWithTag("transaction_transfer_rate").performScrollTo().performClick()
        enterKeypadNumber("50.25")
        composeRule.onNodeWithTag("transaction_transfer_fee_amount").performScrollTo().performClick()
        enterKeypadNumber("2.50")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("copy_transfer_rate_to_fee_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("transfer_fee_category_${StarterCategoryDefinitions.EXPENSE_OTHER_ID}")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("save_transaction").performClick()
        awaitCondition { succeeded && !viewModel.uiState.value.isSubmitting }

        val stored = runBlocking { transactionRepository.observeAll().first() }
        assertEquals(2, stored.size)
        val transfer = stored.filterIsInstance<TransferTransaction>().single()
        val fee = stored.filterIsInstance<ExpenseTransaction>().single()

        assertEquals(Money(10_000L, Currency.USD), transfer.sentAmount)
        assertEquals(Money(502_500L, Currency.EGP), transfer.receivedAmount)
        assertEquals(BigDecimal("50.25"), transfer.appliedRate?.toPerFrom)
        assertEquals(transfer.id, fee.transferFeeForId)
        assertEquals(Money(250L, Currency.USD), fee.amount)
        assertEquals(StarterCategoryDefinitions.EXPENSE_OTHER_ID, fee.categoryId)
        assertEquals(BigDecimal("50.25"), fee.reportingRate.egpPerUnit)

        val balances = runBlocking {
            CalculateAccountBalancesUseCase()(
                accounts = accountRepository.observeAll().first(),
                transactions = stored,
                openingBalances = openingBalanceRepository.observeAll().first()
            )
        }
        // acc-usd: 50_000 - 10_000 - 250 = 39_750
        assertEquals(39_750L, balances.balancesByAccountId.getValue("acc-usd").minorUnits)
        // acc-egp: 100_000 + 502_500 = 602_500
        assertEquals(602_500L, balances.balancesByAccountId.getValue("acc-egp").minorUnits)

        val summary = CalculateFinancialSummaryUseCase()(
            transactions = stored,
            periodStartInclusive = currentNow.minusSeconds(60),
            periodEndExclusive = currentNow.plusSeconds(60)
        )
        // 2.50 USD * 50.25 = 125.625 -> HALF_UP 12_563 minorUnits
        assertEquals(12_563L, summary.totalExpenseEgp.minorUnits)
    }

    @Test
    @Config(qualifiers = "en")
    fun sqliteFailureDuringTransferFeeSubmissionRollsBackRoomAndRestoresEditableScreen() {
        val armed = AtomicBoolean(false)
        val insertCount = AtomicInteger(0)
        val interceptingDb = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        ).setDriver(
            InterceptingDriver(AndroidSQLiteDriver()) { sql, _ ->
                if (armed.get() &&
                    sql.contains("INSERT", ignoreCase = true) &&
                    sql.contains("transactions", ignoreCase = true) &&
                    insertCount.incrementAndGet() == 2
                ) {
                    throw IllegalStateException("Simulated disk I/O error on fee insert")
                }
            }
        ).build()

        try {
            val interceptingSpace = TestDataSpaceFactory.forDatabase(interceptingDb)
            val accRepo = RoomAccountRepository(interceptingSpace)
            val catRepo = RoomCategoryRepository(interceptingSpace)
            val txRepo = RoomTransactionRepository(interceptingSpace)
            val seedTime = Instant.parse("2026-12-01T00:00:00Z")
            runBlocking {
                accRepo.create(account("acc-egp", "Cash EGP", AccountType.CASH, Currency.EGP, seedTime))
                accRepo.create(account("acc-egp-bank", "Bank EGP", AccountType.BANK, Currency.EGP, seedTime))
                catRepo.create(
                    Category(
                        id = StarterCategoryDefinitions.EXPENSE_FEES_ID,
                        name = "Fees & Charges",
                        type = CategoryType.EXPENSE,
                        createdAt = seedTime,
                        updatedAt = seedTime
                    )
                )
            }

            val vm = createViewModel(accRepo, catRepo, txRepo)
            var succeeded = false

            composeRule.setContent {
                ExpenseTrackerTheme {
                    AddTransactionScreen(
                        viewModel = vm,
                        onBack = {},
                        onSuccess = { succeeded = true }
                    )
                }
            }
            awaitLoaded(vm)

            composeRule.onNodeWithTag("transaction_type_transfer").performScrollTo().performClick()
            composeRule.onNodeWithTag("transaction_source_account_picker").performScrollTo().performClick()
            selectAccountFromSheet("acc-egp")
            composeRule.onNodeWithTag("transaction_destination_account_picker").performScrollTo().performClick()
            selectAccountFromSheet("acc-egp-bank")

            enterKeypadNumber("100")
            composeRule.onNodeWithTag("transaction_transfer_fee_amount").performScrollTo().performClick()
            enterKeypadNumber("5")

            armed.set(true)
            composeRule.onNodeWithTag("save_transaction").performClick()
            awaitCondition {
                vm.uiState.value.submissionError != null && !vm.uiState.value.isSubmitting
            }
            composeRule.waitForIdle()

            assertFalse(succeeded)
            assertTrue(
                "Expected zero rows committed after rollback",
                runBlocking { txRepo.observeAll().first().isEmpty() }
            )
            assertEquals(AddTransactionSubmissionError.Unexpected, vm.uiState.value.submissionError)
            assertFalse(vm.uiState.value.isSubmitting)
            assertEquals("100", vm.uiState.value.form.amountText)
            assertEquals("5", vm.uiState.value.form.transferFeeAmountText)

            composeRule.onNodeWithTag("save_transaction").assertIsEnabled()
            composeRule.onNodeWithTag("transaction_amount").assertIsEnabled()
            composeRule.onNodeWithText("Could not save the transaction. Try again.")
                .assertIsDisplayed()
        } finally {
            interceptingDb.close()
        }
    }

    @Test
    @Config(qualifiers = "en")
    fun dstGapRejectedDstOverlapAcceptedAndTimezoneChangePreservesSelectedWallClockTime() {
        currentZone = ZoneId.of("America/New_York")
        currentNow = Instant.parse("2026-07-01T12:00:00Z")
        val viewModel = createViewModel()
        var succeeded = false

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionScreen(
                    viewModel = viewModel,
                    onBack = {},
                    onSuccess = { succeeded = true }
                )
            }
        }
        awaitLoaded(viewModel)

        composeRule.onNodeWithTag("transaction_type_income").performScrollTo().performClick()
        composeRule.onNodeWithTag("transaction_account_picker").performScrollTo().performClick()
        selectAccountFromSheet("acc-egp")
        enterKeypadNumber("75")

        // 1. DST spring-forward gap rejected without saving anything to Room.
        viewModel.selectOccurredDate(LocalDate.of(2026, 3, 8))
        viewModel.selectOccurredTime(LocalTime.of(2, 30))
        composeRule.onNodeWithTag("save_transaction").performClick()
        awaitCondition {
            viewModel.uiState.value.validationError != null && !viewModel.uiState.value.isSubmitting
        }

        assertEquals(
            TransactionFormValidationError.InvalidLocalTimeGap,
            viewModel.uiState.value.validationError
        )
        assertTrue(runBlocking { transactionRepository.observeAll().first().isEmpty() })

        // 2. Select valid DST fall-back overlap time, then change timezone before saving:
        // selected wall-clock date/time must NOT be shifted or overwritten by syncDefaultDateTime().
        val selectedDate = LocalDate.of(2025, 11, 2)
        val selectedTime = LocalTime.of(1, 30)
        viewModel.selectOccurredDate(selectedDate)
        viewModel.selectOccurredTime(selectedTime)

        currentZone = ZoneId.of("Africa/Cairo")
        viewModel.syncDefaultDateTime()
        composeRule.waitForIdle()

        assertEquals(selectedDate, viewModel.uiState.value.form.occurredDate)
        assertEquals(selectedTime, viewModel.uiState.value.form.occurredTime)

        // Restore America/New_York and verify overlap saves cleanly to Room.
        currentZone = ZoneId.of("America/New_York")
        composeRule.onNodeWithTag("save_transaction").performClick()
        awaitCondition { succeeded && !viewModel.uiState.value.isSubmitting }

        assertNull(viewModel.uiState.value.validationError)
        val saved = runBlocking { transactionRepository.observeAll().first().single() } as IncomeTransaction
        assertEquals(Money(7_500L, Currency.EGP), saved.amount)
        assertEquals(
            selectedDate.atTime(selectedTime).atZone(ZoneId.of("America/New_York")).toInstant(),
            saved.occurredAt
        )
    }

    @Test
    @Config(qualifiers = "ar")
    fun arabicRtlEndToEndExpenseCreationPersistsExactAsciiMinorUnitsToRoom() {
        val viewModel = createViewModel()
        var succeeded = false

        composeRule.setContent {
            ExpenseTrackerTheme {
                AddTransactionScreen(
                    viewModel = viewModel,
                    onBack = {},
                    onSuccess = { succeeded = true }
                )
            }
        }
        awaitLoaded(viewModel)

        composeRule.onNodeWithTag("transaction_account_picker").performScrollTo().performClick()
        selectAccountFromSheet("acc-sar")

        // Tap Arabic-localized keypad keys (٢٥٫٥٠) and SAR reporting rate (١٢٫٦٠).
        enterKeypadNumber("25.50")
        composeRule.onNodeWithTag("transaction_category_${StarterCategoryDefinitions.EXPENSE_FOOD_ID}")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("transaction_reporting_rate").performScrollTo().performClick()
        enterKeypadNumber("12.60")

        composeRule.onNodeWithTag("save_transaction").performClick()
        awaitCondition { succeeded && !viewModel.uiState.value.isSubmitting }

        val stored = runBlocking { transactionRepository.observeAll().first().single() } as ExpenseTransaction
        assertEquals("acc-sar", stored.sourceAccountId)
        assertEquals(Money(2_550L, Currency.SAR), stored.amount)
        assertEquals(0, BigDecimal("12.60").compareTo(stored.reportingRate.egpPerUnit))
    }

    private fun selectAccountFromSheet(accountId: String) {
        val optionTag = "account_option_$accountId"
        awaitCondition {
            composeRule.onAllNodesWithTag(optionTag).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(optionTag).performClick()
        awaitCondition {
            composeRule.onAllNodesWithTag(optionTag).fetchSemanticsNodes().isEmpty()
        }
    }

    private fun awaitCondition(condition: () -> Boolean) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
        composeRule.waitForIdle()
    }

    private fun awaitLoaded(viewModel: AddTransactionViewModel) {
        awaitCondition {
            val state = viewModel.uiState.value
            !state.isLoadingAccounts && !state.isLoadingCategories &&
                state.accounts.isNotEmpty() && state.categories.isNotEmpty()
        }
    }

    private fun enterKeypadNumber(value: String) {
        value.forEach { ch ->
            val tag = when (ch) {
                '.' -> "keypad_key_dot"
                else -> "keypad_key_$ch"
            }
            composeRule.onNodeWithTag(tag).performClick()
        }
    }

    private fun createViewModel(
        accRepo: RoomAccountRepository = accountRepository,
        catRepo: RoomCategoryRepository = categoryRepository,
        txRepo: RoomTransactionRepository = transactionRepository
    ): AddTransactionViewModel = AddTransactionViewModel(
        observeActiveAccountsUseCase = ObserveActiveAccountsUseCase(accRepo),
        observeActiveCategoriesUseCase = ObserveActiveCategoriesUseCase(catRepo),
        createTransactionUseCase = CreateTransactionUseCase(txRepo),
        createTransferWithFeeUseCase = CreateTransferWithFeeUseCase(txRepo)
    ).apply {
        nowProvider = { currentNow }
        zoneIdProvider = { currentZone }
        syncDefaultDateTime()
    }

    private fun account(
        id: String,
        name: String,
        type: AccountType,
        currency: Currency,
        createdAt: Instant
    ) = Account(
        id = id,
        name = name,
        type = type,
        currency = currency,
        createdAt = createdAt,
        updatedAt = createdAt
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
}
