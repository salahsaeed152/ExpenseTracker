package com.ward.expensetracker.feature.backup.integration

import android.os.Looper
import androidx.room3.Room
import androidx.room3.useWriterConnection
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
import com.ward.expensetracker.feature.backup.data.local.RoomBackupRepository
import com.ward.expensetracker.feature.backup.data.local.RoomBackupRestoreRepository
import com.ward.expensetracker.feature.backup.data.serialization.BackupJsonCodec
import com.ward.expensetracker.feature.backup.data.serialization.BackupJsonParser
import com.ward.expensetracker.feature.backup.domain.model.BackupImportResult
import com.ward.expensetracker.feature.backup.domain.model.BackupRestoreResult
import com.ward.expensetracker.feature.backup.domain.usecase.RestoreBackupUseCase
import com.ward.expensetracker.feature.backup.domain.validation.BackupSnapshotValidator
import com.ward.expensetracker.feature.categories.data.repository.RoomCategoryRepository
import com.ward.expensetracker.feature.categories.domain.model.StarterCategoryDefinitions
import com.ward.expensetracker.feature.categories.domain.usecase.ObserveActiveCategoriesUseCase
import com.ward.expensetracker.feature.transactions.data.repository.RoomTransactionRepository
import com.ward.expensetracker.feature.transactions.domain.usecase.CreateTransactionUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.CreateTransferWithFeeUseCase
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormType
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionViewModel
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AddTransactionBackupRoundTripIntegrationTest {

    private lateinit var sourceDb: ExpenseTrackerDatabase
    private lateinit var targetDb: ExpenseTrackerDatabase

    @Before
    fun setUp() {
        sourceDb = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        ).setDriver(AndroidSQLiteDriver()).build()
        targetDb = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        ).setDriver(AndroidSQLiteDriver()).build()
    }

    @After
    fun tearDown() {
        sourceDb.close()
        targetDb.close()
    }

    @Test
    fun backupExportParseValidateRestorePreservesC8TransactionsTimestampsFeesAndBalances() {
        val sourceSpace = TestDataSpaceFactory.forDatabase(sourceDb)
        val targetSpace = TestDataSpaceFactory.forDatabase(targetDb)
        val sourceAccountRepo = RoomAccountRepository(sourceSpace)
        val sourceObRepo = RoomOpeningBalanceRepository(sourceSpace)
        val sourceCatRepo = RoomCategoryRepository(sourceSpace)
        val sourceTxRepo = RoomTransactionRepository(sourceSpace)

        val seedTime = Instant.parse("2026-12-01T00:00:00Z")
        runBlocking {
            sourceAccountRepo.create(account("acc-egp", "Cash EGP", AccountType.CASH, Currency.EGP, seedTime))
            sourceAccountRepo.create(account("acc-usd", "USD Vault", AccountType.BANK, Currency.USD, seedTime))
            sourceObRepo.create(
                OpeningBalance(
                    id = "ob-usd",
                    accountId = "acc-usd",
                    amount = Money(100_000L, Currency.USD),
                    effectiveAt = seedTime,
                    createdAt = seedTime
                )
            )
            sourceCatRepo.create(
                Category(
                    id = StarterCategoryDefinitions.EXPENSE_FOOD_ID,
                    name = "Food & Dining",
                    type = CategoryType.EXPENSE,
                    createdAt = seedTime,
                    updatedAt = seedTime
                )
            )
            sourceCatRepo.create(
                Category(
                    id = StarterCategoryDefinitions.EXPENSE_FEES_ID,
                    name = "Fees & Charges",
                    type = CategoryType.EXPENSE,
                    createdAt = seedTime,
                    updatedAt = seedTime
                )
            )
        }

        var currentNow = Instant.parse("2026-12-16T10:00:00Z")
        val viewModel = AddTransactionViewModel(
            observeActiveAccountsUseCase = ObserveActiveAccountsUseCase(sourceAccountRepo),
            observeActiveCategoriesUseCase = ObserveActiveCategoriesUseCase(sourceCatRepo),
            createTransactionUseCase = CreateTransactionUseCase(sourceTxRepo),
            createTransferWithFeeUseCase = CreateTransferWithFeeUseCase(sourceTxRepo)
        ).apply {
            nowProvider = { currentNow }
            zoneIdProvider = { ZoneId.of("UTC") }
        }
        waitUntil {
            val s = viewModel.uiState.value
            !s.isLoadingAccounts && !s.isLoadingCategories &&
                s.accounts.isNotEmpty() && s.categories.isNotEmpty()
        }

        // 1. Create USD expense with separate occurredAt and 8-decimal reporting rate.
        viewModel.selectType(TransactionFormType.EXPENSE)
        viewModel.selectSourceAccount("acc-usd")
        viewModel.selectCategory(StarterCategoryDefinitions.EXPENSE_FOOD_ID)
        viewModel.updateAmount("30.25")
        viewModel.updateReportingRate("49.12345678")
        viewModel.selectOccurredDate(LocalDate.of(2026, 12, 12))
        viewModel.selectOccurredTime(LocalTime.of(18, 45))
        viewModel.updateNote("Hotel dinner")
        submitAndWait(viewModel)

        // 2. Create EGP income with optional null category.
        currentNow = Instant.parse("2026-12-16T11:00:00Z")
        viewModel.selectType(TransactionFormType.INCOME)
        viewModel.selectDestinationAccount("acc-egp")
        viewModel.updateAmount("500")
        viewModel.selectOccurredDate(LocalDate.of(2026, 12, 14))
        viewModel.selectOccurredTime(LocalTime.of(9, 15))
        submitAndWait(viewModel)

        // 3. Create cross-currency USD -> EGP transfer with linked USD fee.
        currentNow = Instant.parse("2026-12-16T12:00:00Z")
        viewModel.selectType(TransactionFormType.TRANSFER)
        viewModel.selectSourceAccount("acc-usd")
        viewModel.selectDestinationAccount("acc-egp")
        viewModel.updateAmount("200")
        viewModel.updateReceivedAmount("10050")
        viewModel.updateTransferRate("50.25")
        viewModel.updateTransferFeeAmount("4.50")
        viewModel.copyTransferRateToFeeReportingRate()
        viewModel.selectOccurredDate(LocalDate.of(2026, 12, 15))
        viewModel.selectOccurredTime(LocalTime.of(16, 0))
        submitAndWait(viewModel)

        val sourceTransactions = runBlocking { sourceTxRepo.observeAll().first() }
        assertEquals(4, sourceTransactions.size)

        // Export -> Serialize -> Parse -> Validate -> Restore into targetDb.
        val balancesUseCase = CalculateAccountBalancesUseCase()
        val restoreResult = runBlocking {
            val envelope = RoomBackupRepository(sourceSpace).readSnapshot(createdAtUtc = 1_765_900_000_000L)
            val jsonBytes = ByteArrayOutputStream().apply {
                BackupJsonCodec().write(envelope, this)
            }.toByteArray()

            val parsed = BackupJsonParser().parse(ByteArrayInputStream(jsonBytes))
            val importResult = BackupSnapshotValidator(balancesUseCase).validate(parsed)
            assertTrue("Expected backup validation Ready, got $importResult", importResult is BackupImportResult.Ready)
            val validated = importResult as BackupImportResult.Ready

            // Pre-seed unrelated row in targetDb to verify full atomic replacement.
            RoomAccountRepository(targetSpace).create(
                account("old-temp", "Stale Account", AccountType.CASH, Currency.EGP, seedTime)
            )
            RestoreBackupUseCase(RoomBackupRestoreRepository(targetSpace))(validated)
        }
        assertTrue(restoreResult is BackupRestoreResult.Success)

        val hasFkViolation = runBlocking {
            targetDb.useWriterConnection { connection ->
                connection.usePrepared("PRAGMA foreign_key_check") { it.step() }
            }
        }
        assertFalse(hasFkViolation)

        val restoredAccounts = runBlocking { RoomAccountRepository(targetSpace).observeAll().first() }
        val restoredOpeningBalances = runBlocking { RoomOpeningBalanceRepository(targetSpace).observeAll().first() }
        val restoredTransactions = runBlocking { RoomTransactionRepository(targetSpace).observeAll().first() }

        assertNull(restoredAccounts.firstOrNull { it.id == "old-temp" })
        assertEquals(sourceTransactions, restoredTransactions)

        val restoredExpense = restoredTransactions.filterIsInstance<ExpenseTransaction>()
            .first { it.transferFeeForId == null }
        assertEquals(Instant.parse("2026-12-12T18:45:00Z"), restoredExpense.occurredAt)
        assertEquals(Instant.parse("2026-12-16T10:00:00Z"), restoredExpense.createdAt)
        assertEquals(BigDecimal("49.12345678"), restoredExpense.reportingRate.egpPerUnit)
        assertEquals(restoredExpense.createdAt, restoredExpense.reportingRate.recordedAt)

        val restoredIncome = restoredTransactions.filterIsInstance<IncomeTransaction>().single()
        assertNull(restoredIncome.categoryId)
        assertEquals(Instant.parse("2026-12-14T09:15:00Z"), restoredIncome.occurredAt)
        assertEquals(Instant.parse("2026-12-16T11:00:00Z"), restoredIncome.createdAt)

        val restoredTransfer = restoredTransactions.filterIsInstance<TransferTransaction>().single()
        val restoredFee = restoredTransactions.filterIsInstance<ExpenseTransaction>()
            .single { it.transferFeeForId != null }
        assertEquals(restoredTransfer.id, restoredFee.transferFeeForId)
        assertEquals(Money(450L, Currency.USD), restoredFee.amount)
        assertEquals(BigDecimal("50.25"), restoredFee.reportingRate.egpPerUnit)
        assertEquals(BigDecimal("50.25"), restoredTransfer.appliedRate?.toPerFrom)
        assertEquals(restoredTransfer.createdAt, restoredTransfer.appliedRate?.appliedAt)

        val sourceBalances = runBlocking {
            balancesUseCase(
                accounts = sourceAccountRepo.observeAll().first(),
                transactions = sourceTransactions,
                openingBalances = sourceObRepo.observeAll().first()
            )
        }
        val targetBalances = balancesUseCase(
            accounts = restoredAccounts,
            transactions = restoredTransactions,
            openingBalances = restoredOpeningBalances
        )
        assertEquals(sourceBalances, targetBalances)

        val summaryUseCase = CalculateFinancialSummaryUseCase()
        val periodStart = Instant.parse("2026-12-01T00:00:00Z")
        val periodEnd = Instant.parse("2026-12-31T23:59:59Z")
        assertEquals(
            summaryUseCase(sourceTransactions, periodStart, periodEnd),
            summaryUseCase(restoredTransactions, periodStart, periodEnd)
        )
    }

    private fun submitAndWait(viewModel: AddTransactionViewModel) {
        var submitted = false
        viewModel.submit { submitted = true }
        waitUntil { submitted && !viewModel.uiState.value.isSubmitting }
    }

    private fun waitUntil(timeoutMs: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) {
                throw AssertionError("Timed out waiting for integration condition")
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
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
}
