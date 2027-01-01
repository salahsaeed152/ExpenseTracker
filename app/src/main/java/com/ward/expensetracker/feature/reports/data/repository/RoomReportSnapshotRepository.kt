package com.ward.expensetracker.feature.reports.data.repository

import androidx.room3.withReadTransaction
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.dataspace.LocalDataSpaceManager
import com.ward.expensetracker.feature.accounts.data.local.AccountEntity
import com.ward.expensetracker.feature.accounts.data.local.OpeningBalanceEntity
import com.ward.expensetracker.feature.accounts.data.local.toDomain
import com.ward.expensetracker.feature.categories.data.local.CategoryEntity
import com.ward.expensetracker.feature.categories.data.local.toDomain
import com.ward.expensetracker.feature.reports.domain.model.ReportLedgerSnapshot
import com.ward.expensetracker.feature.reports.domain.repository.ReportSnapshotRepository
import com.ward.expensetracker.feature.transactions.data.local.TransactionEntity
import com.ward.expensetracker.feature.transactions.data.local.toDomain
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.map

/**
 * Observes Room 3's [InvalidationTracker] across the four verified ledger tables
 * (`transactions`, `accounts`, `categories`, `opening_balances`) inside the currently active
 * local data space and reads all four tables inside a single `withReadTransaction` block using the
 * existing DAOs and `toDomain()` mappers.
 *
 * Switching data spaces cancels the active space's Flow and lease immediately before closing the
 * previous database; no stale snapshots can leak across spaces.
 */
@Singleton
class RoomReportSnapshotRepository @Inject constructor(
    private val dataSpaceManager: LocalDataSpaceManager
) : ReportSnapshotRepository {

    override fun observeSnapshot(): Flow<ReportLedgerSnapshot> =
        dataSpaceManager.observeInActiveSpace { database ->
            database.invalidationTracker
                .createFlow(
                    TABLE_TRANSACTIONS,
                    TABLE_ACCOUNTS,
                    TABLE_CATEGORIES,
                    TABLE_OPENING_BALANCES,
                    emitInitialState = true
                )
                .conflate()
                .map { readAtomicSnapshot(database) }
        }

    private suspend fun readAtomicSnapshot(database: ExpenseTrackerDatabase): ReportLedgerSnapshot =
        database.withReadTransaction {
            val transactions = database.transactionDao().getAll().map(TransactionEntity::toDomain)
            val accounts = database.accountDao().getAll().map(AccountEntity::toDomain)
            val categories = database.categoryDao().getAll().map(CategoryEntity::toDomain)
            val openingBalances = database.openingBalanceDao().getAll()
                .map(OpeningBalanceEntity::toDomain)

            ReportLedgerSnapshot(
                transactions = transactions,
                accounts = accounts,
                categories = categories,
                openingBalances = openingBalances
            )
        }

    internal companion object {
        const val TABLE_TRANSACTIONS = "transactions"
        const val TABLE_ACCOUNTS = "accounts"
        const val TABLE_CATEGORIES = "categories"
        const val TABLE_OPENING_BALANCES = "opening_balances"
    }
}
