package com.ward.expensetracker.feature.accounts.domain.repository

import com.ward.expensetracker.domain.model.Account
import java.time.Instant
import kotlinx.coroutines.flow.Flow

interface AccountRepository {
    fun observeAll(): Flow<List<Account>>

    fun observeActive(): Flow<List<Account>>

    /** Returns null when no account has this ID. */
    suspend fun getById(id: String): Account?

    /** Throws [AccountAlreadyExistsException] when the ID is already in use. */
    suspend fun create(account: Account)

    /** Throws [AccountNotFoundException] or [AccountAlreadyArchivedException] as applicable. */
    suspend fun updateName(id: String, name: String, updatedAt: Instant)

    /** Throws [AccountNotFoundException] or [AccountAlreadyArchivedException] as applicable. */
    suspend fun archive(id: String, archivedAt: Instant)

    /** Throws [AccountNotFoundException] or [AccountNotArchivedException] as applicable. */
    suspend fun unarchive(id: String, unarchivedAt: Instant)
}

class AccountAlreadyExistsException(accountId: String) :
    IllegalStateException("Account already exists: $accountId")

class AccountNotFoundException(accountId: String) :
    NoSuchElementException("Account not found: $accountId")

class AccountAlreadyArchivedException(accountId: String) :
    IllegalStateException("Account is already archived: $accountId")

class AccountNotArchivedException(accountId: String) :
    IllegalStateException("Account is not archived: $accountId")

