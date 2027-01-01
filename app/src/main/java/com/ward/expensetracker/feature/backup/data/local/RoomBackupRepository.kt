package com.ward.expensetracker.feature.backup.data.local

import androidx.room3.withReadTransaction
import com.ward.expensetracker.core.database.InitializationMarkerEntity
import com.ward.expensetracker.core.dataspace.DataSpaceNotReadyException
import com.ward.expensetracker.core.dataspace.LocalDataSpaceManager
import com.ward.expensetracker.feature.accounts.data.local.AccountEntity
import com.ward.expensetracker.feature.accounts.data.local.OpeningBalanceEntity
import com.ward.expensetracker.feature.backup.domain.model.AccountBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.BackupDataSnapshot
import com.ward.expensetracker.feature.backup.domain.model.BackupEnvelope
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.backup.domain.model.CategoryBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.InitializationMarkerBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.OpeningBalanceBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.TransactionBackupRecord
import com.ward.expensetracker.feature.backup.domain.repository.BackupRepository
import com.ward.expensetracker.feature.categories.data.local.CategoryEntity
import com.ward.expensetracker.feature.transactions.data.local.TransactionEntity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads all five persisted Room tables and the live SQLite `user_version` inside a single
 * lease-protected, generation-checked Room 3 read transaction for the active local data space.
 */
@Singleton
class RoomBackupRepository @Inject constructor(
    private val dataSpaceManager: LocalDataSpaceManager
) : BackupRepository {

    override suspend fun readSnapshot(createdAtUtc: Long): BackupEnvelope {
        val activeSpace = dataSpaceManager.currentSpaceOrNull()
            ?: throw DataSpaceNotReadyException(dataSpaceManager.state.value)
        return dataSpaceManager.readBackupSnapshot(
            expectedId = activeSpace.id,
            expectedGeneration = activeSpace.generation
        ) { database ->
            database.withReadTransaction {
                val schemaVersion = usePrepared("PRAGMA user_version") { statement ->
                    check(statement.step()) { "Unable to read database user_version" }
                    statement.getLong(0).toInt()
                }
                val accounts = database.accountDao().getAll().map(AccountEntity::toBackupRecord)
                val categories = database.categoryDao().getAll().map(CategoryEntity::toBackupRecord)
                val openingBalances = database.openingBalanceDao().getAll()
                    .map(OpeningBalanceEntity::toBackupRecord)
                val transactions = database.transactionDao().getAll()
                    .map(TransactionEntity::toBackupRecord)
                val initializationMarkers = database.initializationMarkerDao().getAll()
                    .map(InitializationMarkerEntity::toBackupRecord)

                BackupEnvelope(
                    applicationId = BackupFormatConstants.APPLICATION_ID,
                    backupFormatVersion = BackupFormatConstants.FORMAT_VERSION,
                    minCompatibleBackupVersion = BackupFormatConstants.MIN_COMPATIBLE_VERSION,
                    databaseSchemaVersion = schemaVersion,
                    createdAtUtc = createdAtUtc,
                    data = BackupDataSnapshot(
                        accounts = accounts,
                        categories = categories,
                        openingBalances = openingBalances,
                        transactions = transactions,
                        initializationMarkers = initializationMarkers
                    )
                )
            }
        }
    }
}

private fun AccountEntity.toBackupRecord(): AccountBackupRecord = AccountBackupRecord(
    id = id,
    name = name,
    accountType = accountType,
    currencyCode = currencyCode,
    createdAtUtc = createdAtUtc,
    updatedAtUtc = updatedAtUtc,
    archivedAtUtc = archivedAtUtc
)

private fun CategoryEntity.toBackupRecord(): CategoryBackupRecord = CategoryBackupRecord(
    id = id,
    name = name,
    categoryType = categoryType,
    createdAtUtc = createdAtUtc,
    updatedAtUtc = updatedAtUtc,
    archivedAtUtc = archivedAtUtc
)

private fun OpeningBalanceEntity.toBackupRecord(): OpeningBalanceBackupRecord =
    OpeningBalanceBackupRecord(
        id = id,
        accountId = accountId,
        amountMinorUnits = amountMinorUnits,
        amountCurrencyCode = amountCurrencyCode,
        effectiveAtUtc = effectiveAtUtc,
        createdAtUtc = createdAtUtc
    )

private fun TransactionEntity.toBackupRecord(): TransactionBackupRecord = TransactionBackupRecord(
    id = id,
    transactionType = transactionType,
    occurredAtUtc = occurredAtUtc,
    createdAtUtc = createdAtUtc,
    note = note,
    voidedAtUtc = voidedAtUtc,
    sourceAccountId = sourceAccountId,
    destinationAccountId = destinationAccountId,
    amountMinorUnits = amountMinorUnits,
    amountCurrencyCode = amountCurrencyCode,
    categoryId = categoryId,
    reportingCurrencyCode = reportingCurrencyCode,
    reportingEgpPerUnit = reportingEgpPerUnit,
    reportingRecordedAtUtc = reportingRecordedAtUtc,
    sentAmountMinorUnits = sentAmountMinorUnits,
    sentCurrencyCode = sentCurrencyCode,
    receivedAmountMinorUnits = receivedAmountMinorUnits,
    receivedCurrencyCode = receivedCurrencyCode,
    transferRateFromCurrencyCode = transferRateFromCurrencyCode,
    transferRateToCurrencyCode = transferRateToCurrencyCode,
    transferRateToPerFrom = transferRateToPerFrom,
    transferRateAppliedAtUtc = transferRateAppliedAtUtc,
    transferFeeForId = transferFeeForId
)

private fun InitializationMarkerEntity.toBackupRecord(): InitializationMarkerBackupRecord =
    InitializationMarkerBackupRecord(
        key = key,
        completedAtUtc = completedAtUtc
    )
