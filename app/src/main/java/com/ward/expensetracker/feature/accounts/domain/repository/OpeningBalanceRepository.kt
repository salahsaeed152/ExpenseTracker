package com.ward.expensetracker.feature.accounts.domain.repository

import com.ward.expensetracker.domain.model.OpeningBalance
import kotlinx.coroutines.flow.Flow

interface OpeningBalanceRepository {
    fun observeAll(): Flow<List<OpeningBalance>>

    /** Returns null when no opening balance has this ID. */
    suspend fun getById(id: String): OpeningBalance?

    /** Returns null when no opening balance exists for this account. */
    suspend fun getByAccountId(accountId: String): OpeningBalance?

    /** Validates account existence, active status, uniqueness, and currency before persisting. */
    suspend fun create(openingBalance: OpeningBalance)
}

class OpeningBalanceAlreadyExistsException(openingBalanceId: String) :
    IllegalStateException("Opening balance already exists: $openingBalanceId")

class OpeningBalanceAlreadyExistsForAccountException(accountId: String) :
    IllegalStateException("Opening balance already exists for account: $accountId")

class OpeningBalanceAccountNotFoundException(accountId: String) :
    NoSuchElementException("Opening balance account not found: $accountId")

class OpeningBalanceAccountArchivedException(accountId: String) :
    IllegalStateException("Opening balance account is archived: $accountId")

class OpeningBalanceCurrencyMismatchException(accountId: String) :
    IllegalArgumentException("Opening balance currency does not match account: $accountId")
