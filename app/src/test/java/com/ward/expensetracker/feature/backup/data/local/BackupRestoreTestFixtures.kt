package com.ward.expensetracker.feature.backup.data.local

import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.domain.usecase.CalculateAccountBalancesUseCase
import com.ward.expensetracker.feature.accounts.data.local.AccountEntity
import com.ward.expensetracker.feature.accounts.data.local.OpeningBalanceEntity
import com.ward.expensetracker.feature.backup.domain.model.AccountBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.BackupDataSnapshot
import com.ward.expensetracker.feature.backup.domain.model.BackupEnvelope
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.backup.domain.model.BackupImportResult
import com.ward.expensetracker.feature.backup.domain.model.CategoryBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.InitializationMarkerBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.OpeningBalanceBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.ParsedBackup
import com.ward.expensetracker.feature.backup.domain.model.TransactionBackupRecord
import com.ward.expensetracker.feature.backup.domain.validation.BackupSnapshotValidator
import com.ward.expensetracker.feature.categories.data.local.CategoryEntity
import com.ward.expensetracker.feature.transactions.data.local.TransactionEntity
import com.ward.expensetracker.core.database.InitializationMarkerEntity
import org.junit.Assert.assertTrue

internal object BackupRestoreTestFixtures {

    val validator = BackupSnapshotValidator(CalculateAccountBalancesUseCase())

    data class RawTableDump(
        val accounts: List<AccountEntity>,
        val categories: List<CategoryEntity>,
        val openingBalances: List<OpeningBalanceEntity>,
        val transactions: List<TransactionEntity>,
        val markers: List<InitializationMarkerEntity>
    )

    suspend fun dumpTables(database: ExpenseTrackerDatabase): RawTableDump = RawTableDump(
        accounts = database.accountDao().getAll(),
        categories = database.categoryDao().getAll(),
        openingBalances = database.openingBalanceDao().getAll(),
        transactions = database.transactionDao().getAll(),
        markers = database.initializationMarkerDao().getAll()
    )

    suspend fun seedBaseline(database: ExpenseTrackerDatabase) {
        database.accountDao().insertAll(baselineAccounts())
        database.categoryDao().insertAll(baselineCategories())
        database.openingBalanceDao().insertAll(baselineOpeningBalances())
        val (fees, nonFees) = baselineTransactions().partition { it.transferFeeForId != null }
        database.transactionDao().insertAll(nonFees)
        database.transactionDao().insertAll(fees)
        database.initializationMarkerDao().insertAll(baselineMarkers())
    }

    fun validatedReplacementResult(): BackupImportResult.Ready {
        val result = validator.validate(
            ParsedBackup(
                envelope = replacementEnvelope(),
                hasUnknownKeys = false
            )
        )
        assertTrue("Expected replacement snapshot to pass C-7.3.2 validation: $result", result is BackupImportResult.Ready)
        return result as BackupImportResult.Ready
    }

    fun baselineAccounts(): List<AccountEntity> = listOf(
        AccountEntity(
            id = "base-acc-egp",
            name = "Baseline Cash EGP",
            accountType = "CASH",
            currencyCode = "EGP",
            createdAtUtc = 1_000L,
            updatedAtUtc = 1_000L,
            archivedAtUtc = null
        ),
        AccountEntity(
            id = "base-acc-usd",
            name = "Baseline Bank USD",
            accountType = "BANK",
            currencyCode = "USD",
            createdAtUtc = 1_100L,
            updatedAtUtc = 1_200L,
            archivedAtUtc = null
        ),
        AccountEntity(
            id = "base-acc-egp-2",
            name = "Baseline Wallet EGP",
            accountType = "WALLET",
            currencyCode = "EGP",
            createdAtUtc = 1_150L,
            updatedAtUtc = 1_150L,
            archivedAtUtc = null
        )
    )

    fun baselineCategories(): List<CategoryEntity> = listOf(
        CategoryEntity(
            id = "base-cat-inc",
            name = "Baseline Salary",
            categoryType = "INCOME",
            createdAtUtc = 1_000L,
            updatedAtUtc = 1_000L,
            archivedAtUtc = null
        ),
        CategoryEntity(
            id = "base-cat-exp",
            name = "Baseline Food",
            categoryType = "EXPENSE",
            createdAtUtc = 1_050L,
            updatedAtUtc = 1_050L,
            archivedAtUtc = null
        ),
        CategoryEntity(
            id = "base-cat-exp-arch",
            name = "Baseline Old",
            categoryType = "EXPENSE",
            createdAtUtc = 1_100L,
            updatedAtUtc = 1_500L,
            archivedAtUtc = 1_500L
        )
    )

    fun baselineOpeningBalances(): List<OpeningBalanceEntity> = listOf(
        OpeningBalanceEntity(
            id = "base-ob-egp",
            accountId = "base-acc-egp",
            amountMinorUnits = 500_000L,
            amountCurrencyCode = "EGP",
            effectiveAtUtc = 900L,
            createdAtUtc = 1_000L
        ),
        OpeningBalanceEntity(
            id = "base-ob-usd",
            accountId = "base-acc-usd",
            amountMinorUnits = 10_000L,
            amountCurrencyCode = "USD",
            effectiveAtUtc = 950L,
            createdAtUtc = 1_100L
        )
    )

    fun baselineTransactions(): List<TransactionEntity> = listOf(
        TransactionEntity(
            id = "base-tx-inc",
            transactionType = "INCOME",
            occurredAtUtc = 2_000L,
            createdAtUtc = 2_001L,
            note = "Base income",
            voidedAtUtc = null,
            sourceAccountId = null,
            destinationAccountId = "base-acc-egp",
            amountMinorUnits = 100_000L,
            amountCurrencyCode = "EGP",
            categoryId = "base-cat-inc",
            reportingCurrencyCode = "EGP",
            reportingEgpPerUnit = "1",
            reportingRecordedAtUtc = 2_001L,
            sentAmountMinorUnits = null,
            sentCurrencyCode = null,
            receivedAmountMinorUnits = null,
            receivedCurrencyCode = null,
            transferRateFromCurrencyCode = null,
            transferRateToCurrencyCode = null,
            transferRateToPerFrom = null,
            transferRateAppliedAtUtc = null,
            transferFeeForId = null
        ),
        TransactionEntity(
            id = "base-tx-exp",
            transactionType = "EXPENSE",
            occurredAtUtc = 2_100L,
            createdAtUtc = 2_101L,
            note = "Base expense",
            voidedAtUtc = null,
            sourceAccountId = "base-acc-egp",
            destinationAccountId = null,
            amountMinorUnits = 25_000L,
            amountCurrencyCode = "EGP",
            categoryId = "base-cat-exp",
            reportingCurrencyCode = "EGP",
            reportingEgpPerUnit = "1",
            reportingRecordedAtUtc = 2_101L,
            sentAmountMinorUnits = null,
            sentCurrencyCode = null,
            receivedAmountMinorUnits = null,
            receivedCurrencyCode = null,
            transferRateFromCurrencyCode = null,
            transferRateToCurrencyCode = null,
            transferRateToPerFrom = null,
            transferRateAppliedAtUtc = null,
            transferFeeForId = null
        ),
        TransactionEntity(
            id = "base-tx-tr-same",
            transactionType = "TRANSFER",
            occurredAtUtc = 2_200L,
            createdAtUtc = 2_201L,
            note = "Same currency transfer",
            voidedAtUtc = null,
            sourceAccountId = "base-acc-egp",
            destinationAccountId = "base-acc-egp-2",
            amountMinorUnits = null,
            amountCurrencyCode = null,
            categoryId = null,
            reportingCurrencyCode = null,
            reportingEgpPerUnit = null,
            reportingRecordedAtUtc = null,
            sentAmountMinorUnits = 20_000L,
            sentCurrencyCode = "EGP",
            receivedAmountMinorUnits = 20_000L,
            receivedCurrencyCode = "EGP",
            transferRateFromCurrencyCode = null,
            transferRateToCurrencyCode = null,
            transferRateToPerFrom = null,
            transferRateAppliedAtUtc = null,
            transferFeeForId = null
        ),
        TransactionEntity(
            id = "base-tx-tr-cross",
            transactionType = "TRANSFER",
            occurredAtUtc = 2_300L,
            createdAtUtc = 2_301L,
            note = "Cross currency transfer",
            voidedAtUtc = null,
            sourceAccountId = "base-acc-egp",
            destinationAccountId = "base-acc-usd",
            amountMinorUnits = null,
            amountCurrencyCode = null,
            categoryId = null,
            reportingCurrencyCode = null,
            reportingEgpPerUnit = null,
            reportingRecordedAtUtc = null,
            sentAmountMinorUnits = 50_000L,
            sentCurrencyCode = "EGP",
            receivedAmountMinorUnits = 1_000L,
            receivedCurrencyCode = "USD",
            transferRateFromCurrencyCode = "EGP",
            transferRateToCurrencyCode = "USD",
            transferRateToPerFrom = "0.02",
            transferRateAppliedAtUtc = 2_300L,
            transferFeeForId = null
        ),
        TransactionEntity(
            id = "base-tx-fee",
            transactionType = "EXPENSE",
            occurredAtUtc = 2_300L,
            createdAtUtc = 2_302L,
            note = "Base transfer fee",
            voidedAtUtc = null,
            sourceAccountId = "base-acc-egp",
            destinationAccountId = null,
            amountMinorUnits = 1_000L,
            amountCurrencyCode = "EGP",
            categoryId = "base-cat-exp",
            reportingCurrencyCode = "EGP",
            reportingEgpPerUnit = "1",
            reportingRecordedAtUtc = 2_302L,
            sentAmountMinorUnits = null,
            sentCurrencyCode = null,
            receivedAmountMinorUnits = null,
            receivedCurrencyCode = null,
            transferRateFromCurrencyCode = null,
            transferRateToCurrencyCode = null,
            transferRateToPerFrom = null,
            transferRateAppliedAtUtc = null,
            transferFeeForId = "base-tx-tr-cross"
        ),
        TransactionEntity(
            id = "base-tx-void",
            transactionType = "EXPENSE",
            occurredAtUtc = 2_400L,
            createdAtUtc = 2_401L,
            note = "Voided baseline expense",
            voidedAtUtc = 2_500L,
            sourceAccountId = "base-acc-egp",
            destinationAccountId = null,
            amountMinorUnits = 9_999L,
            amountCurrencyCode = "EGP",
            categoryId = "base-cat-exp-arch",
            reportingCurrencyCode = "EGP",
            reportingEgpPerUnit = "1",
            reportingRecordedAtUtc = 2_401L,
            sentAmountMinorUnits = null,
            sentCurrencyCode = null,
            receivedAmountMinorUnits = null,
            receivedCurrencyCode = null,
            transferRateFromCurrencyCode = null,
            transferRateToCurrencyCode = null,
            transferRateToPerFrom = null,
            transferRateAppliedAtUtc = null,
            transferFeeForId = null
        )
    )

    fun baselineMarkers(): List<InitializationMarkerEntity> = listOf(
        InitializationMarkerEntity(key = "base_marker_a", completedAtUtc = 500L),
        InitializationMarkerEntity(key = "starter_categories_v1", completedAtUtc = 600L)
    )

    fun replacementEnvelope(createdAtUtc: Long = 9_999_000L): BackupEnvelope = BackupEnvelope(
        applicationId = BackupFormatConstants.APPLICATION_ID,
        backupFormatVersion = BackupFormatConstants.FORMAT_VERSION,
        minCompatibleBackupVersion = BackupFormatConstants.MIN_COMPATIBLE_VERSION,
        databaseSchemaVersion = BackupFormatConstants.SUPPORTED_DATABASE_SCHEMA_VERSION,
        createdAtUtc = createdAtUtc,
        data = BackupDataSnapshot(
            accounts = listOf(
                AccountBackupRecord(
                    id = "new-acc-egp",
                    name = "Restored Cash EGP",
                    accountType = "CASH",
                    currencyCode = "EGP",
                    createdAtUtc = 10_000L,
                    updatedAtUtc = 10_000L,
                    archivedAtUtc = null
                ),
                AccountBackupRecord(
                    id = "new-acc-usd",
                    name = "Restored Bank USD",
                    accountType = "BANK",
                    currencyCode = "USD",
                    createdAtUtc = 10_100L,
                    updatedAtUtc = 10_100L,
                    archivedAtUtc = null
                ),
                AccountBackupRecord(
                    id = "new-acc-sar",
                    name = "Archived Wallet SAR",
                    accountType = "WALLET",
                    currencyCode = "SAR",
                    createdAtUtc = 10_200L,
                    updatedAtUtc = 10_500L,
                    archivedAtUtc = 10_500L
                )
            ),
            categories = listOf(
                CategoryBackupRecord(
                    id = "new-cat-inc",
                    name = "Restored Salary",
                    categoryType = "INCOME",
                    createdAtUtc = 10_000L,
                    updatedAtUtc = 10_000L,
                    archivedAtUtc = null
                ),
                CategoryBackupRecord(
                    id = "new-cat-exp",
                    name = "Restored Bills",
                    categoryType = "EXPENSE",
                    createdAtUtc = 10_100L,
                    updatedAtUtc = 10_100L,
                    archivedAtUtc = null
                ),
                CategoryBackupRecord(
                    id = "new-cat-exp-arch",
                    name = "Archived Legacy Fee",
                    categoryType = "EXPENSE",
                    createdAtUtc = 10_200L,
                    updatedAtUtc = 10_600L,
                    archivedAtUtc = 10_600L
                )
            ),
            openingBalances = listOf(
                OpeningBalanceBackupRecord(
                    id = "new-ob-egp",
                    accountId = "new-acc-egp",
                    amountMinorUnits = 200_000L,
                    amountCurrencyCode = "EGP",
                    effectiveAtUtc = 9_000L,
                    createdAtUtc = 10_000L
                ),
                OpeningBalanceBackupRecord(
                    id = "new-ob-usd",
                    accountId = "new-acc-usd",
                    amountMinorUnits = 0L,
                    amountCurrencyCode = "USD",
                    effectiveAtUtc = 9_100L,
                    createdAtUtc = 10_100L
                ),
                OpeningBalanceBackupRecord(
                    id = "new-ob-sar",
                    accountId = "new-acc-sar",
                    amountMinorUnits = -500L,
                    amountCurrencyCode = "SAR",
                    effectiveAtUtc = 9_200L,
                    createdAtUtc = 10_200L
                )
            ),
            transactions = listOf(
                TransactionBackupRecord(
                    id = "new-tx-inc-null",
                    transactionType = "INCOME",
                    occurredAtUtc = 11_000L,
                    createdAtUtc = 11_001L,
                    note = "Uncategorized income",
                    voidedAtUtc = null,
                    sourceAccountId = null,
                    destinationAccountId = "new-acc-egp",
                    amountMinorUnits = 40_000L,
                    amountCurrencyCode = "EGP",
                    categoryId = null,
                    reportingCurrencyCode = "EGP",
                    reportingEgpPerUnit = "1",
                    reportingRecordedAtUtc = 11_001L,
                    sentAmountMinorUnits = null,
                    sentCurrencyCode = null,
                    receivedAmountMinorUnits = null,
                    receivedCurrencyCode = null,
                    transferRateFromCurrencyCode = null,
                    transferRateToCurrencyCode = null,
                    transferRateToPerFrom = null,
                    transferRateAppliedAtUtc = null,
                    transferFeeForId = null
                ),
                TransactionBackupRecord(
                    id = "new-tx-inc-usd",
                    transactionType = "INCOME",
                    occurredAtUtc = 11_100L,
                    createdAtUtc = 11_101L,
                    note = "USD bonus",
                    voidedAtUtc = null,
                    sourceAccountId = null,
                    destinationAccountId = "new-acc-usd",
                    amountMinorUnits = 5_000L,
                    amountCurrencyCode = "USD",
                    categoryId = "new-cat-inc",
                    reportingCurrencyCode = "USD",
                    reportingEgpPerUnit = "49.12345678",
                    reportingRecordedAtUtc = 11_101L,
                    sentAmountMinorUnits = null,
                    sentCurrencyCode = null,
                    receivedAmountMinorUnits = null,
                    receivedCurrencyCode = null,
                    transferRateFromCurrencyCode = null,
                    transferRateToCurrencyCode = null,
                    transferRateToPerFrom = null,
                    transferRateAppliedAtUtc = null,
                    transferFeeForId = null
                ),
                TransactionBackupRecord(
                    id = "new-tx-exp",
                    transactionType = "EXPENSE",
                    occurredAtUtc = 11_200L,
                    createdAtUtc = 11_201L,
                    note = "Restored bill",
                    voidedAtUtc = null,
                    sourceAccountId = "new-acc-egp",
                    destinationAccountId = null,
                    amountMinorUnits = 15_000L,
                    amountCurrencyCode = "EGP",
                    categoryId = "new-cat-exp",
                    reportingCurrencyCode = "EGP",
                    reportingEgpPerUnit = "1",
                    reportingRecordedAtUtc = 11_201L,
                    sentAmountMinorUnits = null,
                    sentCurrencyCode = null,
                    receivedAmountMinorUnits = null,
                    receivedCurrencyCode = null,
                    transferRateFromCurrencyCode = null,
                    transferRateToCurrencyCode = null,
                    transferRateToPerFrom = null,
                    transferRateAppliedAtUtc = null,
                    transferFeeForId = null
                ),
                TransactionBackupRecord(
                    id = "new-tx-tr-cross-void",
                    transactionType = "TRANSFER",
                    occurredAtUtc = 11_300L,
                    createdAtUtc = 11_301L,
                    note = "Voided historical transfer",
                    voidedAtUtc = 11_400L,
                    sourceAccountId = "new-acc-egp",
                    destinationAccountId = "new-acc-usd",
                    amountMinorUnits = null,
                    amountCurrencyCode = null,
                    categoryId = null,
                    reportingCurrencyCode = null,
                    reportingEgpPerUnit = null,
                    reportingRecordedAtUtc = null,
                    sentAmountMinorUnits = 50_000L,
                    sentCurrencyCode = "EGP",
                    receivedAmountMinorUnits = 1_000L,
                    receivedCurrencyCode = "USD",
                    transferRateFromCurrencyCode = "EGP",
                    transferRateToCurrencyCode = "USD",
                    transferRateToPerFrom = "0.02035",
                    transferRateAppliedAtUtc = 11_300L,
                    transferFeeForId = null
                ),
                TransactionBackupRecord(
                    id = "new-tx-tr-cross-active",
                    transactionType = "TRANSFER",
                    occurredAtUtc = 11_500L,
                    createdAtUtc = 11_501L,
                    note = "Active cross transfer",
                    voidedAtUtc = null,
                    sourceAccountId = "new-acc-egp",
                    destinationAccountId = "new-acc-sar",
                    amountMinorUnits = null,
                    amountCurrencyCode = null,
                    categoryId = null,
                    reportingCurrencyCode = null,
                    reportingEgpPerUnit = null,
                    reportingRecordedAtUtc = null,
                    sentAmountMinorUnits = 10_000L,
                    sentCurrencyCode = "EGP",
                    receivedAmountMinorUnits = 750L,
                    receivedCurrencyCode = "SAR",
                    transferRateFromCurrencyCode = "EGP",
                    transferRateToCurrencyCode = "SAR",
                    transferRateToPerFrom = "0.075",
                    transferRateAppliedAtUtc = 11_500L,
                    transferFeeForId = null
                ),
                // Fee listed intentionally linked to the voided transfer to confirm historical restore.
                TransactionBackupRecord(
                    id = "new-tx-fee-on-void",
                    transactionType = "EXPENSE",
                    occurredAtUtc = 11_300L,
                    createdAtUtc = 11_302L,
                    note = "Fee on voided transfer",
                    voidedAtUtc = null,
                    sourceAccountId = "new-acc-egp",
                    destinationAccountId = null,
                    amountMinorUnits = 500L,
                    amountCurrencyCode = "EGP",
                    categoryId = "new-cat-exp-arch",
                    reportingCurrencyCode = "EGP",
                    reportingEgpPerUnit = "1",
                    reportingRecordedAtUtc = 11_302L,
                    sentAmountMinorUnits = null,
                    sentCurrencyCode = null,
                    receivedAmountMinorUnits = null,
                    receivedCurrencyCode = null,
                    transferRateFromCurrencyCode = null,
                    transferRateToCurrencyCode = null,
                    transferRateToPerFrom = null,
                    transferRateAppliedAtUtc = null,
                    transferFeeForId = "new-tx-tr-cross-void"
                )
            ),
            initializationMarkers = listOf(
                InitializationMarkerBackupRecord(key = "new_marker_a", completedAtUtc = 12_000L),
                InitializationMarkerBackupRecord(key = "starter_categories_v1", completedAtUtc = 12_100L)
            )
        )
    )
}
