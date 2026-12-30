package com.ward.expensetracker.feature.transactions.domain.repository

import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferTransaction
import java.time.Instant
import kotlinx.coroutines.flow.Flow

interface TransactionRepository {
    fun observeAll(): Flow<List<Transaction>>

    fun observeForAccount(accountId: String): Flow<List<Transaction>>

    /** Returns null when no transaction has this ID. */
    suspend fun getById(id: String): Transaction?

    /** Validates all references and persists the posted transaction atomically. */
    suspend fun create(transaction: Transaction)

    /** Validates and persists a transfer and optional linked fee in one atomic write transaction. */
    suspend fun createTransferWithFee(
        transfer: TransferTransaction,
        fee: ExpenseTransaction?
    )

    /** Voids a posted transaction without changing any other persisted field. */
    suspend fun void(id: String, voidedAt: Instant)
}

class TransactionAlreadyExistsException(transactionId: String) :
    IllegalStateException("Transaction already exists: $transactionId")

class TransactionNotFoundException(transactionId: String) :
    NoSuchElementException("Transaction not found: $transactionId")

class TransactionAlreadyVoidedException(transactionId: String) :
    IllegalStateException("Transaction is already voided: $transactionId")

class InvalidVoidTimestampException(transactionId: String, voidedAt: Instant) :
    IllegalArgumentException("Void timestamp $voidedAt precedes transaction creation: $transactionId")

class ReferencedAccountNotFoundException(accountId: String) :
    NoSuchElementException("Referenced account not found: $accountId")

class ReferencedAccountArchivedException(accountId: String) :
    IllegalStateException("Referenced account is archived: $accountId")

class TransactionAccountCurrencyMismatchException(accountId: String) :
    IllegalArgumentException("Transaction currency does not match account: $accountId")

class ReferencedCategoryNotFoundException(categoryId: String) :
    NoSuchElementException("Referenced category not found: $categoryId")

class ReferencedCategoryArchivedException(categoryId: String) :
    IllegalStateException("Referenced category is archived: $categoryId")

class TransactionCategoryTypeMismatchException(categoryId: String) :
    IllegalArgumentException("Category type does not match transaction: $categoryId")

class TransferFeeParentNotFoundException(transactionId: String) :
    NoSuchElementException("Transfer fee parent not found: $transactionId")

class TransferFeeParentIsNotTransferException(transactionId: String) :
    IllegalArgumentException("Transfer fee parent is not a transfer: $transactionId")

class TransferFeeParentVoidedException(transactionId: String) :
    IllegalStateException("Cannot add a fee to a voided transfer: $transactionId")

class TransferFeeSourceAccountMismatchException(transactionId: String) :
    IllegalArgumentException("Transfer fee source does not match transfer: $transactionId")

class TransferFeeCurrencyMismatchException(transactionId: String) :
    IllegalArgumentException("Transfer fee currency does not match transfer: $transactionId")

class TransferFeeAlreadyExistsException(transactionId: String) :
    IllegalStateException("A fee already exists for transfer: $transactionId")

class TransferFeeParentMismatchException(transactionId: String) :
    IllegalArgumentException("Transfer fee parent ID does not match transfer: $transactionId")
