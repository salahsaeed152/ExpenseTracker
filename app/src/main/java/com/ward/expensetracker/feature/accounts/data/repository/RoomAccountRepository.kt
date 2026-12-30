package com.ward.expensetracker.feature.accounts.data.repository

import android.database.sqlite.SQLiteConstraintException
import androidx.room3.withWriteTransaction
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.feature.accounts.data.local.toDomain
import com.ward.expensetracker.feature.accounts.data.local.toEntity
import com.ward.expensetracker.feature.accounts.domain.repository.AccountAlreadyArchivedException
import com.ward.expensetracker.feature.accounts.domain.repository.AccountAlreadyExistsException
import com.ward.expensetracker.feature.accounts.domain.repository.AccountNotArchivedException
import com.ward.expensetracker.feature.accounts.domain.repository.AccountNotFoundException
import com.ward.expensetracker.feature.accounts.domain.repository.AccountRepository
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomAccountRepository @Inject constructor(
    private val database: ExpenseTrackerDatabase
) : AccountRepository {
    private val accountDao = database.accountDao()

    override fun observeAll(): Flow<List<Account>> =
        accountDao.observeAll().map { accounts -> accounts.map { it.toDomain() } }

    override fun observeActive(): Flow<List<Account>> =
        accountDao.observeActive().map { accounts -> accounts.map { it.toDomain() } }

    override suspend fun getById(id: String): Account? =
        accountDao.findById(id)?.toDomain()

    override suspend fun create(account: Account) {
        try {
            accountDao.insert(account.toEntity())
        } catch (failure: SQLiteConstraintException) {
            // The current accounts table has one uniqueness constraint: its primary key.
            // Confirm the ID collision before translating; preserve all other constraint errors.
            if (accountDao.findById(account.id) != null) {
                throw AccountAlreadyExistsException(account.id)
            }
            throw failure
        }
    }

    override suspend fun updateName(id: String, name: String, updatedAt: Instant) {
        database.withWriteTransaction {
            val entity = accountDao.findById(id) ?: throw AccountNotFoundException(id)
            val account = entity.toDomain()
            if (account.archivedAt != null) throw AccountAlreadyArchivedException(id)

            // Reuse the Domain model's validation for blank names and timestamp ordering.
            val updatedAccount = account.copy(name = name, updatedAt = updatedAt)
            val rowsChanged = accountDao.updateName(
                id = id,
                name = updatedAccount.name,
                updatedAtUtc = updatedAccount.updatedAt.toEpochMilli()
            )
            ensureUpdatedOneActiveAccount(id, rowsChanged)
        }
    }

    override suspend fun archive(id: String, archivedAt: Instant) {
        database.withWriteTransaction {
            val entity = accountDao.findById(id) ?: throw AccountNotFoundException(id)
            val account = entity.toDomain()
            if (account.archivedAt != null) throw AccountAlreadyArchivedException(id)

            // Domain validation guarantees archive/update times do not precede account history.
            account.copy(updatedAt = archivedAt, archivedAt = archivedAt)
            val rowsChanged = accountDao.archive(id, archivedAt.toEpochMilli())
            ensureUpdatedOneActiveAccount(id, rowsChanged)
        }
    }

    override suspend fun unarchive(id: String, unarchivedAt: Instant) {
        database.withWriteTransaction {
            val entity = accountDao.findById(id) ?: throw AccountNotFoundException(id)
            val account = entity.toDomain()
            if (account.archivedAt == null) throw AccountNotArchivedException(id)

            // Reuse Domain validation so unarchive/update time cannot precede account creation.
            val updatedAccount = account.copy(updatedAt = unarchivedAt, archivedAt = null)
            val rowsChanged = accountDao.unarchive(id, updatedAccount.updatedAt.toEpochMilli())
            if (rowsChanged != 1) {
                val latest = accountDao.findById(id) ?: throw AccountNotFoundException(id)
                if (latest.archivedAtUtc == null) throw AccountNotArchivedException(id)
                error("Account unarchive affected $rowsChanged rows for ID '$id'")
            }
        }
    }

    private suspend fun ensureUpdatedOneActiveAccount(id: String, rowsChanged: Int) {
        if (rowsChanged == 1) return

        val latest = accountDao.findById(id) ?: throw AccountNotFoundException(id)
        if (latest.archivedAtUtc != null) throw AccountAlreadyArchivedException(id)
        error("Account update affected $rowsChanged rows for ID '$id'")
    }
}
