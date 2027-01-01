package com.ward.expensetracker.feature.backup.data.local

import android.database.SQLException
import android.database.sqlite.SQLiteConstraintException
import androidx.room3.withWriteTransaction
import com.ward.expensetracker.core.database.InitializationMarkerEntity
import com.ward.expensetracker.core.dataspace.LocalDataSpaceManager
import com.ward.expensetracker.core.session.ExclusiveRestoreResult
import com.ward.expensetracker.feature.accounts.data.local.AccountEntity
import com.ward.expensetracker.feature.accounts.data.local.OpeningBalanceEntity
import com.ward.expensetracker.feature.backup.domain.model.AccountBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.backup.domain.model.BackupImportPreview
import com.ward.expensetracker.feature.backup.domain.model.BackupRestoreError
import com.ward.expensetracker.feature.backup.domain.model.BackupRestoreResult
import com.ward.expensetracker.feature.backup.domain.model.CategoryBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.InitializationMarkerBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.OpeningBalanceBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.TransactionBackupRecord
import com.ward.expensetracker.feature.backup.domain.repository.BackupRestoreRepository
import com.ward.expensetracker.feature.categories.data.local.CategoryEntity
import com.ward.expensetracker.feature.transactions.data.local.TransactionEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

/**
 * Atomically replaces all five persisted Room tables inside a single exclusive,
 * generation-checked `withWriteTransaction` serialized against data-space switches and auth
 * transitions via [LocalDataSpaceManager.runExclusiveRestore].
 */
@Singleton
class RoomBackupRestoreRepository @Inject constructor(
    private val dataSpaceManager: LocalDataSpaceManager
) : BackupRestoreRepository {

    override suspend fun restore(preview: BackupImportPreview): BackupRestoreResult {
        if (!hasConsistentPreviewMetadata(preview)) {
            return BackupRestoreResult.Failure(BackupRestoreError.InvalidRestoreInput)
        }

        val targetSpace = dataSpaceManager.currentSpaceOrNull()
            ?: return BackupRestoreResult.Failure(BackupRestoreError.Unexpected)

        val snapshot = preview.envelope.data
        val expectedCounts = snapshot.recordCounts()

        val accountEntities = snapshot.accounts.map(AccountBackupRecord::toEntity)
        val categoryEntities = snapshot.categories.map(CategoryBackupRecord::toEntity)
        val openingBalanceEntities = snapshot.openingBalances.map(OpeningBalanceBackupRecord::toEntity)
        val transactionEntities = snapshot.transactions.map(TransactionBackupRecord::toEntity)
        val (feeTransactions, nonFeeTransactions) = transactionEntities.partition {
            it.transferFeeForId != null
        }
        val markerEntities = snapshot.initializationMarkers.map(InitializationMarkerBackupRecord::toEntity)

        return try {
            val outcome = dataSpaceManager.runExclusiveRestore(
                expectedId = targetSpace.id,
                expectedGeneration = targetSpace.generation,
                restoreBlock = { database ->
                    database.withWriteTransaction {
                        val transactionDao = database.transactionDao()
                        val openingBalanceDao = database.openingBalanceDao()
                        val accountDao = database.accountDao()
                        val categoryDao = database.categoryDao()
                        val markerDao = database.initializationMarkerDao()

                        // Deletion order: children before parents (self-referencing fee rows before parents).
                        transactionDao.deleteTransferFeeTransactions()
                        transactionDao.deleteNonFeeTransactions()
                        openingBalanceDao.deleteAll()
                        accountDao.deleteAll()
                        categoryDao.deleteAll()
                        markerDao.deleteAll()

                        // Insertion order: parents before children (non-fee rows before fee rows).
                        accountDao.insertAll(accountEntities)
                        categoryDao.insertAll(categoryEntities)
                        openingBalanceDao.insertAll(openingBalanceEntities)
                        transactionDao.insertAll(nonFeeTransactions)
                        transactionDao.insertAll(feeTransactions)
                        markerDao.insertAll(markerEntities)

                        // Verify foreign key integrity via SQLite before committing.
                        val hasForeignKeyViolation = usePrepared("PRAGMA foreign_key_check") { statement ->
                            statement.step()
                        }
                        if (hasForeignKeyViolation) {
                            throw RestoreIntegrityException()
                        }

                        // Read back all five tables inside the same write transaction and verify exact state.
                        verifyRestoredState(
                            expectedAccounts = accountEntities,
                            actualAccounts = accountDao.getAll(),
                            expectedCategories = categoryEntities,
                            actualCategories = categoryDao.getAll(),
                            expectedOpeningBalances = openingBalanceEntities,
                            actualOpeningBalances = openingBalanceDao.getAll(),
                            expectedTransactions = transactionEntities,
                            actualTransactions = transactionDao.getAll(),
                            expectedMarkers = markerEntities,
                            actualMarkers = markerDao.getAll()
                        )
                    }
                }
            )

            when (outcome) {
                ExclusiveRestoreResult.SessionChanged ->
                    BackupRestoreResult.Failure(BackupRestoreError.Unexpected)
                is ExclusiveRestoreResult.Executed ->
                    BackupRestoreResult.Success(
                        recordCounts = expectedCounts,
                        createdAtUtc = preview.createdAtUtc
                    )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: RestoreIntegrityException) {
            BackupRestoreResult.Failure(BackupRestoreError.IntegrityCheckFailed)
        } catch (e: Throwable) {
            if (e is Error) throw e
            if (e.isConstraintFailure()) {
                BackupRestoreResult.Failure(BackupRestoreError.ConstraintViolation)
            } else {
                BackupRestoreResult.Failure(BackupRestoreError.Unexpected)
            }
        }
    }

    private fun hasConsistentPreviewMetadata(preview: BackupImportPreview): Boolean {
        val envelope = preview.envelope
        return preview.applicationId == BackupFormatConstants.APPLICATION_ID &&
            envelope.applicationId == preview.applicationId &&
            preview.databaseSchemaVersion == BackupFormatConstants.SUPPORTED_DATABASE_SCHEMA_VERSION &&
            envelope.databaseSchemaVersion == preview.databaseSchemaVersion &&
            preview.backupFormatVersion == envelope.backupFormatVersion &&
            preview.minCompatibleBackupVersion == envelope.minCompatibleBackupVersion &&
            preview.createdAtUtc == envelope.createdAtUtc &&
            preview.recordCounts == envelope.data.recordCounts()
    }

    private fun verifyRestoredState(
        expectedAccounts: List<AccountEntity>,
        actualAccounts: List<AccountEntity>,
        expectedCategories: List<CategoryEntity>,
        actualCategories: List<CategoryEntity>,
        expectedOpeningBalances: List<OpeningBalanceEntity>,
        actualOpeningBalances: List<OpeningBalanceEntity>,
        expectedTransactions: List<TransactionEntity>,
        actualTransactions: List<TransactionEntity>,
        expectedMarkers: List<InitializationMarkerEntity>,
        actualMarkers: List<InitializationMarkerEntity>
    ) {
        verifyExactRows(expectedAccounts, actualAccounts, AccountEntity::id)
        val categoriesById = verifyExactRows(expectedCategories, actualCategories, CategoryEntity::id)
        verifyExactRows(expectedOpeningBalances, actualOpeningBalances, OpeningBalanceEntity::id)
        val transactionsById = verifyExactRows(expectedTransactions, actualTransactions, TransactionEntity::id)
        verifyExactRows(expectedMarkers, actualMarkers, InitializationMarkerEntity::key)

        val seenFeeParents = HashSet<String>()
        for (transaction in actualTransactions) {
            val categoryId = transaction.categoryId
            if (categoryId != null) {
                val category = categoriesById[categoryId] ?: throw RestoreIntegrityException()
                if (category.categoryType != transaction.transactionType) {
                    throw RestoreIntegrityException()
                }
            }

            val feeParentId = transaction.transferFeeForId
            if (feeParentId != null) {
                if (feeParentId == transaction.id) throw RestoreIntegrityException()
                if (!seenFeeParents.add(feeParentId)) throw RestoreIntegrityException()
                val parent = transactionsById[feeParentId] ?: throw RestoreIntegrityException()
                if (parent.transactionType != TYPE_TRANSFER ||
                    transaction.sourceAccountId != parent.sourceAccountId ||
                    transaction.amountCurrencyCode != parent.sentCurrencyCode
                ) {
                    throw RestoreIntegrityException()
                }
            }
        }
    }

    private fun <T, K> verifyExactRows(
        expected: List<T>,
        actual: List<T>,
        keySelector: (T) -> K
    ): Map<K, T> {
        if (actual.size != expected.size) throw RestoreIntegrityException()

        val expectedByKey = HashMap<K, T>(expected.size)
        for (row in expected) {
            if (expectedByKey.put(keySelector(row), row) != null) {
                throw RestoreIntegrityException()
            }
        }

        val actualByKey = HashMap<K, T>(actual.size)
        for (row in actual) {
            val key = keySelector(row)
            if (actualByKey.put(key, row) != null) {
                throw RestoreIntegrityException()
            }
            val expectedRow = expectedByKey[key] ?: throw RestoreIntegrityException()
            if (row != expectedRow) {
                throw RestoreIntegrityException()
            }
        }

        if (actualByKey.size != expectedByKey.size) throw RestoreIntegrityException()
        return actualByKey
    }

    private fun Throwable.isConstraintFailure(): Boolean {
        var current: Throwable? = this
        while (current != null) {
            if (current is SQLiteConstraintException) return true
            if (current is SQLException &&
                current.message?.contains("CONSTRAINT", ignoreCase = true) == true
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private class RestoreIntegrityException : RuntimeException("Restore integrity check failed")

    private companion object {
        const val TYPE_TRANSFER = "TRANSFER"
    }
}

private fun AccountBackupRecord.toEntity(): AccountEntity = AccountEntity(
    id = id,
    name = name,
    accountType = accountType,
    currencyCode = currencyCode,
    createdAtUtc = createdAtUtc,
    updatedAtUtc = updatedAtUtc,
    archivedAtUtc = archivedAtUtc
)

private fun CategoryBackupRecord.toEntity(): CategoryEntity = CategoryEntity(
    id = id,
    name = name,
    categoryType = categoryType,
    createdAtUtc = createdAtUtc,
    updatedAtUtc = updatedAtUtc,
    archivedAtUtc = archivedAtUtc
)

private fun OpeningBalanceBackupRecord.toEntity(): OpeningBalanceEntity = OpeningBalanceEntity(
    id = id,
    accountId = accountId,
    amountMinorUnits = amountMinorUnits,
    amountCurrencyCode = amountCurrencyCode,
    effectiveAtUtc = effectiveAtUtc,
    createdAtUtc = createdAtUtc
)

private fun TransactionBackupRecord.toEntity(): TransactionEntity = TransactionEntity(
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

private fun InitializationMarkerBackupRecord.toEntity(): InitializationMarkerEntity =
    InitializationMarkerEntity(
        key = key,
        completedAtUtc = completedAtUtc
    )
