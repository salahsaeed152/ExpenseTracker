package com.ward.expensetracker.feature.reports.data.repository

import androidx.room3.withReadTransaction
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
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
 * (`transactions`, `accounts`, `categories`, `opening_balances`) and reads all four tables inside
 * a single `withReadTransaction` block using the existing DAOs and `toDomain()` mappers.
 *
 * Because all four reads share one SQLite read transaction, atomic multi-table commits such as
 * Backup Restore are always observed as a completely consistent snapshot—never mixed across
 * pre-restore and post-restore states—without arbitrary delays or debouncing.
 */
@Singleton
class RoomReportSnapshotRepository @Inject constructor(
    private val database: ExpenseTrackerDatabase
) : ReportSnapshotRepository {

    override fun observeSnapshot(): Flow<ReportLedgerSnapshot> =
        database.invalidationTracker
            .createFlow(
                TABLE_TRANSACTIONS,
                TABLE_ACCOUNTS,
                TABLE_CATEGORIES,
                TABLE_OPENING_BALANCES,
                emitInitialState = true
            )
            .conflate()
            .map { readAtomicSnapshot() }

    private suspend fun readAtomicSnapshot(): ReportLedgerSnapshot =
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
